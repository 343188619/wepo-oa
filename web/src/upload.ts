import { api, ApiError, getToken } from './api';
import type { DriveItem } from './types';
import { formatSize } from './utils';

// 云盘单文件不再限制大小：分片直传对象存储（受账号容量与单对象分片数上限约束）。
export const MAX_UPLOAD_SIZE = Number.MAX_SAFE_INTEGER;
const DEFAULT_CHUNK_SIZE = 4 * 1024 * 1024;

export type UploadSource = 'drive' | 'message';
export type UploadStatus = 'uploading' | 'processing' | 'done' | 'error' | 'canceled';

export interface UploadSession {
  id: string;
  received: number;
  chunkSize: number;
  size?: number;
  status?: string;
}

export interface UploadProgress {
  loaded: number;
  total: number;
  percent: number;
  speed: number;
  phase: 'uploading' | 'processing';
}

export interface UploadOptions {
  source?: UploadSource;
  parentId?: string | null;
  visibility?: 'enterprise' | 'private' | 'conversation';
  chunkSize?: number;
  signal?: AbortSignal;
  session?: UploadSession;
  onProgress?: (progress: UploadProgress) => void;
  onSession?: (session: UploadSession) => void;
}

export interface UploadTask {
  key: string;
  name: string;
  loaded: number;
  total: number;
  percent: number;
  speed: number;
  status: UploadStatus;
  phase?: 'uploading' | 'processing';
  error?: string;
  session?: UploadSession;
}

export interface UploadResult {
  key?: string;
  status: UploadStatus;
  item?: DriveItem;
  error?: string;
  session?: UploadSession;
}

interface InitResponse {
  upload: UploadSession;
  maxFileSize?: number;
}

export function formatUploadSpeed(bytesPerSecond: number) {
  return bytesPerSecond > 0 ? `${formatSize(bytesPerSecond)}/s` : '';
}

const MIME_BY_EXT: Record<string, string> = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  gif: 'image/gif',
  webp: 'image/webp',
  bmp: 'image/bmp',
  pdf: 'application/pdf',
  txt: 'text/plain',
  csv: 'text/csv',
  zip: 'application/zip',
  doc: 'application/msword',
  docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  xls: 'application/vnd.ms-excel',
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  ppt: 'application/vnd.ms-powerpoint',
  pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  mp3: 'audio/mpeg',
  wav: 'audio/wav',
  ogg: 'audio/ogg',
  opus: 'audio/opus',
  m4a: 'audio/mp4',
  aac: 'audio/aac',
  mp4: 'video/mp4',
  webm: 'video/webm'
};

export class UploadError extends ApiError {
  session?: UploadSession;

  constructor(message: string, status = 0, code?: string, session?: UploadSession) {
    super(message, status, code);
    this.name = 'UploadError';
    this.session = session;
  }
}

function mimeOf(file: File) {
  if (file.type) return file.type.split(';')[0];
  const ext = file.name.includes('.') ? file.name.split('.').pop()?.toLowerCase() || '' : '';
  return MIME_BY_EXT[ext] || 'application/octet-stream';
}

function parseJson(text: string) {
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function putChunk(
  sessionId: string,
  offset: number,
  chunk: Blob,
  signal: AbortSignal | undefined,
  onChunkProgress: (loaded: number) => void
): Promise<UploadSession> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open('PUT', `/api/drive/uploads/${encodeURIComponent(sessionId)}?offset=${offset}`);
    xhr.setRequestHeader('Content-Type', 'application/octet-stream');
    const token = getToken();
    if (token) xhr.setRequestHeader('Authorization', `Bearer ${token}`);

    let aborted = false;
    const abort = () => {
      aborted = true;
      xhr.abort();
    };
    if (signal?.aborted) {
      reject(new UploadError('上传已取消', 0, 'ABORTED', { id: sessionId, received: offset, chunkSize: chunk.size }));
      return;
    }
    signal?.addEventListener('abort', abort, { once: true });

    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) onChunkProgress(offset + event.loaded);
    };
    xhr.onload = () => {
      signal?.removeEventListener('abort', abort);
      const payload = parseJson(xhr.responseText);
      if (xhr.status >= 200 && xhr.status < 300 && payload?.upload) {
        resolve(payload.upload as UploadSession);
        return;
      }
      if (xhr.status === 401) {
        // 与普通 API 保持一致：失效令牌交由后续登录流程处理。
        localStorage.removeItem('wepo.token');
        if (!location.pathname.startsWith('/login')) location.href = '/login';
      }
      reject(new UploadError(
        payload?.error || `分片上传失败（HTTP ${xhr.status}）`,
        xhr.status,
        payload?.code,
        payload?.upload as UploadSession | undefined
      ));
    };
    xhr.onerror = () => {
      signal?.removeEventListener('abort', abort);
      reject(new UploadError('网络中断，分片暂未上传成功；可重试或从已接收位置续传', 0, 'NETWORK_ERROR'));
    };
    xhr.onabort = () => {
      signal?.removeEventListener('abort', abort);
      reject(new UploadError(aborted ? '上传已取消' : '上传连接已中断', 0, aborted ? 'ABORTED' : 'NETWORK_ERROR'));
    };
    xhr.send(chunk);
  });
}

async function remoteSession(session: UploadSession) {
  try {
    const result = await api.get<{ upload: UploadSession }>(`/api/drive/uploads/${encodeURIComponent(session.id)}`);
    return result.upload;
  } catch {
    return null;
  }
}

