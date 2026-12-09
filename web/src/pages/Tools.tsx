import { useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import jsQR from 'jsqr';
import * as QRCode from 'qrcode';
import {
  ArrowLeft,
  ArrowRight,
  Camera,
  Download,
  FileText,
  Plus,
  QrCode,
  RefreshCw,
  ShieldCheck,
  Star,
  Trash2,
  Upload
} from 'lucide-react';
import { useApp } from '../store';
import { api, withFileToken } from '../api';
import { MAX_UPLOAD_SIZE, UploadError, cancelUpload, uploadFile } from '../upload';
import type { UploadSession, UploadTask } from '../upload';
import type { Message } from '../types';
import { Btn, Drawer, Empty, Modal, PageHead, Tag, UploadProgressPanel } from '../components/UI';
import VoicePlayer from '../components/VoicePlayer';
import { ImageViewer } from '../components/ImageViewer';
import { formatDateTime, formatSize, relativeTime } from '../utils';

interface FavoriteMeta {
  url?: string;
  name?: string;
  size?: number;
  ext?: string;
  duration?: number;
  title?: string;
  desc?: string;
  fileId?: string;
}

interface Favorite {
  id: string;
  text: string;
  at: string;
  kind?: 'message' | 'announcement';
  conversationId?: string;
  messageId?: string;
  type?: string;
  senderName?: string;
  messageAt?: string;
  announcementId?: string;
  category?: string;
  meta?: FavoriteMeta;
  message?: Message;
}

interface Note {
  id: string;
  text: string;
  at: string;
}

interface ScanResult {
  label: string;
  desc: string;
  to: string | null;
  raw: string;
}

export default function Tools() {
  const { data, me, refresh, toast, confirm } = useApp();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const view = pathname.endsWith('/favorites')
    ? 'favorites'
    : pathname.endsWith('/transfer')
      ? 'transfer'
      : 'home';
  const [scanOpen, setScanOpen] = useState(false);
  const [scanResult, setScanResult] = useState<ScanResult | null>(null);
  const [camError, setCamError] = useState(false);
  const [myQrOpen, setMyQrOpen] = useState(false);
  const [myQrData, setMyQrData] = useState('');
  const [localFavorites, setLocalFavorites] = useState<Favorite[]>([]);
  const [serverFavorites, setServerFavorites] = useState<Favorite[]>([]);
  const [favoriteDetail, setFavoriteDetail] = useState<Favorite | null>(null);
  const [favoriteViewer, setFavoriteViewer] = useState(false);
  const [notes, setNotes] = useState<Note[]>([]);
  const [noteDraft, setNoteDraft] = useState('');
  const [uploading, setUploading] = useState(false);
  const [uploadTask, setUploadTask] = useState<UploadTask | null>(null);
  const uploadControlRef = useRef<{ file: File; session?: UploadSession; abort: AbortController } | null>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const scanningRef = useRef(false);
  const fileRef = useRef<HTMLInputElement>(null);

  const loadLocalFavorites = () => {
    try {
      const list = JSON.parse(localStorage.getItem('wepo.favorites') || '[]');
      setLocalFavorites(Array.isArray(list) ? list.filter((item: Favorite) => item.kind === 'announcement' || item.announcementId) : []);
    } catch {
      setLocalFavorites([]);
    }
  };

  const loadServerFavorites = async () => {
    if (!me) return;
    try {
      const result = await api.get<{ messages: Message[] }>('/api/me/favorites');
      setServerFavorites(result.messages.map((message) => ({
        id: message.id,
        kind: 'message' as const,
        messageId: message.id,
        conversationId: message.conversationId,
        text: message.recalled ? '该消息已撤回' : message.type === 'image' ? `[图片] ${message.meta?.name || ''}`.trim() : message.type === 'file' ? `[文件] ${message.meta?.name || ''}`.trim() : message.type === 'voice' ? `[语音] ${message.meta?.duration || 0}″` : message.content,
        at: message.favoriteAt?.[me.id] || message.createdAt,
        type: message.type,
        senderName: data?.users.find((user) => user.id === message.senderId)?.name || '',
        messageAt: message.createdAt,
        meta: message.meta,
        message
      })));
    } catch {
      setServerFavorites([]);
    }
  };

  useEffect(() => {
    loadLocalFavorites();
    setNotes(JSON.parse(localStorage.getItem('wepo.notes') || '[]'));
  }, []);

  useEffect(() => {
    if (view === 'favorites') loadServerFavorites();
  }, [view, data?.messages, me?.id]);

  const favorites = [...serverFavorites, ...localFavorites].sort(
    (a, b) => new Date(b.at).getTime() - new Date(a.at).getTime()
  );

  useEffect(() => {
    if (!scanOpen) {
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
      setScanResult(null);
      setCamError(false);
      scanningRef.current = false;
      return;
    }
    let cancelled = false;
    let frame = 0;
    let detector: any = null;
    scanningRef.current = false;
    setScanResult(null);

    const handleRaw = (raw: string) => {
      if (scanningRef.current) return;
      scanningRef.current = true;
      const contact = /^wepo:\/\/contact\/([\w-]+)$/.exec(raw);
      const meeting = /^wepo:\/\/meeting\/([\w-]+)$/.exec(raw);
      const document = /^wepo:\/\/doc\/([\w-]+)$/.exec(raw);
      if (contact) {
        const user = data?.users.find((u) => u.id === contact[1]);
        setScanResult({
          label: user ? `${user.name} · ${user.title}` : '员工名片',
          desc: '组织通讯录',
          to: `/contacts?u=${contact[1]}`,
          raw
        });
      } else if (meeting) {
        const found = data?.meetings.find((item) => item.id === meeting[1]);
        setScanResult({
          label: found?.title || '会议签到',
          desc: found ? `房间号 ${found.roomCode}` : '进入会议房间',
          to: `/meetings/${meeting[1]}`,
          raw
        });
      } else if (document) {
        setScanResult({ label: '公文链接', desc: '打开公文详情', to: `/documents/${document[1]}`, raw });
      } else if (raw === 'wepo://attendance') {
        setScanResult({ label: '考勤签到点 · 重庆总部', desc: '扫码打卡', to: '/attendance', raw });
      } else {
        setScanResult({ label: raw.slice(0, 80), desc: '未识别的二维码内容', to: null, raw });
      }
      navigator.vibrate?.(60);
    };

    const start = async () => {
      if ('BarcodeDetector' in window) {
        try {
          detector = new (window as any).BarcodeDetector({ formats: ['qr_code'] });
        } catch {
          detector = null;
        }
      }
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      if (cancelled) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => undefined);
      }
      const tick = async () => {
        if (cancelled || scanningRef.current) return;
        const video = videoRef.current;
        const canvas = canvasRef.current;
        if (video && video.readyState >= 2) {
          let raw = '';
          try {
            if (detector) {
              const codes = await detector.detect(video);
              raw = codes?.[0]?.rawValue || '';
            }
            if (!raw && canvas) {
              const ctx = canvas.getContext('2d', { willReadFrequently: true });
              if (ctx && video.videoWidth) {
                const width = Math.min(video.videoWidth, 480);
                const height = Math.round((width * video.videoHeight) / video.videoWidth);
                canvas.width = width;
                canvas.height = height;
                ctx.drawImage(video, 0, 0, width, height);
                const image = ctx.getImageData(0, 0, width, height);
                const code = jsQR(image.data, width, height, { inversionAttempts: 'attemptBoth' });
                raw = code?.data || '';
              }
            }
            if (raw) handleRaw(raw);
          } catch {
            /* 继续下一帧 */
          }
        }
        if (!cancelled) frame = window.requestAnimationFrame(tick);
      };
      frame = window.requestAnimationFrame(tick);
    };

    start().catch(() => setCamError(true));
    return () => {
      cancelled = true;
      window.cancelAnimationFrame(frame);
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    };
  }, [scanOpen, data?.users]);

  useEffect(() => {
    if (!myQrOpen || !me) return;
    QRCode.toDataURL(`wepo://contact/${me.id}`, {
      width: 480,
      margin: 1,
      color: { dark: '#0d0d0d', light: '#f4f2ed' }
    })
      .then(setMyQrData)
      .catch(() => setMyQrData(''));
  }, [myQrOpen, me?.id]);

  if (!data || !me) return null;

  const isLocalFavorite = (item: Favorite) => item.kind === 'announcement' || Boolean(item.announcementId || item.id.startsWith('an-'));

  const writeLocalFavorites = (next: Favorite[]) => {
    let others: any[] = [];
    try {
      const raw = JSON.parse(localStorage.getItem('wepo.favorites') || '[]');
      others = Array.isArray(raw) ? raw.filter((item: any) => !(item.kind === 'announcement' || item.announcementId || String(item.id).startsWith('an-'))) : [];
    } catch {
      others = [];
    }
    const merged = [...next, ...others].slice(0, 100);
    localStorage.setItem('wepo.favorites', JSON.stringify(merged));
    setLocalFavorites(next);
  };

  const restoreFavorites = async (items: Favorite[]) => {
    const messages = items.filter((item) => !isLocalFavorite(item));
    const announcements = items.filter(isLocalFavorite);
    if (messages.length > 0) {
      await Promise.all(messages.map((item) => api.post(`/api/messages/${item.id}/favorite`, {
        favorite: true,
        favoriteAt: item.at
      })));
    }
    if (announcements.length > 0) {
      const existing = new Map(localFavorites.map((item) => [item.id, item]));
      announcements.forEach((item) => existing.set(item.id, item));
      writeLocalFavorites([...existing.values()]);
    }
    await loadServerFavorites();
  };

  const unfavorite = async (item: Favorite) => {
    if (isLocalFavorite(item)) {
      writeLocalFavorites(localFavorites.filter((current) => current.id !== item.id));
      return;
    }
    await api.post(`/api/messages/${item.id}/favorite`, { favorite: false });
    setServerFavorites((current) => current.filter((entry) => entry.id !== item.id));
  };

  const removeFavorite = async (item: Favorite) => {
    try {
      await unfavorite(item);
      toast('已取消收藏', '可在提示消失前撤销', 'success', {
        label: '撤销',
        onClick: async () => {
          try {
            await restoreFavorites([item]);
            toast('已恢复收藏', undefined, 'success');
          } catch (error: any) {
            toast('恢复收藏失败', error.message, 'danger');
            throw error;
          }
        }
      });
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const clearFavorites = async () => {
    const snapshot = favorites;
    if (snapshot.length === 0) return;
    const removed: Favorite[] = [];
    let failed = 0;
    for (const item of snapshot) {
      try {
        await unfavorite(item);
        removed.push(item);
      } catch {
        failed += 1;
      }
    }
    toast(
      failed ? `已移除 ${removed.length} 项，${failed} 项失败` : '收藏已清空',
      '可在提示消失前撤销本次移除',
      failed ? 'danger' : 'success',
      removed.length ? {
        label: '全部撤销',
        onClick: async () => {
          try {
            await restoreFavorites(removed);
            toast('已恢复收藏', `共 ${removed.length} 项`, 'success');
          } catch (error: any) {
            toast('部分收藏恢复失败', error.message, 'danger');
            throw error;
          }
        }
      } : undefined
    );
  };

  const saveNotes = (next: Note[]) => {
    setNotes(next);
    localStorage.setItem('wepo.notes', JSON.stringify(next));
  };

  const addNote = () => {
    if (!noteDraft.trim()) return;
    saveNotes([{ id: String(Date.now()), text: noteDraft.trim(), at: new Date().toISOString() }, ...notes]);
    setNoteDraft('');
    toast('笔记已保存', '保存在当前账号的本地收藏中', 'success');
  };

  const openFavorite = (item: Favorite) => {
    const announcementId = item.announcementId || (item.id.startsWith('an-') ? item.id.slice(3) : '');
    if (item.kind === 'announcement' || announcementId) {
      if (announcementId) navigate(`/announcements/${announcementId}`);
      return;
    }
    setFavoriteDetail(item);
  };

  const favoriteTypeLabel = (type?: string) =>
    ({ image: '图片', file: '文件', voice: '语音', card: '卡片', text: '文本' } as Record<string, string>)[
      type || 'text'
    ] || '消息';

  const transferFiles = data.drive
    .filter((item) => item.type === 'file' && item.ownerId === me.id)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())
    .slice(0, 6);

  const runUpload = async () => {
    const control = uploadControlRef.current;
    if (!control) return;
    const file = control.file;
    setUploading(true);
    setUploadTask({
      key: 'transfer-upload',
      name: file.name,
      loaded: control.session?.received || 0,
      total: file.size,
      percent: Math.round(((control.session?.received || 0) / file.size) * 100),
      speed: 0,
      status: 'uploading'
    });
    try {
      await uploadFile(file, {
        source: 'drive',
        parentId: null,
        session: control.session,
        signal: control.abort.signal,
        onSession: (session) => {
          control.session = session;
          setUploadTask((current) => current ? { ...current, session } : current);
        },
        onProgress: (progress) => setUploadTask((current) => current ? { ...current, ...progress } : current)
      });
      control.session = undefined;
      setUploadTask((current) => current ? { ...current, status: 'done', percent: 100, loaded: file.size } : current);
      await refresh();
      toast('传输完成', '可在任意设备登录 wepo 下载', 'success');
    } catch (error: any) {
      control.session = error instanceof UploadError ? error.session || control.session : control.session;
      setUploadTask((current) => current ? {
        ...current,
        status: error?.code === 'ABORTED' ? 'canceled' : 'error',
        error: error.message,
        session: control.session
      } : current);
      if (error?.code !== 'ABORTED') toast('上传失败', error.message, 'danger');
    } finally {
      setUploading(false);
    }
  };

  const upload = (file: File) => {
    if (file.size > MAX_UPLOAD_SIZE) {
      toast('文件过大', '单个文件不能超过 15 GiB；实际还受服务器磁盘和网关限制', 'danger');
      return;
    }
    if (!file.size) {
      toast('无法上传空文件', file.name, 'danger');
      return;
    }
    uploadControlRef.current = { file, abort: new AbortController() };
    void runUpload();
  };

  const retryUpload = () => {
    if (!uploadControlRef.current) return;
    uploadControlRef.current.abort = new AbortController();
    void runUpload();
  };

  return (
    <div className="page">
      <PageHead
        index="15 / TOOLS"
        title={view === 'favorites' ? '收藏与笔记' : view === 'transfer' ? '文件传输助手' : '工具箱'}
        desc={
          view === 'favorites'
            ? '消息收藏随账号同步，公告收藏与快捷笔记保存在当前浏览器；取消收藏后可在提示消失前撤销。'
            : view === 'transfer'
              ? '上传文件后可在手机、电脑与 Web 端登录同一账号下载。'
              : '扫一扫、我的二维码、收藏与笔记、文件传输助手与隐私入口。'
        }
        actions={
          view === 'home' ? (
            <Tag tone="acid">5 个工具</Tag>
          ) : (
            <Btn size="sm" icon={<ArrowLeft size={13} />} onClick={() => navigate('/tools')}>返回工具箱</Btn>
          )
        }
      />

      {view === 'home' ? (
        <div className="app-grid" style={{ gridTemplateColumns: 'repeat(auto-fill, minmax(220px, 1fr))' }}>
          <button className="app-card" onClick={() => setScanOpen(true)}>
            <span className="app-icon"><QrCode size={18} /></span>
            <div><strong>扫一扫</strong><span>摄像头实时识别二维码</span></div>
          </button>
          <button className="app-card" onClick={() => setMyQrOpen(true)}>
            <span className="app-icon"><QrCode size={18} /></span>
            <div><strong>我的二维码</strong><span>出示名片，同事扫码打开资料</span></div>
          </button>
          <button className="app-card" onClick={() => navigate('/tools/favorites')}>
            <span className="app-icon"><Star size={18} /></span>
            <div><strong>收藏与笔记</strong><span>消息收藏、快捷笔记</span></div>
          </button>
          <button className="app-card" onClick={() => navigate('/tools/transfer')}>
            <span className="app-icon"><Upload size={18} /></span>
            <div><strong>文件传输助手</strong><span>跨端上传与下载</span></div>
          </button>
          <button className="app-card" onClick={() => navigate('/settings')}>
            <span className="app-icon"><ShieldCheck size={18} /></span>
            <div><strong>隐私设置</strong><span>可见范围、已读与设备</span></div>
          </button>
        </div>
      ) : null}

      {view === 'favorites' ? (
        <div id="collection" style={{ marginTop: 6 }}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14 }}>
            <div className="card">
              <div className="between">
                <span className="eyebrow">FAVORITES / 收藏</span>
                {favorites.length > 0 ? (
                  <Btn size="sm" variant="quiet" onClick={() => confirm({
                    title: '清空全部收藏？',
                    message: `将移除当前 ${favorites.length} 条消息和公告收藏。执行后可在提示消失前撤销。`,
                    confirmText: '清空收藏',
                    danger: true,
                    onConfirm: clearFavorites
                  })}>清空</Btn>
                ) : null}
              </div>
              <div style={{ marginTop: 8, maxHeight: 460, overflow: 'auto' }}>
                {favorites.length === 0 ? (
                  <Empty title="还没有收藏" desc="在消息悬停菜单中选择收藏" />
                ) : (
                  favorites.map((item) => (
                    <div
                      key={item.id}
                      className="mini-row favorite-row"
                      role="button"
                      tabIndex={0}
                      onClick={() => openFavorite(item)}
                      onKeyDown={(event) => {
                        if (event.key === 'Enter' || event.key === ' ') {
                          event.preventDefault();
                          openFavorite(item);
                        }
                      }}
                    >
                      <Star size={12} color="var(--muted)" />
                      <div className="grow">
                        <strong style={{ whiteSpace: 'normal' }}>{item.text || '（无文本内容）'}</strong>
                        <span>
                          {item.kind === 'announcement' ? '公告 · ' : item.type ? `${favoriteTypeLabel(item.type)} · ` : ''}
                          {relativeTime(item.at)}
                        </span>
                      </div>
                      <ArrowRight size={12} color="var(--faint)" />
                      <button
                        className="icon-btn"
                        onClick={(event) => {
                          event.stopPropagation();
                          void removeFavorite(item);
                        }}
                      >
                        <Trash2 size={12} />
                      </button>
                    </div>
                  ))
                )}
              </div>
            </div>

            <div className="card">
              <span className="eyebrow">NOTES / 笔记</span>
              <div className="comment-form" style={{ marginTop: 8 }}>
                <input
                  value={noteDraft}
                  onChange={(event) => setNoteDraft(event.target.value)}
                  onKeyDown={(event) => event.key === 'Enter' && addNote()}
                  placeholder="快速记一条笔记…"
                />
                <Btn size="sm" icon={<Plus size={12} />} onClick={addNote}>保存</Btn>
              </div>
              <div style={{ marginTop: 6, maxHeight: 420, overflow: 'auto' }}>
                {notes.length === 0 ? (
                  <p className="muted" style={{ fontSize: 10.5, lineHeight: 1.7 }}>笔记保存在本地，不进入服务端存储。</p>
                ) : (
                  notes.map((note) => (
                    <div key={note.id} className="mini-row">
                      <FileText size={12} color="var(--muted)" />
                      <div className="grow">
                        <strong style={{ whiteSpace: 'normal' }}>{note.text}</strong>
                        <span>{relativeTime(note.at)}</span>
                      </div>
                      <button
                        className="icon-btn"
                        onClick={() => confirm({
                          title: '删除这条笔记？',
                          message: '笔记只保存在当前浏览器，删除后无法恢复。',
                          confirmText: '删除笔记',
                          danger: true,
                          onConfirm: () => saveNotes(notes.filter((n) => n.id !== note.id))
                        })}
                      >
                        <Trash2 size={12} />
                      </button>
                    </div>
                  ))
                )}
              </div>
            </div>
          </div>
        </div>
      ) : null}

      {view === 'transfer' ? (
        <div id="transfer" style={{ marginTop: 6 }}>
          <div className="card">
            <div className="between" style={{ flexWrap: 'wrap', gap: 10 }}>
              <div>
                <strong style={{ fontSize: 12 }}>跨端文件传输</strong>
                <p className="muted" style={{ fontSize: 10, marginTop: 2 }}>上传后可在手机、电脑与 Web 端登录同一账号下载。</p>
              </div>
              <Btn size="sm" variant="primary" icon={<Upload size={13} />} onClick={() => fileRef.current?.click()} disabled={uploading}>
                {uploading ? '上传中…' : '上传文件'}
              </Btn>
            </div>
            <UploadProgressPanel
              className="tools-upload-progress"
              tasks={uploadTask ? [uploadTask] : []}
              onRetry={retryUpload}
              onCancel={() => uploadControlRef.current?.abort.abort()}
              onDismiss={(task) => {
                if (task.status === 'error') void cancelUpload(task.session);
                if (task.status === 'done' || task.status === 'canceled' || task.status === 'error') {
                  uploadControlRef.current = null;
                  setUploadTask(null);
                }
              }}
            />
            <div style={{ marginTop: 10 }}>
              {transferFiles.length === 0 ? (
                <Empty title="还没有传输记录" desc="上传一个文件试试" />
              ) : (
                transferFiles.map((file) => (
                  <div key={file.id} className="mini-row">
                    <span className="file-badge" style={{ width: 28, height: 28 }}>{(file.ext || 'FILE').toUpperCase().slice(0, 4)}</span>
                    <div className="grow">
                      <strong>{file.name}</strong>
                      <span>{formatSize(file.size)} · {relativeTime(file.createdAt)}</span>
                    </div>
                    <a className="icon-btn" href={withFileToken(`/api/drive/${file.id}/download`)} target="_blank" rel="noreferrer" title="下载">
                      <Download size={13} />
                    </a>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      ) : null}

      <input
        ref={fileRef}
        type="file"
        hidden
        onChange={(event) => {
          const file = event.target.files?.[0];
          if (file) upload(file);
          event.target.value = '';
        }}
      />

      <Modal
        open={scanOpen}
        onClose={() => setScanOpen(false)}
        title="扫一扫"
        subtitle="将二维码置于取景框内，识别成功后自动显示结果"
        width={520}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setScanOpen(false)}>关闭</Btn>
            <Btn
              variant="primary"
              icon={<RefreshCw size={14} />}
              onClick={() => {
                scanningRef.current = false;
                setScanResult(null);
              }}
            >
              重新扫描
            </Btn>
          </>
        }
      >
        <div className="scanner-box">
          {!camError ? <video ref={videoRef} autoPlay muted playsInline /> : null}
          {camError ? (
            <div className="scanner-fallback">
              <Camera size={26} />
              <span>摄像头未授权，无法扫码。请在浏览器设置中允许摄像头后重试。</span>
            </div>
          ) : null}
          <div className="scan-frame">
            <i /><i /><i /><i />
            <span className="scan-line" />
          </div>
        </div>
        <canvas ref={canvasRef} hidden />
        {scanResult ? (
          <div className="scan-result">
            <div>
              <span className="eyebrow">SCAN RESULT</span>
              <strong>{scanResult.label}</strong>
              <span>{scanResult.desc}</span>
            </div>
            {scanResult.to ? (
              <Btn
                size="sm"
                variant="primary"
                icon={<ArrowRight size={13} />}
                onClick={() => {
                  setScanOpen(false);
                  navigate(scanResult.to!);
                }}
              >
                打开
              </Btn>
            ) : (
              <Btn
                size="sm"
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(scanResult.raw);
                    toast('内容已复制', undefined, 'success');
                  } catch {
                    toast('复制失败', '浏览器未授权剪贴板', 'danger');
                  }
                }}
              >
                复制内容
              </Btn>
            )}
          </div>
        ) : (
          <p className="mono" style={{ fontSize: 8, color: 'var(--faint)', letterSpacing: '0.08em' }}>
            SUPPORTED · wepo://contact / meeting / doc / attendance
          </p>
        )}
      </Modal>

      <Modal
        open={myQrOpen}
        onClose={() => setMyQrOpen(false)}
        title="我的二维码"
        subtitle="出示给同事，用扫一扫即可打开你的资料"
        width={420}
        footer={<Btn variant="quiet" onClick={() => setMyQrOpen(false)}>关闭</Btn>}
      >
        <div style={{ display: 'grid', justifyItems: 'center', gap: 12 }}>
          {myQrData ? <img src={myQrData} alt="我的二维码" style={{ width: 280, height: 280, border: '1px solid var(--line)' }} /> : <span className="muted">正在生成…</span>}
          <strong style={{ fontSize: 14 }}>{me?.name}</strong>
          <span className="mono" style={{ fontSize: 9, color: 'var(--muted)' }}>{me?.title} · {me?.employeeNo}</span>
        </div>
      </Modal>

      <Drawer
        open={Boolean(favoriteDetail)}
        onClose={() => setFavoriteDetail(null)}
        title="收藏详情"
        subtitle={favoriteDetail ? favoriteTypeLabel(favoriteDetail.type) : ''}
      >
        {favoriteDetail ? (
          <div className="favorite-detail">
            <div className="info-block">
              <span className="eyebrow">CONTENT</span>
              <p className="favorite-detail-text">{favoriteDetail.text || '（无文本内容）'}</p>
            </div>

            {favoriteDetail.type === 'image' && favoriteDetail.meta?.url ? (
              <button className="favorite-detail-image" onClick={() => setFavoriteViewer(true)}>
                <img
                  src={withFileToken(favoriteDetail.meta.url)}
                  alt={favoriteDetail.meta.name || '收藏图片'}
                />
              </button>
            ) : null}

            {favoriteDetail.type === 'file' ? (
              <a
                className="msg-file"
                href={withFileToken(
                  favoriteDetail.meta?.url ||
                    `/api/drive/${favoriteDetail.meta?.fileId}/download`
                )}
                target="_blank"
                rel="noreferrer"
                download={favoriteDetail.meta?.name}
              >
                <span className="file-badge">{(favoriteDetail.meta?.ext || 'FILE').toUpperCase()}</span>
                <div>
                  <strong>{favoriteDetail.meta?.name || favoriteDetail.text}</strong>
                  <span>{formatSize(Number(favoriteDetail.meta?.size || 0))}</span>
                </div>
                <Download size={14} style={{ marginLeft: 'auto' }} />
              </a>
            ) : null}

            {favoriteDetail.type === 'voice' && favoriteDetail.meta?.url ? (
              <div className="voice-bar" style={{ width: '100%', maxWidth: 320 }}>
                <VoicePlayer
                  url={withFileToken(favoriteDetail.meta.url)}
                  duration={Number(favoriteDetail.meta?.duration || 0)}
                />
              </div>
            ) : null}

            <div className="profile-rows">
              <div className="profile-row">
                <span>收藏时间</span>
                <strong>{formatDateTime(favoriteDetail.at)}</strong>
              </div>
              {favoriteDetail.senderName ? (
                <div className="profile-row">
                  <span>发送人</span>
                  <strong>{favoriteDetail.senderName}</strong>
                </div>
              ) : null}
              {favoriteDetail.messageAt ? (
                <div className="profile-row">
                  <span>消息时间</span>
                  <strong>{formatDateTime(favoriteDetail.messageAt)}</strong>
                </div>
              ) : null}
            </div>

            {favoriteDetail.conversationId ? (
              <Btn
                variant="primary"
                size="sm"
                icon={<ArrowRight size={13} />}
                onClick={() => {
                  const conversationId = favoriteDetail.conversationId;
                  setFavoriteDetail(null);
                  navigate(`/chat/${conversationId}`);
                }}
              >
                打开会话
              </Btn>
            ) : null}
          </div>
        ) : null}
      </Drawer>

      {favoriteViewer && favoriteDetail?.meta?.url ? (
        <ImageViewer
          images={[{ src: favoriteDetail.meta.url, alt: favoriteDetail.meta.name || '收藏图片' }]}
          index={0}
          onClose={() => setFavoriteViewer(false)}
        />
      ) : null}
    </div>
  );
}
