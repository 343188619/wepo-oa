import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  ArrowLeft,
  AtSign,
  BellOff,
  BellRing,
  CheckCheck,
  Copy,
  Download,
  FileText,
  FolderPlus,
  Forward,
  Image as ImageIcon,
  Info,
  Lock,
  LogOut,
  Mic,
  MoreHorizontal,
  Paperclip,
  Phone,
  Pin,
  Plus,
  Reply,
  Search,
  Send,
  ShieldCheck,
  Smile,
  Star,
  Trash2,
  Users,
  Video,
  X
} from 'lucide-react';
import { useApp } from '../store';
import { useCall } from '../call';
import { ApiError, api, withFileToken } from '../api';
import { MAX_UPLOAD_SIZE, UploadError, cancelUpload, uploadFile } from '../upload';
import type { UploadSession, UploadTask } from '../upload';
import { ImageViewer } from '../components/ImageViewer';
import VoicePlayer from '../components/VoicePlayer';
import SmartImage from '../components/SmartImage';
import {
  createGroupKey,
  decryptDirect,
  decryptGroup,
  encryptDirect,
  encryptGroup,
  encryptionEnabled
} from '../crypto';
import type { ConversationE2E } from '../crypto';
import type { Conversation, Message, User } from '../types';
import { Avatar, Btn, Drawer, Empty, Field, IconBtn, Input, Modal, Tag, UploadProgressPanel } from '../components/UI';
import {
  conversationTime,
  dateKey,
  displayName,
  formatDateTime,
  formatSize,
  formatTime,
  groupLabel,
  relativeTime
} from '../utils';

type ChatAttachmentKind = 'image' | 'video' | 'file' | 'voice';

function chatAttachmentKind(file: File): ChatAttachmentKind {
  const mime = file.type.toLowerCase();
  if (mime.startsWith('image/')) return 'image';
  if (mime.startsWith('video/')) return 'video';
  const ext = file.name.includes('.') ? file.name.split('.').pop()?.toLowerCase() || '' : '';
  if (/^(jpg|jpeg|png|gif|webp|bmp)$/.test(ext)) return 'image';
  if (/^(mp4|webm)$/.test(ext)) return 'video';
  return 'file';
}

function ChatVideoAttachment({ src, name }: { src: string; name: string }) {
  const [busy, setBusy] = useState(true);
  const [failed, setFailed] = useState(false);
  const [retry, setRetry] = useState(0);
  const videoRef = useRef<HTMLVideoElement>(null);
  const finalSrc = retry > 0 ? `${src}${src.includes('?') ? '&' : '?'}retry=${retry}` : src;
  return (
    <span className="chat-video-attachment">
      <video
        ref={videoRef}
        className="msg-image chat-video-element"
        controls={!failed}
        preload="metadata"
        src={finalSrc}
        onWaiting={() => setBusy(true)}
        onCanPlay={() => { setBusy(false); setFailed(false); }}
        onPlaying={() => setBusy(false)}
        onError={() => { setBusy(false); setFailed(true); }}
      />
      {busy && !failed ? <span className="chat-media-loading"><i /> 视频缓冲中…</span> : null}
      {failed ? (
        <span className="chat-media-error">
          视频加载失败
          <button type="button" onClick={() => { setFailed(false); setBusy(true); setRetry((v) => v + 1); }}>重试</button>
        </span>
      ) : null}
      <span className="sr-only">{name}</span>
    </span>
  );
}

const EMOJIS = ['😀', '😄', '😁', '😊', '🙂', '😉', '😎', '🤝', '👍', '👏', '🙌', '💪', '🔥', '✨', '💡', '✅', '📌', '🎯', '🚀', '🌱', '☕', '🎉', '❤️', '🙏'];

