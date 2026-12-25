import type { Bootstrap, User } from './types';
import { desktop } from './desktop';

const TOKEN_KEY = 'wepo.token';

export const getToken = () => localStorage.getItem(TOKEN_KEY);
export const setToken = (token: string) => localStorage.setItem(TOKEN_KEY, token);
export const clearToken = () => localStorage.removeItem(TOKEN_KEY);

export const withFileToken = (url?: string | null) => {
  if (!url) return '';
  if (!url.startsWith('/api/')) return url;
  const token = getToken();
  if (!token) return url;
  return `${url}${url.includes('?') ? '&' : '?'}token=${encodeURIComponent(token)}`;
};

export const downloadFileUrl = (url?: string | null) => {
  if (!url) return '';
  if (!url.startsWith('/api/files/')) return withFileToken(url);
  return withFileToken(`${url}${url.includes('?') ? '&' : '?'}download=1`);
};

export class ApiError extends Error {
  status: number;
  code?: string;
  constructor(message: string, status: number, code?: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function request<T>(path: string, options: { method?: string; body?: unknown } = {}): Promise<T> {
  const token = getToken();
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await fetch(path, {
    method: options.method || 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  let payload: any = null;
  const text = await response.text();
  try {
    payload = text ? JSON.parse(text) : null;
  } catch {
    payload = { error: text };
  }
  if (!response.ok) {
    if (response.status === 401 && !path.endsWith('/login')) {
      clearToken();
      if (!location.pathname.startsWith('/login')) location.href = '/login';
    }
    throw new ApiError(payload?.error || '请求失败', response.status, payload?.code);
  }
  return payload as T;
}

export const api = {
  get: <T>(path: string) => request<T>(path),
  post: <T>(path: string, body?: unknown) => request<T>(path, { method: 'POST', body }),
  put: <T>(path: string, body?: unknown) => request<T>(path, { method: 'PUT', body }),
  patch: <T>(path: string, body?: unknown) => request<T>(path, { method: 'PATCH', body }),
  del: <T>(path: string) => request<T>(path, { method: 'DELETE' })
};

/** 带登录态请求二进制内容（例如 DING 语音播报音频）。 */
export async function fetchBlob(path: string, options: { method?: string; body?: unknown } = {}): Promise<Blob> {
  const token = getToken();
  const headers: Record<string, string> = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (options.body !== undefined) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, {
    method: options.method || 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  if (!response.ok) throw new ApiError('音频获取失败', response.status);
  return response.blob();
}

export interface LoginResponse {
  token: string;
  user: User;
}

export const loginRequest = (username: string, password: string) =>
  request<LoginResponse>('/api/login', { method: 'POST', body: { username, password } });

export const sendLoginSms = (phone: string) =>
  request<{ ok: boolean }>('/api/login/sms/send', { method: 'POST', body: { phone } });

export const loginSmsRequest = (phone: string, code: string) =>
  request<LoginResponse>('/api/login/sms', { method: 'POST', body: { phone, code } });

export const loadBootstrap = () => api.get<Bootstrap>('/api/bootstrap');

export interface SocketEvent {
  type: string;
  [key: string]: any;
}

export function connectSocket(
  token: string,
  onEvent: (event: SocketEvent) => void,
  onState?: (state: string) => void,
  onReconnect?: () => void
) {
  let closed = false;
  let socket: WebSocket | null = null;
  let retry = 0;
  let timer: number | undefined;
  let heartbeat: number | undefined;
  let lastSeen = 0;
  let openedOnce = false;

  const stopHeartbeat = () => {
    if (heartbeat) {
      window.clearInterval(heartbeat);
      heartbeat = undefined;
    }
  };

  const scheduleOpen = (delayMs: number) => {
    if (closed) return;
    if (timer) window.clearTimeout(timer);
    timer = window.setTimeout(open, delayMs);
  };

  const open = () => {
    if (closed) return;
    const current = socket;
    if (current && (current.readyState === WebSocket.OPEN || current.readyState === WebSocket.CONNECTING)) return;
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const bridgeBase = desktop()?.wsBase;
    const wsBase = bridgeBase ? String(bridgeBase).replace(/\/+$/, '') : `${protocol}//${location.host}`;
    const ws = new WebSocket(`${wsBase}/ws?token=${encodeURIComponent(token)}`);
    socket = ws;
    onState?.('connecting');
    ws.onopen = () => {
      if (socket !== ws) return;
      retry = 0;
      lastSeen = Date.now();
      onState?.('online');
      if (openedOnce) onReconnect?.();
      openedOnce = true;
      stopHeartbeat();
      // 手机浏览器（小米浏览器等）会静默挂起后台标签页的半开连接：应用层心跳 + 超时主动重建
      heartbeat = window.setInterval(() => {
        const live = socket;
        if (!live || live !== ws || live.readyState !== WebSocket.OPEN) return;
        if (Date.now() - lastSeen > 55_000) {
          // 超过 55 秒没有任何回包：判定链路僵死，关闭后走 onclose 重连
          try {
            live.close();
          } catch {
            /* ignore */
          }
          return;
        }
        try {
          live.send(JSON.stringify({ type: 'ping', at: Date.now() }));
        } catch {
          /* ignore */
        }
      }, 20_000);
    };
    ws.onmessage = (event) => {
      if (socket !== ws) return;
      lastSeen = Date.now();
      try {
        const parsed = JSON.parse(event.data);
        if (parsed && parsed.type === 'pong') return;
        onEvent(parsed);
      } catch {
        /* ignore malformed frames */
      }
    };
    ws.onclose = () => {
      if (socket !== ws) return;
      stopHeartbeat();
      socket = null;
      onState?.('offline');
      if (closed) return;
      retry = Math.min(retry + 1, 6);
      scheduleOpen(Math.min(8000, 600 * retry) + Math.floor(Math.random() * 400));
    };
    ws.onerror = () => {
      try {
        ws.close();
      } catch {
        /* ignore */
      }
    };
  };

  const wake = () => {
    if (closed) return;
    const current = socket;
    if (current && current.readyState === WebSocket.OPEN) {
      lastSeen = Date.now();
      try {
        current.send(JSON.stringify({ type: 'ping', at: Date.now() }));
      } catch {
        /* ignore */
      }
      return;
    }
    if (current && current.readyState === WebSocket.CONNECTING) return;
    retry = 0;
    scheduleOpen(0);
  };
  const onVisibility = () => {
    if (!document.hidden) wake();
  };
  window.addEventListener('online', wake);
  document.addEventListener('visibilitychange', onVisibility);

  open();

  return {
    close() {
      closed = true;
      if (timer) window.clearTimeout(timer);
      stopHeartbeat();
      window.removeEventListener('online', wake);
      document.removeEventListener('visibilitychange', onVisibility);
      const current = socket;
      socket = null;
      current?.close();
    },
    send(payload: Record<string, unknown>) {
      if (socket && socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(payload));
    }
  };
}