export async function cancelUpload(session?: UploadSession | null) {
  if (!session?.id) return;
  try {
    await api.del(`/api/drive/uploads/${encodeURIComponent(session.id)}`);
  } catch {
    // 已完成、已取消或服务重启后的清理失败不覆盖用户当前操作。
  }
}

export async function uploadFile(file: File, options: UploadOptions = {}): Promise<DriveItem> {
  if (!file.size) throw new UploadError('文件为空，请选择有效文件', 400);
  if (file.size > MAX_UPLOAD_SIZE) {
    throw new UploadError('文件大小超出可上传范围', 413, 'FILE_TOO_LARGE');
  }

  const source = options.source || 'drive';
  let session = options.session;
  let received = session?.received || 0;
  let chunkSize = session?.chunkSize || options.chunkSize || DEFAULT_CHUNK_SIZE;
  let speed = 0;
  let lastLoaded = received;
  let lastAt = performance.now();

  const emit = (loaded: number, phase: UploadProgress['phase'] = 'uploading') => {
    const now = performance.now();
    const elapsed = Math.max(1, now - lastAt);
    if (loaded > lastLoaded) {
      const instant = ((loaded - lastLoaded) / elapsed) * 1000;
      speed = speed > 0 ? speed * 0.65 + instant * 0.35 : instant;
    }
    lastLoaded = loaded;
    lastAt = now;
    options.onProgress?.({
      loaded,
      total: file.size,
      percent: Math.min(100, Math.round((loaded / file.size) * 100)),
      speed,
      phase
    });
  };

  try {
    if (!session) {
      const result = await api.post<InitResponse>('/api/drive/uploads/init', {
        name: file.name,
        mime: mimeOf(file),
        size: file.size,
        chunkSize,
        source,
        parentId: source === 'drive' ? options.parentId || null : null,
        visibility: source === 'message' ? 'conversation' : options.visibility || 'enterprise'
      });
      session = result.upload;
      received = session.received || 0;
      chunkSize = session.chunkSize || chunkSize;
    } else {
      const remote = await remoteSession(session);
      if (remote) {
        if (remote.status === 'cancelled') {
          throw new UploadError('上传任务已取消，请重新选择文件上传', 409, 'UPLOAD_CANCELLED', remote);
        }
        session = remote;
        received = remote.received || 0;
        chunkSize = remote.chunkSize || chunkSize;
      }
    }

    options.onSession?.(session);
    emit(received);

    let chunkIndex = Math.floor(received / chunkSize);
    while (received < file.size) {
      if (options.signal?.aborted) throw new UploadError('上传已取消', 0, 'ABORTED', session);
      const start = received;
      const end = Math.min(file.size, start + chunkSize);
      const chunk = file.slice(start, end);
      let lastError: unknown = null;

      for (let attempt = 0; attempt < 3; attempt += 1) {
        try {
          const next = await putChunk(session.id, start, chunk, options.signal, (loaded) => emit(loaded));
          session = next;
          received = next.received;
          chunkSize = next.chunkSize || chunkSize;
          options.onSession?.(session);
          emit(received);
          lastError = null;
          break;
        } catch (error) {
          lastError = error;
          if (error instanceof UploadError && error.code === 'ABORTED') throw error;
          const hinted = error instanceof UploadError ? error.session : undefined;
          const remote = await remoteSession(session);
          const latest = remote && remote.received >= (hinted?.received || 0) ? remote : hinted;
          if (latest && latest.received > received) {
            session = latest;
            received = latest.received;
            options.onSession?.(latest);
            emit(received);
            lastError = null;
            break;
          }
          const status = error instanceof ApiError ? error.status : 0;
          if (error instanceof UploadError && error.session?.received === file.size) {
            session = error.session;
            received = error.session.received;
            break;
          }
          const retryable = !status || status === 409 || status >= 500;
          if (!retryable || attempt === 2) throw error;
          await new Promise((resolve) => window.setTimeout(resolve, 450 * (attempt + 1)));
        }
      }

      if (lastError) throw lastError;
      if (received === start) {
        // 服务端偏移未推进时不能无限循环；保留会话以便手动重试。
        throw new UploadError('服务端未确认分片进度，请重试上传', 409, 'OFFSET_STALLED', session);
      }
      chunkIndex += 1;
      if (chunkIndex > Math.ceil(file.size / Math.max(1, chunkSize)) + 2) {
        throw new UploadError('分片进度异常，请重试上传', 409, 'UPLOAD_PROGRESS_INVALID', session);
      }
    }

    emit(file.size, 'processing');
    const completed = await api.post<{ item: DriveItem; upload: UploadSession }>(
      `/api/drive/uploads/${encodeURIComponent(session.id)}/complete`,
      {}
    );
    session = completed.upload || session;
    options.onSession?.(session);
    options.onProgress?.({ loaded: file.size, total: file.size, percent: 100, speed: 0, phase: 'processing' });
    return completed.item;
  } catch (error) {
    if (options.signal?.aborted && session) {
      void cancelUpload(session);
      throw new UploadError('上传已取消', 0, 'ABORTED', session);
    }
    if (error instanceof UploadError) {
      error.session = error.session || session;
      throw error;
    }
    if (error instanceof ApiError) {
      throw new UploadError(error.message, error.status, error.code, session);
    }
    throw new UploadError(error instanceof Error ? error.message : '上传失败，请重试', 0, undefined, session);
  }
}