export default function ChatPage() {
  const { data, me, toast, refresh, typing, wsState, clearUnread, confirm, onWsEvent } = useApp();
  const { startCall: startDirectCall } = useCall();
  const { id } = useParams();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const listMode = searchParams.get('list') === '1';

  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'unread' | 'group'>('all');
  const [chatSearch, setChatSearch] = useState('');
  const [searchOpen, setSearchOpen] = useState(false);
  const [draft, setDraft] = useState('');
  const [replyTo, setReplyTo] = useState<Message | null>(null);
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [sending, setSending] = useState(false);
  const [decrypted, setDecrypted] = useState<Record<string, string>>({});
  const [infoOpen, setInfoOpen] = useState(false);
  const [newChatOpen, setNewChatOpen] = useState(false);
  const [forwardMsg, setForwardMsg] = useState<Message | null>(null);
  const [recording, setRecording] = useState(false);
  const [recordSeconds, setRecordSeconds] = useState(0);
  const [dingOpen, setDingOpen] = useState(false);
  const [dingText, setDingText] = useState('');
  const [addMemberOpen, setAddMemberOpen] = useState(false);
  const [addCandidates, setAddCandidates] = useState<string[]>([]);
  const [leaveOpen, setLeaveOpen] = useState(false);
  const [typingVisible, setTypingVisible] = useState(false);
  const [members, setMembers] = useState<string[]>([]);
  const [groupName, setGroupName] = useState('');
  const [memberQuery, setMemberQuery] = useState('');
  const [infoMemberQuery, setInfoMemberQuery] = useState('');
  const [addMemberQuery, setAddMemberQuery] = useState('');
  const [forwardQuery, setForwardQuery] = useState('');
  const [mentionOpen, setMentionOpen] = useState(false);
  const [mentionQuery, setMentionQuery] = useState('');
  const [mentionStart, setMentionStart] = useState(0);
  const [mentionIndex, setMentionIndex] = useState(0);
  const [olderMessages, setOlderMessages] = useState<Message[]>([]);
  const [hasMore, setHasMore] = useState(false);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [e2eState, setE2eState] = useState<ConversationE2E | null>(null);
  const [moreOpen, setMoreOpen] = useState(false);
  const [viewer, setViewer] = useState<{ images: { src: string; alt?: string }[]; index: number } | null>(null);
  const [uploadTasks, setUploadTasks] = useState<UploadTask[]>([]);
  const [savingFileId, setSavingFileId] = useState('');

  const fileRef = useRef<HTMLInputElement>(null);
  const imageRef = useRef<HTMLInputElement>(null);
  const bodyRef = useRef<HTMLDivElement>(null);
  const bottomRef = useRef<HTMLDivElement>(null);
  const composerRef = useRef<HTMLTextAreaElement>(null);
  const moreRef = useRef<HTMLDivElement>(null);
  const skipAutoScroll = useRef(false);
  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const mediaStreamRef = useRef<MediaStream | null>(null);
  const mediaChunksRef = useRef<Blob[]>([]);
  const recordStartRef = useRef<number>(0);
  const recordTimer = useRef<number | undefined>(undefined);
  const voiceHoldRef = useRef(false);
  const uploadControlsRef = useRef(new Map<string, {
    abort: AbortController;
    file: File;
    kind: ChatAttachmentKind;
    conversationId: string;
    duration?: number;
    session?: UploadSession;
    item?: { id: string; ext?: string };
    messageSent?: boolean;
    busy?: boolean;
  }>());
  const uploadQueueRef = useRef<string[]>([]);
  const uploadQueueRunningRef = useRef(false);

  const updateUploadTask = (key: string, patch: Partial<UploadTask>) => {
    setUploadTasks((current) => current.map((task) => task.key === key ? { ...task, ...patch } : task));
  };

  const dismissUploadTask = (task: UploadTask) => {
    if (task.status === 'error') void cancelUpload(task.session);
    uploadControlsRef.current.delete(task.key);
    setUploadTasks((current) => current.filter((item) => item.key !== task.key));
  };

  const cancelChatUpload = (task: UploadTask) => {
    const control = uploadControlsRef.current.get(task.key);
    if (!control) return;
    const queuedIndex = uploadQueueRef.current.indexOf(task.key);
    if (queuedIndex >= 0) {
      uploadQueueRef.current.splice(queuedIndex, 1);
      control.abort.abort();
      void cancelUpload(control.session);
      updateUploadTask(task.key, {
        status: 'canceled',
        error: '已取消上传；未发送的附件不会生成消息',
        session: control.session
      });
      return;
    }
    control.abort.abort();
  };

  const conversations = data?.conversations || [];
  const users = data?.users || [];

  const lastMessageOf = (convId: string) => {
    const list = (data?.messages || []).filter((m) => m.conversationId === convId);
    return list[list.length - 1];
  };

  const sorted = useMemo(() => {
    const pinned = (conv: Conversation) => (conv.pinned?.includes(me?.id || '') ? 1 : 0);
    return [...conversations].sort((a, b) => {
      const pinDiff = pinned(b) - pinned(a);
      if (pinDiff !== 0) return pinDiff;
      const at = lastMessageOf(a.id)?.createdAt || a.createdAt;
      const bt = lastMessageOf(b.id)?.createdAt || b.createdAt;
      return new Date(bt).getTime() - new Date(at).getTime();
    });
  }, [conversations, data?.messages, me?.id]);

  const active = conversations.find((conv) => conv.id === id);
  const peerId = active?.type === 'direct' ? active.memberIds.find((uid) => uid !== me?.id) : null;
  const peerKey = peerId ? data?.publicKeys?.[peerId] : null;
  const ownKey = me ? data?.publicKeys?.[me.id] : null;
  const directSecure = Boolean(peerId && peerKey && ownKey);
  const groupSecure = Boolean(e2eState);
  const isOrganizationGroup = (conv?: Conversation | null) =>
    conv?.type === 'group' && Boolean(conv.allHands || conv.departmentId);
  const activeOrganizationGroup = isOrganizationGroup(active);

  useEffect(() => {
    if (!id && !listMode && sorted.length > 0 && window.matchMedia('(min-width: 761px)').matches) {
      navigate(`/chat/${sorted[0].id}`, { replace: true });
    }
  }, [id, sorted, navigate, listMode]);

  const unreadOf = (conv: Conversation) => {
    if (!me) return 0;
    if (conv.id === active?.id) return 0;
    const serverCount = data?.unreadCounts?.[conv.id];
    if (typeof serverCount === 'number') return serverCount;
    return (data?.messages || []).filter(
      (m) => m.conversationId === conv.id && m.senderId !== me.id && !m.readBy.includes(me.id) && !m.recalled
    ).length;
  };

  const messages = useMemo(() => {
    const merged = new Map<string, Message>();
    [...olderMessages, ...(data?.messages || []).filter((m) => m.conversationId === active?.id)].forEach((m) =>
      merged.set(m.id, m)
    );
    return [...merged.values()].sort(
      (a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()
    );
  }, [data?.messages, active?.id, olderMessages]);

  const shownMessages = useMemo(() => {
    if (!chatSearch.trim()) return messages;
    const term = chatSearch.trim().toLowerCase();
    return messages.filter((m) => {
      const text = m.encrypted ? decrypted[m.id] || '' : m.content;
      return text.toLowerCase().includes(term) || m.meta?.name?.toLowerCase().includes(term);
    });
  }, [messages, chatSearch, decrypted]);

  const imageMessages = messages.filter((m) => m.type === 'image' && Boolean(m.meta?.url) && !m.recalled);

  useEffect(() => {
    setOlderMessages([]);
    const base = (data?.messages || []).filter((m) => m.conversationId === active?.id).length;
    setHasMore(base >= (data?.messagePageSize || 60));
  }, [active?.id]);

  useEffect(() => {
    if (!active || document.hidden) return;
    api
      .post(`/api/conversations/${active.id}/read`)
      .then(() => clearUnread(active.id))
      .catch(() => undefined);
  }, [active?.id]);

  useEffect(() => {
    const markVisibleRead = () => {
      if (document.hidden || !id) return;
      api.post(`/api/conversations/${id}/read`)
        .then(() => clearUnread(id))
        .catch(() => undefined);
    };
    const onVisibility = () => {
      if (!document.hidden) markVisibleRead();
    };
    document.addEventListener('visibilitychange', onVisibility);
    const unsubscribe = onWsEvent((event) => {
      if (event.type === 'message:new' && event.message?.conversationId === id &&
          event.message?.senderId !== me?.id && !document.hidden) {
        markVisibleRead();
      }
      if (event.type === 'conversation:history-cleared' &&
          event.userId === me?.id && event.conversationId === id) {
        setOlderMessages([]);
        setHasMore(false);
      }
    });
    return () => {
      document.removeEventListener('visibilitychange', onVisibility);
      unsubscribe();
    };
  }, [id, me?.id, onWsEvent, clearUnread]);

  useEffect(() => {
    if (!me) return;
    const migrationKey = `wepo.favorites.migrated.${me.id}`;
    if (localStorage.getItem(migrationKey) === '1') return;
    let list: any[] = [];
    try {
      const parsed = JSON.parse(localStorage.getItem('wepo.favorites') || '[]');
      list = Array.isArray(parsed) ? parsed : [];
    } catch {
      list = [];
    }
    const legacy = list.filter((item) => item.kind === 'message' || item.messageId);
    if (legacy.length === 0) {
      localStorage.setItem(migrationKey, '1');
      return;
    }
    Promise.allSettled(legacy.map((item) => {
      const messageId = String(item.messageId || item.id);
      if (!messageId.startsWith('m')) return Promise.resolve();
      return api.post(`/api/messages/${messageId}/favorite`, { favorite: true, favoriteAt: item.at });
    })).then(() => {
      localStorage.setItem(migrationKey, '1');
      return refresh();
    }).catch(() => undefined);
  }, [me?.id]);

  useEffect(() => {
    setMentionOpen(false);
    setMentionQuery('');
    setInfoMemberQuery('');
    setAddMemberQuery('');
    setForwardQuery('');
    setMoreOpen(false);
  }, [active?.id]);

  useEffect(() => {
    if (!moreOpen) return;
    const close = (event: MouseEvent) => {
      if (moreRef.current && !moreRef.current.contains(event.target as Node)) setMoreOpen(false);
    };
    document.addEventListener('mousedown', close);
    return () => document.removeEventListener('mousedown', close);
  }, [moreOpen]);

  const loadOlder = async () => {
    if (!active || loadingOlder || !hasMore || messages.length === 0) return;
    setLoadingOlder(true);
    const body = bodyRef.current;
    const previousHeight = body?.scrollHeight || 0;
    const previousTop = body?.scrollTop || 0;
    try {
      const result = await api.get<{ messages: Message[]; hasMore: boolean }>(
        `/api/conversations/${active.id}/messages?before=${encodeURIComponent(messages[0].createdAt)}&limit=50`
      );
      skipAutoScroll.current = true;
      setOlderMessages((prev) => {
        const map = new Map<string, Message>(prev.map((m) => [m.id, m]));
        result.messages.forEach((m) => map.set(m.id, m));
        return [...map.values()];
      });
      setHasMore(result.hasMore);
      window.requestAnimationFrame(() => {
        if (body) body.scrollTop = previousTop + (body.scrollHeight - previousHeight);
      });
    } catch (error: any) {
      toast('加载历史消息失败', error.message, 'danger');
    } finally {
      setLoadingOlder(false);
    }
  };

  useEffect(() => {
    setE2eState(active?.e2e || null);
    if (!active || active.type === 'system' || isOrganizationGroup(active)) return;
    if (active.e2e) return;
    let cancelled = false;
    api
      .get<{ e2e: ConversationE2E | null }>(`/api/conversations/${active.id}/e2e`)
      .then((result) => {
        if (!cancelled && result.e2e) setE2eState(result.e2e);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [active?.id, active?.e2e]);

  useEffect(() => {
    const targets = messages.filter((m) => m.encrypted && m.iv && decrypted[m.id] === undefined);
    if (targets.length === 0 || !active || !me) return;
    let cancelled = false;
    (async () => {
      const map: Record<string, string> = {};
      for (const message of targets) {
        if (message.e2e === 'direct' && peerKey) {
          map[message.id] = await decryptDirect(me.id, active.id, peerKey, message.content, message.iv!);
        } else if (message.e2e === 'group' && e2eState && data?.publicKeys?.[e2eState.createdBy]) {
          map[message.id] = await decryptGroup(
            me.id,
            active.id,
            e2eState,
            data.publicKeys[e2eState.createdBy],
            message.content,
            message.iv!
          );
        } else {
          map[message.id] = '［无法解密：缺少会话密钥］';
        }
      }
      if (!cancelled) setDecrypted((prev) => ({ ...prev, ...map }));
    })();
    return () => {
      cancelled = true;
    };
  }, [active?.id, messages.length, peerKey, e2eState, data?.publicKeys]);

  useEffect(() => {
    if (skipAutoScroll.current) {
      skipAutoScroll.current = false;
      return;
    }
    bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' });
  }, [active?.id, messages.length]);

  useEffect(() => {
    if (!typing || typing.conversationId !== active?.id) {
      setTypingVisible(false);
      return;
    }
    setTypingVisible(true);
    const timer = window.setTimeout(() => setTypingVisible(false), 3200);
    return () => window.clearTimeout(timer);
  }, [typing?.at, active?.id]);

  useEffect(() => {
    if (!recording) {
      if (recordTimer.current) window.clearInterval(recordTimer.current);
      return;
    }
    recordTimer.current = window.setInterval(() => setRecordSeconds((prev) => prev + 1), 1000);
    return () => {
      if (recordTimer.current) window.clearInterval(recordTimer.current);
    };
  }, [recording]);

  useEffect(() => {
    return () => {
      mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
      if (mediaRecorderRef.current && mediaRecorderRef.current.state === 'recording') {
        mediaRecorderRef.current.onstop = null;
        mediaRecorderRef.current.stop();
      }
    };
  }, []);

  const textOf = (message: Message) => {
    if (message.recalled) return '该消息已撤回';
    if (message.encrypted) return decrypted[message.id] ?? '正在解密…';
    return message.content;
  };

  const previewOf = (message?: Message) => {
    if (!message) return '暂无消息';
    if (message.recalled) return '消息已撤回';
    if (message.type === 'image') return '[图片]';
    if (message.type === 'video') return '[视频]';
    if (message.type === 'file') return `[文件] ${message.meta?.name || ''}`;
    if (message.type === 'voice') return `[语音] ${message.meta?.duration || 0}s`;
    if (message.encrypted) return '加密消息';
    return message.content;
  };

  const send = async () => {
    if (!active || !draft.trim() || sending || !me || !data) return;
    const text = draft.trim();
    setSending(true);
    try {
      const mentionTargets: string[] = [];
      if (active.type === 'group') {
        const pool: User[] = activeOrganizationGroup && active.allHands
          ? data.users.filter((user) => user.role !== 'bot')
          : (active.memberIds || [])
              .map((uid) => data.users.find((user) => user.id === uid))
              .filter((user): user is User => Boolean(user));
        if (text.includes('@所有人') && canMentionAll) {
          mentionTargets.push('all');
        }
        for (const user of pool) {
          if (text.includes('@' + user.name)) mentionTargets.push(user.id);
        }
      }
      let payload: Record<string, unknown> = {
        type: 'text',
        content: text,
        meta: {},
        replyTo: replyTo?.id || null,
        clientId: crypto.randomUUID(),
        mentions: mentionTargets
      };
      if (encryptionEnabled() && active.type !== 'system') {
        try {
          if (active.type === 'direct' && peerKey) {
            const encrypted = await encryptDirect(me.id, active.id, peerKey, text);
            payload = { ...payload, ...encrypted, encrypted: true, e2e: 'direct' };
          } else if (active.type === 'group' && !activeOrganizationGroup) {
            const members = (active.memberIds || []).filter((uid) => uid !== 'bot');
            const memberKeys = members
              .map((uid) => ({ userId: uid, publicKey: data.publicKeys?.[uid] }))
              .filter((item): item is { userId: string; publicKey: JsonWebKey } => Boolean(item.publicKey));
            let e2e = e2eState || active.e2e || null;
            if (memberKeys.length === members.length) {
              if (!e2e) {
                const created = await createGroupKey(me.id, active.id, memberKeys);
                try {
                  const stored = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${active.id}/e2e`, {
                    envelopes: created.envelopes,
                    createdBy: me.id
                  });
                  e2e = stored.e2e;
                } catch {
                  const fresh = await api.get<{ e2e: ConversationE2E | null }>(`/api/conversations/${active.id}/e2e`);
                  e2e = fresh.e2e;
                }
                if (e2e) setE2eState(e2e);
              }
              const creatorKey = e2e ? data.publicKeys?.[e2e.createdBy] : null;
              if (e2e && creatorKey) {
                const encrypted = await encryptGroup(me.id, active.id, e2e, creatorKey, text);
                payload = { ...payload, ...encrypted, encrypted: true, e2e: 'group' };
              }
            } else {
              toast('部分成员未启用加密', '已以普通消息发送；所有成员登录并注册密钥后自动启用群密钥', 'default');
            }
          }
        } catch (error) {
          console.error('[wepo] 消息加密失败', error);
          toast('加密失败', '已以普通消息发送，请检查会话密钥状态', 'danger');
        }
      }
      await api.post(`/api/conversations/${active.id}/messages`, payload);
      setDraft('');
      setReplyTo(null);
      setEmojiOpen(false);
      setMentionOpen(false);
      setMentionQuery('');
      if (wsState !== 'online') await refresh();
    } catch (err: any) {
      toast('发送失败', err.message, 'danger');
    } finally {
      setSending(false);
    }
  };

  const deliverAttachment = async (
    conversationId: string,
    file: File,
    item: { id: string; ext?: string },
    kind: ChatAttachmentKind,
    clientId: string,
    duration?: number
  ) => {
    const meta: Record<string, unknown> = {
      name: file.name,
      size: file.size,
      url: `/api/files/${item.id}`,
      fileId: item.id,
      ext: item.ext || file.name.split('.').pop()
    };
    if (kind === 'voice') meta.duration = duration || 1;
    await api.post(`/api/conversations/${conversationId}/messages`, {
      type: kind,
      content: '',
      meta,
      clientId
    });
  };

  const runChatUpload = async (key: string) => {
    const control = uploadControlsRef.current.get(key);
    if (!control || control.busy) return;
    control.busy = true;
    updateUploadTask(key, { status: 'uploading', error: undefined, phase: 'uploading' });
    try {
      const item = control.item || await uploadFile(control.file, {
        source: 'message',
        signal: control.abort.signal,
        session: control.session,
        onSession: (session) => {
          control.session = session;
          updateUploadTask(key, { session });
        },
        onProgress: (progress) => updateUploadTask(key, progress)
      });
      control.item = item;
      control.session = undefined;
      updateUploadTask(key, { status: 'done', loaded: control.file.size, percent: 100, phase: 'processing' });
      if (!control.messageSent) {
        await deliverAttachment(control.conversationId, control.file, item, control.kind, key, control.duration);
        control.messageSent = true;
      }
      toast(control.kind === 'voice' ? '语音已发送' : '已发送', control.file.name, 'success');
      window.setTimeout(() => {
        uploadControlsRef.current.delete(key);
        setUploadTasks((current) => current.filter((task) => task.key !== key || task.status !== 'done'));
      }, 6000);
    } catch (error: any) {
      control.session = error instanceof UploadError ? error.session || control.session : control.session;
      if (error?.code === 'ABORTED') {
        updateUploadTask(key, { status: 'canceled', error: '已取消上传；未发送的附件不会生成消息', session: control.session });
        return;
      }
      const description = control.item
        ? `附件已上传，但消息发送失败：${error.message || '请重试'}`
        : error.message || '上传失败，请重试';
      updateUploadTask(key, { status: 'error', error: description, session: control.session });
      toast(control.item ? '消息发送失败' : '上传失败', `${control.file.name}：${error.message}`, 'danger');
    } finally {
      control.busy = false;
    }
  };

  const pumpChatUploadQueue = async () => {
    if (uploadQueueRunningRef.current) return;
    uploadQueueRunningRef.current = true;
    try {
      while (uploadQueueRef.current.length > 0) {
        const key = uploadQueueRef.current.shift();
        if (!key || !uploadControlsRef.current.has(key)) continue;
        await runChatUpload(key);
      }
    } finally {
      uploadQueueRunningRef.current = false;
    }
  };

  const enqueueChatUpload = (key: string) => {
    if (!uploadQueueRef.current.includes(key)) uploadQueueRef.current.push(key);
    void pumpChatUploadQueue();
  };

  const uploadAndSend = (
    file: File,
    kind: ChatAttachmentKind = chatAttachmentKind(file),
    options: { conversationId?: string; duration?: number } = {}
  ) => {
    const conversationId = options.conversationId || active?.id;
    if (!conversationId) return;
    if (file.size > MAX_UPLOAD_SIZE) {
      toast('文件过大', '单个文件不能超过 15 GiB；实际上传还受服务器磁盘和网关限制', 'danger');
      return;
    }
    if (!file.size) {
      toast('无法发送空文件', file.name, 'danger');
      return;
    }
    const key = `upload-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`;
    const abort = new AbortController();
    uploadControlsRef.current.set(key, { abort, file, kind, conversationId, duration: options.duration });
    setUploadTasks((current) => [
      ...current,
      { key, name: file.name, loaded: 0, total: file.size, percent: 0, speed: 0, status: 'uploading', phase: 'uploading' }
    ]);
    enqueueChatUpload(key);
  };

  const retryChatUpload = (task: UploadTask) => {
    const control = uploadControlsRef.current.get(task.key);
    if (!control) {
      toast('无法续传', '请重新选择文件', 'danger');
      return;
    }
    control.abort = new AbortController();
    updateUploadTask(task.key, { status: 'uploading', error: undefined, phase: 'uploading' });
    enqueueChatUpload(task.key);
  };

  const startRecording = async () => {
    if (!active) return;
    if (!navigator.mediaDevices?.getUserMedia || typeof window.MediaRecorder === 'undefined') {
      toast('无法录音', '当前浏览器不支持录音', 'danger');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      if (!voiceHoldRef.current) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      mediaStreamRef.current = stream;
      const preferredMime = ['audio/webm;codecs=opus', 'audio/webm', 'audio/ogg;codecs=opus', 'audio/mp4'].find(
        (type) => typeof MediaRecorder.isTypeSupported === 'function' && MediaRecorder.isTypeSupported(type)
      );
      const recorder = new MediaRecorder(stream, preferredMime ? { mimeType: preferredMime } : undefined);
      mediaChunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data.size > 0) mediaChunksRef.current.push(event.data);
      };
      recorder.onstop = async () => {
        const duration = Math.max(1, Math.round((Date.now() - recordStartRef.current) / 1000));
        const chunks = mediaChunksRef.current;
        mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
        mediaStreamRef.current = null;
        mediaRecorderRef.current = null;
        if (chunks.length === 0) return;
        const blob = new Blob(chunks, { type: recorder.mimeType || 'audio/webm' });
        const ext = blob.type.includes('mp4') ? 'm4a' : blob.type.includes('ogg') ? 'ogg' : 'webm';
        const file = new File([blob], `语音-${Date.now()}.${ext}`, { type: blob.type });
        uploadAndSend(file, 'voice', { conversationId: active.id, duration });
      };
      recorder.start();
      mediaRecorderRef.current = recorder;
      recordStartRef.current = Date.now();
      setRecordSeconds(0);
      setRecording(true);
      if (!voiceHoldRef.current) stopRecording();
    } catch {
      toast('麦克风未授权', '请在浏览器设置中允许使用麦克风', 'danger');
    }
  };

  const stopRecording = () => {
    setRecording(false);
    if (mediaRecorderRef.current?.state === 'recording') {
      mediaRecorderRef.current.stop();
    } else {
      mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
    }
  };

  const canRecall = (message: Message) =>
    Boolean(
      me &&
        message.senderId === me.id &&
        !message.recalled &&
        Date.now() - new Date(message.createdAt).getTime() <= 3 * 60 * 1000
    );

  const saveAttachmentToDrive = async (message: Message) => {
    const fileId = String(message.meta?.fileId || '');
    if (!fileId || savingFileId) return;
    setSavingFileId(fileId);
    try {
      await api.post(`/api/drive/${encodeURIComponent(fileId)}/save`, { parentId: null });
      await refresh();
      toast('已存入云盘', message.meta?.name ? String(message.meta.name) : '可在云端存储中查看', 'success');
    } catch (error: any) {
      toast('存入云盘失败', error.message, 'danger');
    } finally {
      setSavingFileId('');
    }
  };

  const clearMyHistory = () => {
    if (!active) return;
    const conversationId = active.id;
    confirm({
      title: '删除我的聊天记录？',
      message: '将清除你在当前会话中的历史消息、未读和列表预览，且无法恢复。对方及其他成员的记录不受影响。',
      confirmText: '仅删除我的',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/conversations/${encodeURIComponent(conversationId)}/messages`);
          setOlderMessages([]);
          setHasMore(false);
          await refresh();
          toast('已删除你的聊天记录', '其他成员的记录保持不变', 'success');
        } catch (err: any) {
          toast('删除失败', err.message, 'danger');
          throw err;
        }
      }
    });
  };

  const recall = (message: Message) => {
    if (!canRecall(message)) {
      toast('无法撤回', '只能撤回 3 分钟内发送的消息', 'danger');
      return;
    }
    confirm({
      title: '撤回这条消息？',
      message: '撤回后消息内容将从双方会话中清除，且无法恢复。',
      confirmText: '确认撤回',
      danger: true,
      onConfirm: async () => {
        try {
          await api.post(`/api/messages/${message.id}/recall`);
          if (wsState !== 'online') await refresh();
          toast('已撤回', '消息已从双方会话中撤回', 'success');
        } catch (err: any) {
          toast('撤回失败', err.message, 'danger');
          throw err;
        }
      }
    });
  };

  const copyMessage = async (message: Message) => {
    try {
      await navigator.clipboard.writeText(textOf(message));
      toast('已复制', undefined, 'success');
    } catch {
      toast('复制失败', '浏览器未授权剪贴板', 'danger');
    }
  };

  const toggleFavorite = async (message: Message) => {
    if (!me) return;
    const exists = Boolean(message.favoritedBy?.includes(me.id));
    const previousAt = message.favoriteAt?.[me.id];
    const next = !exists;
    try {
      await api.post(`/api/messages/${message.id}/favorite`, {
        favorite: next,
        favoriteAt: previousAt || new Date().toISOString()
      });
      await refresh();
      toast(
        next ? '已加入收藏' : '已取消收藏',
        next ? '可在工具箱-收藏与笔记中查看' : '可在提示消失前撤销',
        'success',
        {
          label: '撤销',
          onClick: async () => {
            await api.post(`/api/messages/${message.id}/favorite`, {
              favorite: exists,
              favoriteAt: previousAt
            });
            await refresh();
            toast(exists ? '已恢复收藏' : '已取消收藏', undefined, 'success');
          }
        }
      );
    } catch (error: any) {
      toast('收藏操作失败', error.message, 'danger');
    }
  };

  const encryptForConversation = async (conv: Conversation, text: string) => {
    if (!encryptionEnabled() || !me || !data || conv.type === 'system') return null;
    try {
      if (conv.type === 'direct') {
        const peer = conv.memberIds.find((uid) => uid !== me.id);
        const key = peer ? data.publicKeys?.[peer] : null;
        if (!peer || !key) return null;
        return { ...(await encryptDirect(me.id, conv.id, key, text)), encrypted: true, e2e: 'direct' as const };
      }
      if (conv.type === 'group' && !isOrganizationGroup(conv)) {
        const groupMembers = (conv.memberIds || []).filter((uid) => uid !== 'bot');
        const memberKeys = groupMembers
          .map((uid) => ({ userId: uid, publicKey: data.publicKeys?.[uid] }))
          .filter((item): item is { userId: string; publicKey: JsonWebKey } => Boolean(item.publicKey));
        if (groupMembers.length === 0 || memberKeys.length !== groupMembers.length) return null;
        let e2e = conv.e2e || null;
        if (!e2e) {
          const created = await createGroupKey(me.id, conv.id, memberKeys);
          const stored = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${conv.id}/e2e`, {
            envelopes: created.envelopes,
            createdBy: me.id
          });
          e2e = stored.e2e;
        }
        const creatorKey = e2e ? data.publicKeys?.[e2e.createdBy] : null;
        if (!e2e || !creatorKey) return null;
        if (conv.id === active?.id) setE2eState(e2e);
        return { ...(await encryptGroup(me.id, conv.id, e2e, creatorKey, text)), encrypted: true, e2e: 'group' as const };
      }
    } catch (error) {
      console.error('[wepo] 转发加密失败', error);
    }
    return null;
  };

  const forwardTo = async (conv: Conversation) => {
    if (!forwardMsg) return;
    if (forwardMsg.recalled) {
      toast('无法转发', '已撤回的消息不能转发', 'danger');
      return;
    }
    try {
      const plain = forwardMsg.type === 'text' ? textOf(forwardMsg) : '';
      let payload: Record<string, unknown> = {
        type: forwardMsg.type,
        content: plain,
        meta: forwardMsg.meta,
        replyTo: null,
        clientId: crypto.randomUUID()
      };
      const encrypted = forwardMsg.type === 'text' ? await encryptForConversation(conv, plain) : null;
      if (encrypted) payload = { ...payload, ...encrypted };
      await api.post(`/api/conversations/${conv.id}/messages`, payload);
      setForwardMsg(null);
      setForwardQuery('');
      toast(
        '已转发',
        encrypted || conv.type === 'system' || !encryptionEnabled() || conv.type === 'direct'
          ? `发送至「${conv.name}」`
          : `发送至「${conv.name}」· 部分成员未启用加密，已以普通消息转发`,
        'success'
      );
    } catch (err: any) {
      toast('转发失败', err.message, 'danger');
    }
  };

  const createConversation = async () => {
    if (members.length === 0) {
      toast('请选择成员', undefined, 'danger');
      return;
    }
    try {
      const result = members.length === 1
        ? await api.post<{ conversation: Conversation }>('/api/conversations', { type: 'direct', memberIds: members })
        : await api.post<{ conversation: Conversation }>('/api/conversations', {
            type: 'group',
            name: groupName || '新建群聊',
            memberIds: members
          });
      setNewChatOpen(false);
      setMembers([]);
      setGroupName('');
      setMemberQuery('');
      await refresh();
      navigate(`/chat/${result.conversation.id}`);
      toast('会话已创建', result.conversation.name, 'success');
    } catch (err: any) {
      if (err instanceof ApiError && err.code === 'FRIEND_REQUIRED' && members.length === 1) {
        const target = users.find((user) => user.id === members[0]);
        toast('需要先成为好友', err.message, 'danger', {
          label: '去通讯录申请',
          onClick: () => navigate(target ? `/contacts?u=${target.id}` : '/contacts?friends=friends')
        }, 9000);
      } else {
        toast('创建失败', err.message, 'danger');
      }
    }
  };

  const sendDing = async () => {
    if (!active || !dingText.trim()) {
      toast('请输入 DING 内容', undefined, 'danger');
      return;
    }
    try {
      const result = await api.post<{ dinged: number }>(`/api/conversations/${active.id}/ding`, { text: dingText.trim() });
      setDingOpen(false);
      setDingText('');
      toast('DING 已发送', `已提醒 ${result.dinged} 位成员`, 'success');
    } catch (err: any) {
      toast('DING 发送失败', err.message, 'danger');
    }
  };

  const addMembers = async () => {
    if (!active || addCandidates.length === 0) return;
    try {
      await api.post(`/api/conversations/${active.id}/members`, { memberIds: addCandidates });
      setAddMemberOpen(false);
      setAddCandidates([]);
      await refresh();
      toast('成员已加入', `新增 ${addCandidates.length} 人`, 'success');
    } catch (err: any) {
      toast('添加失败', err.message, 'danger');
    }
  };

  const startCall = (mode: 'audio' | 'video') => {
    if (!active || !me) return;
    if (active.type !== 'direct') {
      navigate('/meetings');
      return;
    }
    const peerId = active.memberIds.find((uid) => uid !== me.id);
    if (!peerId) return;
    const peer = users.find((user) => user.id === peerId);
    startDirectCall(peerId, peer?.name || active.name, mode);
  };

  const leaveConversation = async () => {
    if (!active) return;
    try {
      await api.post(`/api/conversations/${active.id}/leave`);
      setLeaveOpen(false);
      setInfoOpen(false);
      await refresh();
      navigate('/chat?list=1');
      toast('已退出会话', active.name, 'success');
    } catch (err: any) {
      toast('退出失败', err.message, 'danger');
    }
  };

  const togglePin = async () => {
    if (!active) return;
    try {
      const result = await api.post<{ pinned: boolean }>(`/api/conversations/${active.id}/pin`);
      toast(result.pinned ? '已置顶会话' : '已取消置顶', active.name, 'success');
      await refresh();
    } catch (err: any) {
      toast('操作失败', err.message, 'danger');
    }
  };

  const toggleMute = async () => {
    if (!active) return;
    try {
      const result = await api.post<{ muted: boolean }>(`/api/conversations/${active.id}/mute`);
      toast(result.muted ? '已开启免打扰' : '已关闭免打扰', active.name, 'success');
      await refresh();
    } catch (err: any) {
      toast('操作失败', err.message, 'danger');
    }
  };

  const filteredConversations = sorted.filter((conv) => {
    if (filter === 'unread' && unreadOf(conv) === 0) return false;
    if (filter === 'group' && conv.type === 'direct') return false;
    if (query.trim()) {
      const term = query.trim().toLowerCase();
      if (!conv.name.toLowerCase().includes(term)) return false;
    }
    return true;
  });

  if (!data || !me) return null;

  const userOf = (userId: string): User | undefined => users.find((u) => u.id === userId);
  const memberUsers = active
    ? active.allHands
      ? users.filter((u) => u.role !== 'bot')
      : (active.memberIds || []).map(userOf).filter((u): u is User => Boolean(u))
    : [];

  const canMentionAll = Boolean(
    active && active.type === 'group' &&
      (me.role === 'admin' || me.role === 'exec' || active.ownerId === me.id || active.adminIds?.includes(me.id))
  );
  const mentionPool = active?.allHands ? users.filter((u) => u.role !== 'bot') : memberUsers;
  const canManageActiveGroup = Boolean(
    active && !activeOrganizationGroup &&
      (active.ownerId === me.id || me.role === 'admin' || me.role === 'exec' || active.adminIds?.includes(me.id))
  );
  const canDingActiveGroup = Boolean(
    active && (!activeOrganizationGroup || active.ownerId === me.id || me.role === 'admin' || me.role === 'exec')
  );
  const filteredMembers = memberUsers.filter((user) => {
    const term = infoMemberQuery.trim();
    return !term || user.name.includes(term) || user.title.includes(term);
  });
  const mentionList: { key: string; label: string; sub: string; user?: User; all?: boolean }[] = [];
  if (mentionOpen && active && active.type === 'group') {
    if (canMentionAll) mentionList.push({ key: '@all', label: '所有人', sub: '提醒群内全部成员', all: true });
    mentionPool
      .filter((u) => !mentionQuery || u.name.includes(mentionQuery) || u.title.includes(mentionQuery))
      .slice(0, 12)
      .forEach((u) => mentionList.push({ key: u.id, label: u.name, sub: u.title, user: u }));
  }

  const updateMentionState = (value: string, caret: number) => {
    if (!active || active.type !== 'group') {
      setMentionOpen(false);
      return;
    }
    const match = /@([^\s@]*)$/.exec(value.slice(0, caret));
    if (!match) {
      setMentionOpen(false);
      setMentionQuery('');
      return;
    }
    setMentionStart(caret - match[0].length);
    setMentionQuery(match[1]);
    setMentionIndex(0);
    setMentionOpen(true);
  };

  const insertMention = () => {
    if (!active || active.type !== 'group') {
      toast('仅群聊可用', '单聊中直接输入文字即可', 'default');
      return;
    }
    const element = composerRef.current;
    const caret = element?.selectionStart ?? draft.length;
    const before = draft.slice(0, caret);
    const after = draft.slice(caret);
    const prefix = before && !/\s$/.test(before) ? ' @' : '@';
    setDraft(`${before}${prefix}${after}`);
    setMentionStart(before.length + (prefix.length > 1 ? 1 : 0));
    setMentionQuery('');
    setMentionIndex(0);
    setMentionOpen(true);
    window.requestAnimationFrame(() => {
      element?.focus();
      const position = before.length + prefix.length;
      element?.setSelectionRange(position, position);
    });
  };

  const chooseMention = (item: { key: string; label: string; sub: string; user?: User; all?: boolean }) => {
    const element = composerRef.current;
    const caret = element?.selectionStart ?? draft.length;
    const label = item.all ? '@所有人' : `@${item.label}`;
    const next = `${draft.slice(0, mentionStart)}${label} ${draft.slice(caret)}`;
    setDraft(next);
    setMentionOpen(false);
    setMentionQuery('');
    window.requestAnimationFrame(() => {
      element?.focus();
      const position = mentionStart + label.length + 1;
      element?.setSelectionRange(position, position);
    });
  };

  const openProfile = (userId: string) => navigate(`/contacts?u=${userId}`);

  return (
    <div className={`chat-layout${active && !listMode ? ' has-active' : ''}`}>
      <aside className="conv-pane">
        <div className="conv-head">
          <div className="conv-title-row">
            <div>
              <span className="eyebrow">MESSAGES / 01</span>
              <h2>消息</h2>
            </div>
            <div className="row" style={{ gap: 4 }}>
              <span className="mono">REALTIME</span>
              <IconBtn label="发起会话" onClick={() => setNewChatOpen(true)}>
                <Plus size={17} />
              </IconBtn>
            </div>
          </div>
          <div className="conv-search">
            <Search size={13} />
            <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="搜索会话" />
          </div>
          <div className="conv-filters">
            {[
              ['all', '全部'],
              ['unread', '未读'],
              ['group', '群组']
            ].map(([key, label]) => (
              <button
                key={key}
                className={`filter-btn${filter === key ? ' active' : ''}`}
                onClick={() => setFilter(key as typeof filter)}
              >
                {label}
              </button>
            ))}
          </div>
        </div>

        <div className="conv-list">
          {filteredConversations.map((conv) => {
            const last = lastMessageOf(conv.id);
            const unread = unreadOf(conv);
            const pinned = conv.pinned?.includes(me.id);
            const muted = conv.muted?.includes(me.id);
            return (
              <button
                key={conv.id}
                className={`conv-item${conv.id === active?.id ? ' active' : ''}`}
                onClick={() => navigate(`/chat/${conv.id}`)}
              >
                <Avatar name={groupLabel(conv.name, conv.type)} id={conv.id} size={40} square={conv.type !== 'direct'} />
                <div className="conv-main">
                  <div className="conv-name">
                    {pinned ? <Pin size={10} /> : null}
                    <span className="nowrap">{displayName(conv.name)}</span>
                    {conv.allHands ? <Tag tone="ink">10K</Tag> : conv.departmentId ? <Tag tone="ink">部门</Tag> : null}
                    {muted ? <BellOff size={10} color="var(--faint)" /> : null}
                  </div>
                  <span className="conv-preview">
                    {last?.senderId === me.id ? '我: ' : ''}
                    {previewOf(last)}
                  </span>
                </div>
                <div className="conv-side">
                  <span className="conv-time">{last ? conversationTime(last.createdAt) : ''}</span>
                  {unread > 0 ? <span className="unread">{unread > 99 ? '99+' : unread}</span> : null}
                </div>
              </button>
            );
          })}
          {filteredConversations.length === 0 ? (
            <Empty
              title={conversations.length === 0 ? '暂无会话' : '没有匹配的会话'}
              desc={conversations.length === 0 ? '点击右上角 + 发起单聊或群聊' : '试试其他关键词或筛选条件'}
            />
          ) : null}
        </div>
      </aside>

      {active ? (
        <section className="chat-main">
          <header className="chat-head">
            <div className="chat-head-left">
              <IconBtn label="返回会话列表" className="mobile-only" onClick={() => navigate('/chat?list=1')}>
                <ArrowLeft size={18} />
              </IconBtn>
              <button
                type="button"
                className="avatar-link"
                aria-label="查看会话资料"
                onClick={() => (peerId ? openProfile(peerId) : setInfoOpen(true))}
              >
                <Avatar name={groupLabel(active.name, active.type)} id={active.id} size={36} square={active.type !== 'direct'} />
              </button>
              <div>
                <h3>
                  <span className="nowrap">{displayName(active.name)}</span>
                  {active.allHands ? <Tag tone="acid">全员</Tag> : active.departmentId ? <Tag tone="acid">部门群</Tag> : null}
                </h3>
                <div className="chat-sub">
                  {active.type === 'direct' ? (
                    <>
                      <Lock size={9} className="lock" /> {!encryptionEnabled() ? '端到端加密未开启' : directSecure ? '端到端加密' : '对方未注册密钥'}
                      <span>·</span>
                      <span>{userOf(active.memberIds.find((uid) => uid !== me.id) || '')?.online ? '在线' : '离线'}</span>
                    </>
                  ) : active.type === 'system' ? (
                    <>
                      <ShieldCheck size={9} /> 平台内置 · 本地会话
                    </>
                  ) : (
                    <>
                      <Users size={9} /> {(active.memberCount || 0).toLocaleString()} 名成员
                      <span>·</span>
                      <Lock size={9} /> {!encryptionEnabled() ? '端到端加密未开启' : activeOrganizationGroup ? '传输加密' : groupSecure ? '群密钥加密' : '群密钥未就绪'}
                    </>
                  )}
                </div>
              </div>
            </div>
            <div className="chat-actions">
              <IconBtn label="搜索聊天记录" active={searchOpen} onClick={() => setSearchOpen((prev) => !prev)}>
                <Search size={17} />
              </IconBtn>
              {canDingActiveGroup ? (
                <IconBtn label="DING 提醒" onClick={() => setDingOpen(true)}>
                  <BellRing size={17} />
                </IconBtn>
              ) : null}
              <IconBtn label="语音通话" onClick={() => startCall('audio')}>
                <Phone size={17} />
              </IconBtn>
              <IconBtn label="视频通话" onClick={() => startCall('video')}>
                <Video size={17} />
              </IconBtn>
              <IconBtn label="会话信息" onClick={() => setInfoOpen(true)}>
                <Info size={17} />
              </IconBtn>
              <div className="chat-more-wrap" ref={moreRef}>
                <IconBtn label="更多操作" active={moreOpen} onClick={() => setMoreOpen((prev) => !prev)}>
                  <MoreHorizontal size={17} />
                </IconBtn>
                {moreOpen ? (
                  <div className="chat-more-menu">
                    <button onClick={() => { setMoreOpen(false); togglePin(); }}>
                      <Pin size={13} />
                      {active.pinned?.includes(me.id) ? '取消置顶' : '置顶会话'}
                    </button>
                    <button onClick={() => { setMoreOpen(false); toggleMute(); }}>
                      {active.muted?.includes(me.id) ? <BellRing size={13} /> : <BellOff size={13} />}
                      {active.muted?.includes(me.id) ? '关闭免打扰' : '消息免打扰'}
                    </button>
                    <button onClick={() => { setMoreOpen(false); setInfoOpen(true); }}>
                      <Info size={13} />
                      会话信息
                    </button>
                    <button className="is-danger" onClick={() => { setMoreOpen(false); clearMyHistory(); }}>
                      <Trash2 size={13} />
                      删除我的聊天记录
                    </button>
                    {active.type === 'direct' || !activeOrganizationGroup ? (
                      <button className="is-danger" onClick={() => { setMoreOpen(false); setLeaveOpen(true); }}>
                        <LogOut size={13} />
                        退出会话
                      </button>
                    ) : null}
                  </div>
                ) : null}
              </div>
            </div>
          </header>

          {searchOpen ? (
            <div className="chat-notice">
              <Search size={12} />
              <input
                autoFocus
                value={chatSearch}
                onChange={(event) => setChatSearch(event.target.value)}
                placeholder="搜索当前会话内容…"
                style={{ border: 0, background: 'transparent', outline: 'none', flex: 1, fontSize: 11 }}
              />
              <span className="mono">{shownMessages.length} 条结果</span>
              <IconBtn label="关闭搜索" onClick={() => { setSearchOpen(false); setChatSearch(''); }}>
                <X size={13} />
              </IconBtn>
            </div>
          ) : active.announcement ? (
            <div className="chat-notice">
              <span className="mono">NOTICE</span>
              <span className="nowrap">{active.announcement}</span>
            </div>
          ) : null}

          <div className="chat-body" ref={bodyRef}>
            {hasMore ? (
              <button className="load-older" onClick={loadOlder} disabled={loadingOlder}>
                {loadingOlder ? '正在加载…' : '加载更早的消息'}
              </button>
            ) : null}
            {shownMessages.length === 0 ? (
              <Empty title={chatSearch ? '没有找到相关消息' : '还没有消息'} desc={chatSearch ? '换个关键词试试' : '发送第一条消息，开始协作'} />
            ) : null}
            {shownMessages.map((message, index) => {
              const previous = shownMessages[index - 1];
              const showDate = !previous || dateKey(new Date(previous.createdAt)) !== dateKey(new Date(message.createdAt));
              const mine = message.senderId === me.id;
              const sender = userOf(message.senderId);
              const replied = message.replyTo ? messages.find((m) => m.id === message.replyTo) : null;
              const readers = typeof message.readCount === 'number'
                ? message.readCount
                : message.readBy.filter((uid) => uid !== me.id && uid !== 'bot').length;
              const recipientCount = message.recipientCount || 0;
              const receiptText = message.id.startsWith('local-') || message.id.startsWith('pending-')
                ? '发送中'
                : recipientCount > 1
                  ? message.isRead ? '全部已读' : readers > 0 ? `已读 ${readers}/${recipientCount}` : '已送达'
                  : message.isRead || readers > 0 ? '已读' : '已送达';
              const favorited = Boolean(me && message.favoritedBy?.includes(me.id));
              const recallable = canRecall(message);
              return (
                <div key={message.id} style={{ display: 'contents' }}>
                  {showDate ? (
                    <div className="chat-date">
                      {new Date(message.createdAt).toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'short' })}
                    </div>
                  ) : null}
                  {message.recalled || message.type === 'system' ? (
                    <div className="msg-row" style={{ justifyContent: 'center' }}>
                      <div className="bubble system">{message.recalled ? `${sender?.name || '对方'}撤回了一条消息` : message.content}</div>
                    </div>
                  ) : (
                    <motion.div
                      className={`msg-row${mine ? ' mine' : ''}`}
                      initial={{ opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      transition={{ duration: 0.26, ease: [0.16, 1, 0.3, 1] }}
                    >
                      <button
                        type="button"
                        className="avatar-link"
                        aria-label={`查看${displayName(sender?.name || '成员')}主页`}
                        onClick={() => openProfile(message.senderId)}
                      >
                        <Avatar name={sender?.name || '未知'} id={message.senderId} size={30} />
                      </button>
                      <div className="msg-col">
                        <div className="msg-meta">
                          {!mine ? <strong>{displayName(sender?.name || '未知')}</strong> : null}
                          <span>{formatTime(message.createdAt)}</span>
                          {mine ? <span>{receiptText}</span> : null}
                        </div>
                        <div className="bubble">
                          <div className="msg-actions">
                            <IconBtn label="回复" onClick={() => setReplyTo(message)}>
                              <Reply size={12} />
                            </IconBtn>
                            <IconBtn label="复制" onClick={() => copyMessage(message)}>
                              <Copy size={12} />
                            </IconBtn>
                            <IconBtn label="转发" onClick={() => setForwardMsg(message)}>
                              <Forward size={12} />
                            </IconBtn>
                            {message.meta?.fileId && ['file', 'image', 'video', 'voice'].includes(message.type) ? (
                              <IconBtn
                                label={savingFileId === String(message.meta.fileId) ? '正在存入云盘' : '存入云盘'}
                                disabled={savingFileId === String(message.meta.fileId)}
                                onClick={() => void saveAttachmentToDrive(message)}
                              >
                                <FolderPlus size={12} />
                              </IconBtn>
                            ) : null}
                            <IconBtn label={favorited ? '取消收藏' : '收藏'} onClick={() => toggleFavorite(message)}>
                              <Star size={12} fill={favorited ? 'currentColor' : 'none'} />
                            </IconBtn>
                            {mine && recallable ? (
                              <IconBtn label="撤回（3 分钟内）" onClick={() => recall(message)}>
                                <Trash2 size={12} />
                              </IconBtn>
                            ) : null}
                          </div>
                          {replied ? (
                            <div className="reply-quote">
                              {userOf(replied.senderId)?.name || '对方'}：{textOf(replied).slice(0, 40)}
                            </div>
                          ) : null}
                          {message.type === 'image' ? (
                            <button
                              type="button"
                              className="msg-image-btn"
                              onClick={() =>
                                setViewer({
                                  images: imageMessages.map((item) => ({
                                    src: String(item.meta?.url || ''),
                                    alt: String(item.meta?.name || '图片')
                                  })),
                                  index: Math.max(0, imageMessages.findIndex((item) => item.id === message.id))
                                })
                              }
                            >
                              <SmartImage
                                className="msg-image"
                                src={withFileToken(String(message.meta?.url || ''))}
                                alt={message.meta?.name || '图片'}
                                loading="lazy"
                              />
                            </button>
                          ) : message.type === 'file' ? (
                            <a
                              className="msg-file"
                              href={withFileToken(
                                message.meta?.url || `/api/drive/${message.meta?.fileId}/download`
                              )}
                              target="_blank"
                              rel="noreferrer"
                              download={message.meta?.name}
                            >
                              <span className="file-badge">{message.meta?.ext || 'FILE'}</span>
                              <div>
                                <strong>{message.meta?.name}</strong>
                                <span>{formatSize(Number(message.meta?.size || 0))}</span>
                              </div>
                              <Download size={14} style={{ marginLeft: 'auto' }} />
                            </a>
                          ) : message.type === 'voice' ? (
                            <div className="voice-bar" style={{ width: Math.min(250, 120 + Number(message.meta?.duration || 1) * 10) }}>
                              {message.meta?.url ? (
                                <VoicePlayer
                                  url={withFileToken(String(message.meta.url))}
                                  duration={Number(message.meta?.duration || 0)}
                                />
                              ) : (
                                <span className="voice-duration">{Math.round(Number(message.meta?.duration || 0))}″</span>
                              )}
                            </div>
                          ) : message.type === 'video' ? (
                            <ChatVideoAttachment
                              src={withFileToken(String(message.meta?.url || ''))}
                              name={String(message.meta?.name || '视频')}
                            />
                          ) : message.type === 'card' ? (
                            <div>
                              <strong>{message.meta?.title}</strong>
                              <p className="muted" style={{ fontSize: 10 }}>{message.meta?.desc}</p>
                            </div>
                          ) : (
                            <MessageText text={textOf(message)} />
                          )}
                        </div>
                      </div>
                    </motion.div>
                  )}
                </div>
              );
            })}
            {typingVisible ? (
              <div className="typing-line">
                <i />
                <i />
                <i />
                {typing?.name || '对方'}正在输入
              </div>
            ) : null}
            <div ref={bottomRef} />
          </div>

          <div className="composer">
            <AnimatePresence>
              {emojiOpen ? (
                <motion.div
                  className="emoji-pop"
                  initial={{ opacity: 0, y: 6 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: 4 }}
                >
                  {EMOJIS.map((emoji) => (
                    <button key={emoji} onClick={() => setDraft((prev) => prev + emoji)}>
                      {emoji}
                    </button>
                  ))}
                </motion.div>
              ) : null}
            </AnimatePresence>

            {mentionOpen ? (
              <div className="mention-pop">
                <div className="mention-pop-head">
                  <AtSign size={11} />
                  <span>提醒成员</span>
                  <span className="mono">{mentionList.length}</span>
                </div>
                {mentionList.length === 0 ? (
                  <div className="mention-empty">没有匹配的成员</div>
                ) : (
                  mentionList.map((item, index) => (
                    <button
                      key={item.key}
                      type="button"
                      className={`mention-item${index === mentionIndex ? ' active' : ''}`}
                      onMouseEnter={() => setMentionIndex(index)}
                      onClick={() => chooseMention(item)}
                    >
                      {item.all ? (
                        <span className="mention-all"><Users size={15} /></span>
                      ) : (
                        <Avatar name={item.label} id={item.user?.id} size={24} />
                      )}
                      <span className="mention-copy">
                        <strong>{item.label}</strong>
                        <span>{item.sub}</span>
                      </span>
                    </button>
                  ))
                )}
              </div>
            ) : null}

            {replyTo ? (
              <div className="reply-quote" style={{ marginBottom: 8, display: 'flex', justifyContent: 'space-between' }}>
                <span className="nowrap">回复 {displayName(userOf(replyTo.senderId)?.name || '成员')}：{textOf(replyTo).slice(0, 60)}</span>
                <button className="icon-btn" style={{ width: 20, height: 20 }} onClick={() => setReplyTo(null)}>
                  <X size={12} />
                </button>
              </div>
            ) : null}

            <div className="composer-tools">
              {active.type === 'group' ? (
                <IconBtn label="提醒成员" active={mentionOpen} onClick={insertMention}>
                  <AtSign size={16} />
                </IconBtn>
              ) : null}
              <IconBtn label="表情" active={emojiOpen} onClick={() => setEmojiOpen((prev) => !prev)}>
                <Smile size={16} />
              </IconBtn>
              <IconBtn label="图片/视频" onClick={() => imageRef.current?.click()}>
                <ImageIcon size={16} />
              </IconBtn>
              <IconBtn label="文件" onClick={() => fileRef.current?.click()}>
                <Paperclip size={16} />
              </IconBtn>
              <IconBtn
                label={recording ? '松开结束并发送' : '按住说话'}
                active={recording}
                className="voice-hold"
                onPointerDown={(event) => {
                  if (event.pointerType === 'mouse' && event.button !== 0) return;
                  event.preventDefault();
                  voiceHoldRef.current = true;
                  if (!recording) startRecording();
                }}
                onPointerUp={() => {
                  if (!voiceHoldRef.current) return;
                  voiceHoldRef.current = false;
                  stopRecording();
                }}
                onPointerLeave={() => {
                  if (!voiceHoldRef.current) return;
                  voiceHoldRef.current = false;
                  stopRecording();
                }}
                onPointerCancel={() => {
                  if (!voiceHoldRef.current) return;
                  voiceHoldRef.current = false;
                  stopRecording();
                }}
                onKeyDown={(event) => {
                  if ((event.key === ' ' || event.key === 'Enter') && !event.repeat) {
                    event.preventDefault();
                    voiceHoldRef.current = true;
                    if (!recording) startRecording();
                  }
                }}
                onKeyUp={(event) => {
                  if ((event.key === ' ' || event.key === 'Enter') && voiceHoldRef.current) {
                    voiceHoldRef.current = false;
                    stopRecording();
                  }
                }}
              >
                <Mic size={16} />
              </IconBtn>
              {recording ? (
                <span className="mono" style={{ fontSize: 9, color: 'var(--danger)' }}>
                  ● REC {recordSeconds}s · 松开发送
                </span>
              ) : null}
              <span className="grow" />
              <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>
                {encryptionEnabled() ? 'E2E / AES-256-GCM' : 'PLAIN'}
              </span>
            </div>

            <div className="composer-box">
              <textarea
                ref={composerRef}
                value={draft}
                onChange={(event) => {
                  const value = event.target.value;
                  setDraft(value);
                  updateMentionState(value, event.target.selectionStart);
                }}
                onClick={(event) => updateMentionState(event.currentTarget.value, event.currentTarget.selectionStart)}
                onKeyDown={(event) => {
                  if (mentionOpen && mentionList.length > 0) {
                    if (event.key === 'ArrowDown') {
                      event.preventDefault();
                      setMentionIndex((prev) => (prev + 1) % mentionList.length);
                      return;
                    }
                    if (event.key === 'ArrowUp') {
                      event.preventDefault();
                      setMentionIndex((prev) => (prev - 1 + mentionList.length) % mentionList.length);
                      return;
                    }
                    if (event.key === 'Enter' || event.key === 'Tab') {
                      event.preventDefault();
                      chooseMention(mentionList[mentionIndex] || mentionList[0]);
                      return;
                    }
                  }
                  if (event.key === 'Escape' && mentionOpen) {
                    event.preventDefault();
                    setMentionOpen(false);
                    return;
                  }
                  if (event.key === 'Enter' && !event.shiftKey) {
                    event.preventDefault();
                    send();
                  }
                }}
                placeholder={active.type === 'direct' ? '输入消息，Enter 发送，Shift+Enter 换行' : '输入消息，@ 可提醒成员，Enter 发送'}
                rows={1}
              />
              <button className="send-btn" onClick={send} disabled={!draft.trim() || sending} aria-label="发送">
                <Send size={15} />
              </button>
            </div>
            <UploadProgressPanel
              className="chat-upload-progress"
              tasks={uploadTasks}
              onRetry={retryChatUpload}
              onCancel={cancelChatUpload}
              onDismiss={dismissUploadTask}
            />
            <div className="composer-hint">
              <span>
                {active.type === 'system'
                  ? '平台内置会话 · 不进入云端'
                  : activeOrganizationGroup
                    ? `${active.allHands ? '全员群' : '部门群'}使用传输加密 · 服务端可审计`
                    : active.type === 'direct'
                      ? directSecure
                        ? '端到端加密 · 服务端仅存密文'
                        : '对方尚未注册加密密钥 · 当前为普通消息'
                      : groupSecure
                        ? '群密钥端到端加密 · 服务端仅存密文'
                        : '群密钥未就绪 · 当前为普通消息'}
              </span>
              <span>{draft.length} / 5000</span>
            </div>

            <input
              ref={imageRef}
              type="file"
              accept="image/*,video/*"
              multiple
              hidden
              onChange={(event) => {
                const files = Array.from(event.target.files || []);
                files.forEach((file) => uploadAndSend(file));
                event.target.value = '';
              }}
            />
            <input
              ref={fileRef}
              type="file"
              hidden
              onChange={(event) => {
                const file = event.target.files?.[0];
                if (file) uploadAndSend(file, 'file');
                event.target.value = '';
              }}
            />
          </div>
        </section>
      ) : (
        <section className="chat-main">
          <Empty title="选择一个会话" desc="从左侧选择会话，或发起新的对话" icon={<FileText size={22} />} />
        </section>
      )}

      <Drawer
        open={infoOpen}
        onClose={() => setInfoOpen(false)}
        title={active?.name || '会话信息'}
        subtitle={active ? `${active.memberCount || 0} 名成员` : ''}
      >
        {active ? (
          <div className="chat-info">
            <div className="info-block">
              <span className="eyebrow">CONVERSATION</span>
              <p>{active.description || '暂无会话描述'}</p>
              {active.announcement ? <p style={{ borderTop: '1px solid var(--line)', paddingTop: 8 }}>{active.announcement}</p> : null}
            </div>
            <div className="info-block">
              <span className="eyebrow">ENCRYPTION</span>
              <p>
                {active.type === 'direct'
                  ? directSecure
                    ? '单聊已启用端到端加密：双方公钥在本机协商会话密钥，服务端只保存密文。'
                    : '对方尚未在当前设备注册加密公钥，消息暂时以普通方式传输。对方登录后自动升级为端到端加密。'
                  : activeOrganizationGroup
                    ? `${active.allHands ? '全员群' : '部门群'}为保证实时性与审计能力，采用传输加密与服务端留存。`
                    : groupSecure
                      ? '群聊已启用群密钥端到端加密：每位成员持有一份加密的群密钥信封。'
                      : '群密钥尚未就绪：需要全部成员登录并注册公钥后，首次发送会自动创建群密钥。'}
              </p>
              {active.type === 'group' && !activeOrganizationGroup ? (
                <p>
                  已注册密钥：
                  {(active.memberIds || []).filter((uid) => data.publicKeys?.[uid]).length} /
                  {(active.memberIds || []).filter((uid) => uid !== 'bot').length} 名成员
                </p>
              ) : null}
            </div>
            <div>
              <div className="between" style={{ marginBottom: 8 }}>
                <span className="eyebrow">MEMBERS / {active.memberCount || 0}</span>
                <span className="mono" style={{ fontSize: 8, color: 'var(--faint)' }}>
                  {filteredMembers.length} 显示
                </span>
              </div>
              {activeOrganizationGroup ? (
                <p className="mono" style={{ fontSize: 8, color: 'var(--faint)', marginBottom: 8, lineHeight: 1.6 }}>
                  {active.allHands ? '全员群' : '部门群'}成员由组织架构自动同步，不支持手动增删或退出。
                </p>
              ) : null}
              <div className="conv-search" style={{ marginBottom: 6 }}>
                <Search size={12} />
                <input
                  value={infoMemberQuery}
                  onChange={(event) => setInfoMemberQuery(event.target.value)}
                  placeholder="搜索群成员"
                />
              </div>
              <div className="member-list-scroll">
                {filteredMembers.length === 0 ? (
                  <p className="muted" style={{ fontSize: 10, padding: '10px 2px' }}>没有匹配的成员</p>
                ) : (
                  filteredMembers.map((user) => (
                    <div key={user.id} className="member-row">
                      <button
                        type="button"
                        className="avatar-link"
                        aria-label={`查看${user.name}主页`}
                        onClick={() => openProfile(user.id)}
                      >
                        <Avatar name={user.name} id={user.id} size={30} online={user.online} />
                      </button>
                      <div className="grow">
                        <strong>{displayName(user.name)}</strong>
                        <span>{user.title}</span>
                      </div>
                      {user.id === active.ownerId ? <Tag tone="acid">群主</Tag> : null}
                    </div>
                  ))
                )}
              </div>
              {active.type === 'group' && canManageActiveGroup ? (
                <Btn
                  size="sm"
                  icon={<Plus size={12} />}
                  onClick={() => {
                    setAddCandidates([]);
                    setAddMemberQuery('');
                    setAddMemberOpen(true);
                  }}
                >
                  添加成员
                </Btn>
              ) : null}
            </div>
          </div>
        ) : null}
      </Drawer>

      <Modal
        open={leaveOpen}
        onClose={() => setLeaveOpen(false)}
        title="退出会话"
        subtitle={active ? `确认退出「${displayName(active.name)}」？` : ''}
        width={440}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setLeaveOpen(false)}>取消</Btn>
            <Btn variant="danger" onClick={leaveConversation}>确认退出</Btn>
          </>
        }
      >
        <p style={{ fontSize: 12, lineHeight: 1.8 }}>
          {active?.type === 'direct'
            ? '退出后该单聊会从你的会话列表隐藏，对方仍可发起新会话。'
            : '退出后你将不再接收该群消息；群文件与历史记录不会删除。'}
        </p>
      </Modal>

      <Modal
        open={addMemberOpen}
        onClose={() => setAddMemberOpen(false)}
        title="添加群成员"
        subtitle={active ? `加入「${displayName(active.name)}」` : ''}
        width={520}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setAddMemberOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={addMembers} disabled={addCandidates.length === 0}>添加 {addCandidates.length} 人</Btn>
          </>
        }
      >
        <div className="conv-search" style={{ marginBottom: 10 }}>
          <Search size={13} />
          <input
            value={addMemberQuery}
            onChange={(event) => setAddMemberQuery(event.target.value)}
            placeholder="搜索姓名或职位"
          />
        </div>
        <div style={{ maxHeight: 380, overflow: 'auto', border: '1px solid var(--line)' }}>
          {users.filter(
            (user) =>
              user.role !== 'bot' &&
              !(active?.memberIds || []).includes(user.id) &&
              (!addMemberQuery.trim() || user.name.includes(addMemberQuery.trim()) || user.title.includes(addMemberQuery.trim()))
          ).length === 0 ? (
            <p className="muted" style={{ fontSize: 10.5, padding: 12 }}>没有可添加的成员</p>
          ) : null}
          {users
            .filter(
              (user) =>
                user.role !== 'bot' &&
                !(active?.memberIds || []).includes(user.id) &&
                (!addMemberQuery.trim() || user.name.includes(addMemberQuery.trim()) || user.title.includes(addMemberQuery.trim()))
            )
            .map((user) => {
              const checked = addCandidates.includes(user.id);
              return (
                <button
                  key={user.id}
                  className="member-row"
                  style={{ width: '100%', border: 0, background: checked ? 'var(--paper-2)' : 'transparent', padding: '9px 12px', textAlign: 'left' }}
                  onClick={() =>
                    setAddCandidates((prev) => (prev.includes(user.id) ? prev.filter((uid) => uid !== user.id) : [...prev, user.id]))
                  }
                >
                  <Avatar name={user.name} id={user.id} size={30} online={user.online} />
                  <div className="grow">
                    <strong>{displayName(user.name)}</strong>
                    <span>{user.title}</span>
                  </div>
                  <span className={`todo-check${checked ? ' done' : ''}`} style={{ display: 'grid' }}>
                    {checked ? <CheckCheck size={11} /> : null}
                  </span>
                </button>
              );
            })}
        </div>
      </Modal>

      <Modal
        open={dingOpen}
        onClose={() => setDingOpen(false)}
        title="发送 DING"
        subtitle="通过应用内高优先级通知提醒会话成员"
        width={460}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setDingOpen(false)}>取消</Btn>
            <Btn variant="primary" icon={<BellRing size={13} />} onClick={sendDing}>发送 DING</Btn>
          </>
        }
      >
        <Field label="DING 内容" hint="最多 200 字">
          <Input
            autoFocus
            value={dingText}
            maxLength={200}
            onChange={(event) => setDingText(event.target.value)}
            onKeyDown={(event) => event.key === 'Enter' && sendDing()}
            placeholder="例如：请在 18:00 前确认审批材料"
          />
        </Field>
        <p className="muted" style={{ fontSize: 11, lineHeight: 1.7 }}>
          DING 会以高优先级推送，并在通知中心置顶显示。全员群 DING 仅管理员可用。
        </p>
      </Modal>

      <Modal
        open={newChatOpen}
        onClose={() => setNewChatOpen(false)}
        title="发起会话"
        subtitle="选择一位成员创建单聊，或选择多位成员创建群聊"
        width={560}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setNewChatOpen(false)}>取消</Btn>
            <Btn variant="primary" onClick={createConversation}>创建会话</Btn>
          </>
        }
      >
        <div className="conv-search">
          <Search size={13} />
          <input
            value={memberQuery}
            onChange={(event) => setMemberQuery(event.target.value)}
            placeholder="搜索成员"
          />
        </div>
        {members.length > 1 ? (
          <Field label="群聊名称">
            <Input value={groupName} onChange={(event) => setGroupName(event.target.value)} placeholder="例如：Q4 项目协作组" />
          </Field>
        ) : null}
        <div style={{ maxHeight: 340, overflow: 'auto', border: '1px solid var(--line)' }}>
          {users
            .filter((user) => user.role !== 'bot' && (!memberQuery || user.name.includes(memberQuery) || user.title.includes(memberQuery)))
            .map((user) => {
              const checked = members.includes(user.id);
              return (
                <button
                  key={user.id}
                  className={`member-row`}
                  style={{ width: '100%', border: 0, background: checked ? 'var(--paper-2)' : 'transparent', padding: '9px 12px', textAlign: 'left' }}
                  onClick={() =>
                    setMembers((prev) => (prev.includes(user.id) ? prev.filter((uid) => uid !== user.id) : [...prev, user.id]))
                  }
                >
                  <Avatar name={user.name} id={user.id} size={30} online={user.online} />
                  <div className="grow">
                    <strong>{displayName(user.name)}</strong>
                    <span>{user.title}</span>
                  </div>
                  <span className={`todo-check${checked ? ' done' : ''}`} style={{ display: 'grid' }}>
                    {checked ? <CheckCheck size={11} /> : null}
                  </span>
                </button>
              );
            })}
        </div>
        <p className="muted" style={{ fontSize: 10 }}>
          已选择 {members.length} 人。单聊默认启用端到端加密，群聊使用群密钥。
        </p>
      </Modal>

      <Modal
        open={Boolean(forwardMsg)}
        onClose={() => setForwardMsg(null)}
        title="转发消息"
        subtitle="选择要发送到的会话"
        width={460}
      >
        <div className="conv-search" style={{ marginBottom: 10 }}>
          <Search size={13} />
          <input
            value={forwardQuery}
            onChange={(event) => setForwardQuery(event.target.value)}
            placeholder="搜索要转发到的会话"
          />
        </div>
        <div style={{ maxHeight: 380, overflow: 'auto', border: '1px solid var(--line)' }}>
          {conversations.filter(
            (conv) => conv.id !== active?.id && (!forwardQuery.trim() || conv.name.includes(forwardQuery.trim()))
          ).length === 0 ? (
            <p className="muted" style={{ fontSize: 10.5, padding: 12 }}>没有匹配的会话</p>
          ) : null}
          {conversations
            .filter((conv) => conv.id !== active?.id && (!forwardQuery.trim() || conv.name.includes(forwardQuery.trim())))
            .map((conv) => (
              <button key={conv.id} className="member-row" style={{ width: '100%', border: 0, background: 'transparent', padding: '10px 12px', textAlign: 'left' }} onClick={() => forwardTo(conv)}>
                <Avatar name={groupLabel(conv.name, conv.type)} id={conv.id} size={30} square={conv.type !== 'direct'} />
                <div className="grow">
                  <strong>{displayName(conv.name)}</strong>
                  <span>{conv.type === 'direct' ? '单聊' : `${conv.memberCount} 人`}</span>
                </div>
                <Forward size={13} color="var(--faint)" />
              </button>
            ))}
        </div>
      </Modal>

      {viewer ? (
        <ImageViewer images={viewer.images} index={viewer.index} onClose={() => setViewer(null)} />
      ) : null}
    </div>
  );
}

function MessageText({ text }: { text: string }) {
  const parts = text.split(/(@[^\s@，。！？、]+)/g);
  return (
    <>
      {parts.map((part, index) =>
        part.startsWith('@') ? (
          <span key={index} className="mention">{part}</span>
        ) : (
          <span key={index}>{part}</span>
        )
      )}
    </>
  );
}
