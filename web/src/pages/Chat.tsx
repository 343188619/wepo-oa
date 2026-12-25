import { useEffect, useMemo, useRef, useState } from 'react';
import type { PointerEvent as ReactPointerEvent, ReactNode } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import {
  ArrowLeft,
  AtSign,
  BadgeCheck,
  BellOff,
  BellRing,
  Check,
  CheckCheck,
  Copy,
  Crown,
  Download,
  FileText,
  FolderPlus,
  Forward,
  Image as ImageIcon,
  Info,
  Keyboard,
  Languages,
  ListChecks,
  Lock,
  LogOut,
  Maximize2,
  Mic,
  MoreHorizontal,
  Paperclip,
  Pencil,
  Phone,
  Pin,
  Plus,
  Reply,
  Search,
  Send,
  ShieldCheck,
  Smile,
  Sparkles,
  Star,
  Trash2,
  UserMinus,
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
  buildMissingDirectEnvelopes,
  buildMissingGroupEnvelopes,
  cacheGroupKey,
  createGroupKey,
  decryptDirect,
  decryptGroup,
  encryptDirect,
  encryptGroup,
  encryptionEnabled,
  hasUsableKey,
  loadGroupKey
} from '../crypto';
import type { ConversationE2E, KeyDirectory } from '../crypto';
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
  isCouncilVerified,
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

/**
 * 网页端录音（WebM/Opus）在部分浏览器与 iOS/微信内置浏览器中无法播放：
 * 统一转为 16-bit PCM WAV（24kHz 单声道），全平台浏览器与 App 均可直接播放。
 */
async function convertVoiceBlobToWav(blob: Blob, stamp: number): Promise<File | null> {
  try {
    const AudioCtor = window.AudioContext || (window as any).webkitAudioContext;
    const OfflineCtor = window.OfflineAudioContext || (window as any).webkitOfflineAudioContext;
    if (!AudioCtor || !OfflineCtor) return null;
    const decodeCtx = new AudioCtor();
    const arrayBuffer = await blob.arrayBuffer();
    const decoded = await decodeCtx.decodeAudioData(arrayBuffer.slice(0));
    try { await decodeCtx.close(); } catch { /* ignore */ }
    const targetRate = 24000;
    const length = Math.max(1, Math.ceil(decoded.duration * targetRate));
    const offline = new OfflineCtor(1, length, targetRate);
    const source = offline.createBufferSource();
    source.buffer = decoded;
    source.connect(offline.destination);
    source.start(0);
    const rendered = await offline.startRendering();
    const pcm = rendered.getChannelData(0);
    const buffer = new ArrayBuffer(44 + pcm.length * 2);
    const view = new DataView(buffer);
    const writeText = (offset: number, text: string) => {
      for (let i = 0; i < text.length; i += 1) view.setUint8(offset + i, text.charCodeAt(i));
    };
    writeText(0, 'RIFF');
    view.setUint32(4, 36 + pcm.length * 2, true);
    writeText(8, 'WAVE');
    writeText(12, 'fmt ');
    view.setUint32(16, 16, true);
    view.setUint16(20, 1, true);
    view.setUint16(22, 1, true);
    view.setUint32(24, targetRate, true);
    view.setUint32(28, targetRate * 2, true);
    view.setUint16(32, 2, true);
    view.setUint16(34, 16, true);
    writeText(36, 'data');
    view.setUint32(40, pcm.length * 2, true);
    let offset = 44;
    for (let i = 0; i < pcm.length; i += 1) {
      const sample = Math.max(-1, Math.min(1, pcm[i]));
      view.setInt16(offset, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true);
      offset += 2;
    }
    return new File([buffer], `语音-${stamp}.wav`, { type: 'audio/wav' });
  } catch {
    return null;
  }
}

/** 会话列表预览等纯文本场景：去掉 AI Markdown 标记，避免出现 ###、** 等原始符号。 */
function stripMarkdown(source: string) {
  return String(source || '')
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/`([^`\n]+)`/g, '$1')
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/^\s{0,3}#{1,6}\s*/gm, '')
    .replace(/^\s*>\s?/gm, '')
    .replace(/^\s*[-*+•]\s+/gm, '')
    .replace(/^\s*\d+[.)]\s+/gm, '')
    .replace(/~~([^~\n]+)~~/g, '$1')
    .replace(/\*\*([^*\n]+)\*\*/g, '$1')
    .replace(/__([^_\n]+)__/g, '$1')
    .replace(/\*([^*\n]+)\*/g, '$1')
    .replace(/\s*\|\s*/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

const FALLBACK_AI_TERMS = [
  '欢迎使用「维科 AI」智能助手。首次使用前，请仔细阅读并同意以下服务条款与数据授权：',
  '一、服务内容：维科 AI 可依据你的指令提供信息查询、消息总结、提醒、起草与代办服务。',
  '二、数据授权：你同意并授权维科 AI 访问、读取、分析你在「维科办公」中的个人数据及相关办公数据（维科生态协会官网：wepo2021.org），用于为你提供个性化回答、快捷指令与主动关心服务。',
  '三、权限范围：AI 助手仅在你本人的账号权限范围内操作，涉及发送消息、审批、加好友等操作以你的明确指令为准。',
  '四、数据安全：你的数据仅用于向你提供 AI 助手服务，端到端加密会话仍保持加密保护；本机明文上下文仅在发送消息时用于推理。',
  '五、如不同意本条款或不同意授权个人数据，将无法继续使用 AI 助手功能。'
];

export default function ChatPage() {
  const { data, me, toast, refresh, typing, aiStreams, wsState, clearUnread, confirm, onWsEvent, appConfig } = useApp();
  const { startCall: startDirectCall } = useCall();
  const { id } = useParams();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const listMode = searchParams.get('list') === '1';

  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'unread' | 'group'>('all');
  const [chatSearch, setChatSearch] = useState('');
  /** 阅后即焚发送开关（仅单聊文本可用）与一次性查看弹层。 */
  const [burnMode, setBurnMode] = useState(false);
  const [burnView, setBurnView] = useState<{ id: string; content: string } | null>(null);
  const [burnConsumed, setBurnConsumed] = useState<Record<string, true>>({});
  const [searchOpen, setSearchOpen] = useState(false);
  const [draft, setDraft] = useState('');
  const [replyTo, setReplyTo] = useState<Message | null>(null);
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [sending, setSending] = useState(false);
  const [decrypted, setDecrypted] = useState<Record<string, string>>({});
  const [decryptFailed, setDecryptFailed] = useState<Record<string, true>>({});
  const [infoOpen, setInfoOpen] = useState(false);
  const [newChatOpen, setNewChatOpen] = useState(false);
  const [forwardMsg, setForwardMsg] = useState<Message | null>(null);
  const [recording, setRecording] = useState(false);
  const [recordSeconds, setRecordSeconds] = useState(0);
  /** 语音模式：与安卓端一致，输入框切换为「按住 说话」，松手发送、上滑取消 */
  const [voiceMode, setVoiceMode] = useState(false);
  const [recordCancel, setRecordCancel] = useState(false);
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
  const [translations, setTranslations] = useState<Record<string, { text: string; target: 'zh' | 'en' }>>({});
  const [translatingId, setTranslatingId] = useState('');
  const [transcribingId, setTranscribingId] = useState('');
  const [transcriptOverride, setTranscriptOverride] = useState<Record<string, string>>({});
  const [highlightId, setHighlightId] = useState('');
  const [selectMode, setSelectMode] = useState(false);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [forwardMode, setForwardMode] = useState<'single' | 'merged'>('single');
  const [contextMenu, setContextMenu] = useState<{ x: number; y: number; message: Message } | null>(null);
  const [convMenu, setConvMenu] = useState<{ x: number; y: number; conv: Conversation } | null>(null);
  const [chatRecord, setChatRecord] = useState<{ title: string; desc?: string; records: any[] } | null>(null);
  const [fullInputOpen, setFullInputOpen] = useState(false);
  const [groupManageOpen, setGroupManageOpen] = useState(false);
  const [manageName, setManageName] = useState('');
  const [manageAnnouncement, setManageAnnouncement] = useState('');
  const [manageBusy, setManageBusy] = useState(false);
  /** AI 助手会话：服务条款同意状态、条款全文、快捷指令（与安卓端一致） */
  const [aiConsent, setAiConsent] = useState<boolean | null>(null);
  const [aiTerms, setAiTerms] = useState<string[]>([]);
  const [aiConsentBusy, setAiConsentBusy] = useState(false);
  const [aiConsentDismissed, setAiConsentDismissed] = useState(false);
  const [quickPrompts, setQuickPrompts] = useState<string[]>([]);
  const [quickPromptsLoading, setQuickPromptsLoading] = useState(false);
  const quickPromptsConvRef = useRef('');
  const [searchCursor, setSearchCursor] = useState(0);
  const [pendingMessages, setPendingMessages] = useState<Array<{
    id: string;
    conversationId: string;
    display: string;
    payload: Record<string, unknown>;
    createdAt: string;
    failed?: boolean;
  }>>([]);
  const groupAvatarRef = useRef<HTMLInputElement>(null);
  const convPressTimer = useRef<number | undefined>(undefined);
  const msgPressTimer = useRef<number | undefined>(undefined);
  const menuGuardRef = useRef(0);
  const skipDraftSaveRef = useRef(false);
  const pendingRef = useRef<typeof pendingMessages>([]);
  pendingRef.current = pendingMessages;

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
  const voiceCancelRef = useRef(false);
  const voiceStartYRef = useRef(0);
  const voicePointerIdRef = useRef<number | null>(null);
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
    const list = [...conversations].sort((a, b) => {
      const pinDiff = pinned(b) - pinned(a);
      if (pinDiff !== 0) return pinDiff;
      const at = lastMessageOf(a.id)?.createdAt || a.createdAt;
      const bt = lastMessageOf(b.id)?.createdAt || b.createdAt;
      return new Date(bt).getTime() - new Date(at).getTime();
    });
    // 与安卓端一致：AI 助手会话固定在会话列表第 4 位，便于随时进入
    const aiIdx = list.findIndex((conv) => conv.ai === true || (conv.memberIds || []).includes('bot'));
    if (aiIdx >= 0) {
      const [aiConv] = list.splice(aiIdx, 1);
      list.splice(Math.min(3, list.length), 0, aiConv);
    }
    return list;
  }, [conversations, data?.messages, me?.id]);

  const active = conversations.find((conv) => conv.id === id);
  const isAiConv = Boolean(active && (active.ai === true || (active.memberIds || []).includes('bot')));
  const aiStream = active && isAiConv ? aiStreams[active.id] : undefined;
  const botThinking = Boolean(
    active && isAiConv && typing && typing.conversationId === active.id &&
    (typing.userId === 'bot' || String(typing.name || '').includes('AI'))
  );
  const peerId = active?.type === 'direct' ? active.memberIds.find((uid) => uid !== me?.id) || null : null;
  // 对方开启“不允许截屏”后：网页版无法提供防截屏能力，该会话在网页端直接不允许查看（需在 App 中打开）
  const noScreenshotBlocked = Boolean(
    active && Array.isArray(active.watermarkBy) && active.watermarkBy.some((uid) => uid && uid !== me?.id)
  );
  const burnAvailable = Boolean(active && active.type === 'direct' && !active.ai && !noScreenshotBlocked);
  const e2eDirectory = useMemo<KeyDirectory>(() => ({
    publicKeys: data?.publicKeys,
    deviceKeys: data?.deviceKeys,
    keyHistory: data?.keyHistory
  }), [data?.publicKeys, data?.deviceKeys, data?.keyHistory]);
  const directSecure = Boolean(peerId && hasUsableKey(e2eDirectory, peerId));
  const groupSecure = Boolean(e2eState);
  const isOrganizationGroup = (conv?: Conversation | null) =>
    conv?.type === 'group' && Boolean(conv.allHands || conv.departmentId);
  const activeOrganizationGroup = isOrganizationGroup(active);
  // 端到端加密默认关闭，仅按会话手动开启：单聊需双方都开启；群聊由群主/管理员开启
  const isConversationE2eActive = (conv: Conversation | null | undefined, meId: string | undefined) => {
    if (!conv || !meId || conv.ai || conv.type === 'system') return false;
    if (conv.type === 'group' && (conv.allHands || conv.departmentId)) return false;
    const optIn = Array.isArray(conv.e2eEnabledBy) ? conv.e2eEnabledBy : [];
    if (conv.type === 'group') return optIn.length > 0;
    if (conv.type === 'direct') {
      const members = (conv.memberIds || []).filter((uid) => uid && uid !== 'bot');
      return members.length >= 2 && members.every((uid) => optIn.includes(uid));
    }
    return false;
  };
  const activeE2e = isConversationE2eActive(active, me?.id);
  const activeE2eOptIn = Boolean(me && active?.e2eEnabledBy?.includes(me.id));
  const canToggleE2e = Boolean(
    active && me && !active.ai && active.type !== 'system' && !activeOrganizationGroup &&
    (active.type === 'direct' || active.ownerId === me.id || ['admin', 'exec'].includes(me.role) ||
      (active.adminIds || []).includes(me.id))
  );
  const toggleE2e = async () => {
    if (!active || !me || !canToggleE2e) return;
    const enabled = active.type === 'group'
      ? !(active.e2eEnabledBy || []).length
      : !(active.e2eEnabledBy || []).includes(me.id);
    try {
      await api.post(`/api/conversations/${active.id}/e2e-pref`, { enabled });
      await refresh();
      if (active.type === 'group') {
        toast(enabled ? '已开启群端到端加密' : '已关闭端到端加密', enabled ? '群消息将端到端加密传输' : '群消息将以明文传输', 'success');
      } else {
        toast(enabled ? '已开启端到端加密' : '已关闭端到端加密', enabled ? '需对方也开启后才会加密发送' : '消息将以明文传输', 'success');
      }
    } catch (error: any) {
      toast('操作失败', error?.message || '请稍后重试', 'danger');
    }
  };

  useEffect(() => {
    if (!id && !listMode && sorted.length > 0 && window.matchMedia('(min-width: 761px)').matches) {
      navigate(`/chat/${sorted[0].id}`, { replace: true });
    }
  }, [id, sorted, navigate, listMode]);

  // AI 助手会话：加载服务条款同意状态；已同意则拉取个性化快捷指令（与安卓端逻辑一致）
  const loadQuickPrompts = async (convId: string) => {
    if (!convId || quickPromptsConvRef.current === convId) return;
    quickPromptsConvRef.current = convId;
    setQuickPromptsLoading(true);
    try {
      const result = await api.get<{ prompts?: string[] }>('/api/assistant/quick-prompts');
      const list = Array.isArray(result?.prompts) ? result.prompts.filter((item) => typeof item === 'string' && item.trim()) : [];
      setQuickPrompts(list.slice(0, 8));
    } catch {
      quickPromptsConvRef.current = '';
    } finally {
      setQuickPromptsLoading(false);
    }
  };

  useEffect(() => {
    if (!active || !isAiConv) {
      setAiConsent(null);
      setAiTerms([]);
      setAiConsentDismissed(false);
      setQuickPrompts([]);
      quickPromptsConvRef.current = '';
      return;
    }
    let cancelled = false;
    setAiConsent(null);
    setAiConsentDismissed(false);
    api
      .get<{ agreed: boolean; terms?: string[] }>('/api/assistant/consent')
      .then((result) => {
        if (cancelled) return;
        const agreed = Boolean(result?.agreed);
        setAiConsent(agreed);
        setAiTerms(Array.isArray(result?.terms) ? result.terms : []);
        if (agreed) void loadQuickPrompts(active.id);
      })
      .catch(() => {
        if (!cancelled) setAiConsent(false);
      });
    return () => {
      cancelled = true;
    };
  }, [active?.id, isAiConv]);

  const agreeAiConsent = async () => {
    if (aiConsentBusy) return;
    setAiConsentBusy(true);
    try {
      const result = await api.post<{ agreed: boolean; terms?: string[] }>('/api/assistant/consent', { agreed: true });
      setAiConsent(Boolean(result?.agreed));
      if (Array.isArray(result?.terms) && result.terms.length > 0) setAiTerms(result.terms);
      setAiConsentDismissed(false);
      toast('已同意 AI 助手条款并完成数据授权', undefined, 'success');
      if (active) void loadQuickPrompts(active.id);
    } catch (error: any) {
      toast('授权失败', error?.message || '请稍后重试', 'danger');
    } finally {
      setAiConsentBusy(false);
    }
  };

  /** 构造本地明文上下文（含端到端解密后的聊天记录）随消息发给 AI，与安卓端一致，限制总量避免拖慢回复。 */
  const buildAssistantLocalContext = () => {
    if (!data || !me) return '';
    const budget = 7500;
    const blocks: string[] = [];
    let used = 0;
    const plainOf = (m: Message) => {
      if (m.recalled || m.burnAfterRead || m.burned) return '';
      if (m.encrypted) return decrypted[m.id] || '';
      return m.content || '';
    };
    const convList = [...data.conversations]
      .filter((conv) => !(conv.ai === true || (conv.memberIds || []).includes('bot')))
      .map((conv) => {
        const list = (data.messages || []).filter((m) => m.conversationId === conv.id);
        return { conv, list, lastAt: list.length ? new Date(list[list.length - 1].createdAt).getTime() : new Date(conv.createdAt).getTime() || 0 };
      })
      .filter((item) => item.list.length > 0)
      .sort((a, b) => b.lastAt - a.lastAt)
      .slice(0, 8);
    for (const item of convList) {
      if (used >= budget) break;
      const conv = item.conv;
      const name = conv.type === 'group'
        ? conv.name
        : (data.users.find((u) => u.id === conv.memberIds.find((uid) => uid !== me.id))?.name || conv.name);
      const header = `\n[会话] ${name} (id=${conv.id})`;
      if (used + header.length > budget) break;
      let block = header;
      for (const m of item.list.slice(-28)) {
        const text = plainOf(m).trim();
        if (!text) continue;
        const sender = m.senderId === me.id
          ? '我'
          : (data.users.find((u) => u.id === m.senderId)?.name || '成员');
        const body = m.type === 'voice' && m.transcript ? `[语音] ${m.transcript}` : text;
        const line = `\n- ${sender}: ${body.replace(/\s+/g, ' ').slice(0, 200)}`;
        if (used + block.length + line.length > budget) break;
        block += line;
      }
      blocks.push(block);
      used += block.length;
    }
    return blocks.join('').trim();
  };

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
    pendingMessages
      .filter((item) => item.conversationId === active?.id)
      .forEach((item) => {
        merged.set(item.id, {
          id: item.id,
          conversationId: item.conversationId,
          senderId: me?.id || '',
          type: 'text',
          content: item.display,
          meta: item.failed ? { sendFailed: true } : { pending: true },
          createdAt: item.createdAt,
          readBy: me?.id ? [me.id] : [],
          recalled: false
        });
      });
    return [...merged.values()].sort(
      (a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()
    );
  }, [data?.messages, active?.id, olderMessages, pendingMessages, me?.id]);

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

  // 会话草稿：切换会话自动保存/恢复
  useEffect(() => {
    if (!me || !active) return;
    skipDraftSaveRef.current = true;
    let stored = '';
    try {
      stored = localStorage.getItem(`wepo.draft.${me.id}.${active.id}`) || '';
    } catch {
      stored = '';
    }
    setDraft(stored);
    setReplyTo(null);
  }, [active?.id, me?.id]);

  useEffect(() => {
    if (!me || !active) return;
    if (skipDraftSaveRef.current) {
      skipDraftSaveRef.current = false;
      return;
    }
    try {
      const key = `wepo.draft.${me.id}.${active.id}`;
      if (draft) localStorage.setItem(key, draft);
      else localStorage.removeItem(key);
    } catch {
      /* 忽略存储异常 */
    }
  }, [draft, active?.id, me?.id]);

  // 待发送队列：从本地恢复，并在网络恢复时自动重发
  useEffect(() => {
    if (!me) return;
    try {
      const raw = localStorage.getItem(`wepo.pending.${me.id}`);
      setPendingMessages(raw ? JSON.parse(raw) : []);
    } catch {
      setPendingMessages([]);
    }
  }, [me?.id]);

  const savePending = (list: typeof pendingMessages) => {
    setPendingMessages(list);
    if (!me) return;
    try {
      const key = `wepo.pending.${me.id}`;
      if (list.length) localStorage.setItem(key, JSON.stringify(list));
      else localStorage.removeItem(key);
    } catch {
      /* ignore */
    }
  };

  const flushPending = async () => {
    if (!me) return;
    const list = pendingRef.current;
    if (list.length === 0 || !navigator.onLine) return;
    const remaining: typeof list = [];
    let sent = 0;
    for (const item of list) {
      try {
        await api.post(`/api/conversations/${item.conversationId}/messages`, item.payload);
        sent += 1;
      } catch (error: any) {
        if (error?.status === 400 || error?.status === 403 || error?.status === 404) {
          remaining.push({ ...item, failed: true });
        } else {
          remaining.push(item);
        }
      }
    }
    if (sent > 0) {
      savePending(remaining);
      toast('待发送消息已发出', `已自动重发 ${sent} 条`, 'success');
      if (wsState !== 'online') void refresh().catch(() => undefined);
    } else {
      setPendingMessages(remaining);
    }
  };

  useEffect(() => {
    const onOnline = () => { void flushPending(); };
    window.addEventListener('online', onOnline);
    return () => window.removeEventListener('online', onOnline);
  }, [me?.id, wsState]);

  useEffect(() => {
    if (wsState === 'online') void flushPending();
  }, [wsState, me?.id]);

  useEffect(() => {
    setSearchCursor(0);
  }, [chatSearch]);

  useEffect(() => {
    if (!active || document.hidden || noScreenshotBlocked) return;
    api
      .post(`/api/conversations/${active.id}/read`)
      .then(() => clearUnread(active.id))
      .catch(() => undefined);
  }, [active?.id, noScreenshotBlocked]);

  useEffect(() => {
    const markVisibleRead = () => {
      if (document.hidden || !id || noScreenshotBlocked) return;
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
    setSelectMode(false);
    setSelectedIds([]);
    setContextMenu(null);
    setManageName(active?.name || '');
    setManageAnnouncement(active?.announcement || '');
  }, [active?.id]);

  useEffect(() => {
    const close = () => {
      if (Date.now() - menuGuardRef.current < 450) return;
      setContextMenu(null);
      setConvMenu(null);
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setContextMenu(null);
        setConvMenu(null);
        setFullInputOpen(false);
      }
    };
    document.addEventListener('click', close);
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('click', close);
      document.removeEventListener('keydown', onKey);
      if (convPressTimer.current) window.clearTimeout(convPressTimer.current);
      if (msgPressTimer.current) window.clearTimeout(msgPressTimer.current);
    };
  }, []);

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
    if (!active || !me) return;
    const targets = messages.filter((m) => m.encrypted && m.iv && decrypted[m.id] === undefined);
    if (targets.length === 0) return;
    let cancelled = false;
    (async () => {
      const okMap: Record<string, string> = {};
      const failMap: Record<string, true> = {};
      for (const message of targets) {
        let text: string | null = null;
        try {
          if (message.e2e === 'direct') {
            text = await decryptDirect(me.id, message, peerId, e2eDirectory);
          } else if (message.e2e === 'group' && e2eState) {
            text = await decryptGroup(me.id, active.id, e2eState, e2eDirectory, message.content, message.iv!);
          }
        } catch {
          text = null;
        }
        if (text !== null) okMap[message.id] = text;
        else failMap[message.id] = true;
      }
      if (cancelled) return;
      if (Object.keys(okMap).length > 0) setDecrypted((prev) => ({ ...prev, ...okMap }));
      setDecryptFailed((prev) => {
        const next = { ...prev };
        for (const id of Object.keys(okMap)) delete next[id];
        for (const id of Object.keys(failMap)) next[id] = true;
        return next;
      });
    })();
    return () => {
      cancelled = true;
    };
  }, [active?.id, messages, peerId, e2eState, e2eDirectory, me?.id]);

  // 群密钥自动补齐：为新设备 / 新成员补齐缺失的设备信封；本设备尚未拿到信封时轮询等待。
  useEffect(() => {
    if (!me || !active || active.type !== 'group' || isOrganizationGroup(active)) return;
    if (!e2eState) return;
    let stopped = false;
    const convId = active.id;
    const members = (active.memberIds || []).filter((uid) => uid !== 'bot');
    const run = async () => {
      if (stopped) return;
      try {
        const current = e2eState;
        const raw = await loadGroupKey(me.id, convId, current, e2eDirectory);
        if (!raw) {
          const fresh = await api.get<{ e2e: ConversationE2E | null }>(`/api/conversations/${convId}/e2e`);
          if (!stopped && fresh.e2e && JSON.stringify(fresh.e2e) !== JSON.stringify(current)) setE2eState(fresh.e2e);
          return;
        }
        const patch = await buildMissingGroupEnvelopes(me.id, convId, current, members, e2eDirectory);
        if (stopped || !patch || Object.keys(patch).length === 0) return;
        const merged = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${convId}/e2e/envelopes`, { envelopes: patch });
        if (!stopped && merged.e2e) setE2eState(merged.e2e);
      } catch {
        /* 下一轮重试 */
      }
    };
    void run();
    const timer = window.setInterval(run, 12000);
    return () => {
      stopped = true;
      window.clearInterval(timer);
    };
  }, [me?.id, active?.id, active?.memberIds, active?.type, active?.allHands, active?.departmentId, e2eState, e2eDirectory]);

  // 单聊密钥信封自动补齐：任一持有 CEK 的设备（发送方或同账号旧设备）为缺失的新设备补发信封。
  useEffect(() => {
    if (!me || !active || active.type !== 'direct' || !peerId) return;
    let stopped = false;
    const run = async () => {
      if (stopped) return;
      try {
        const targets = messages.filter((m) => m.encrypted && m.e2e === 'direct' && m.keyEnvelopes);
        for (const message of targets) {
          if (stopped) return;
          const patch = await buildMissingDirectEnvelopes(me.id, message, peerId, e2eDirectory);
          if (!patch || Object.keys(patch).length === 0) continue;
          const merged = await api.post<{ keyEnvelopes: Record<string, Record<string, { iv: string; data: string }>> }>(
            `/api/messages/${message.id}/e2e/envelopes`,
            { envelopes: patch }
          );
          if (merged?.keyEnvelopes) {
            // 服务端会广播 message:envelopes 更新本地消息信封；这里再主动触发一次刷新兜底。
            void refresh().catch(() => undefined);
          }
        }
      } catch {
        /* 下一轮重试 */
      }
    };
    void run();
    const timer = window.setInterval(run, 12000);
    return () => {
      stopped = true;
      window.clearInterval(timer);
    };
  }, [me?.id, active?.id, active?.type, peerId, messages, e2eDirectory, refresh]);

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
    if (message.burnAfterRead) return message.burned ? '阅后即焚消息已销毁' : '';
    if (message.encrypted) {
      return decrypted[message.id] ?? (decryptFailed[message.id] ? '［无法解密：密钥不匹配］' : '正在解密…');
    }
    return message.content;
  };

  const previewOf = (message?: Message) => {
    if (!message) return '暂无消息';
    if (message.recalled) return '消息已撤回';
    if (message.burnAfterRead) return message.burned ? '[阅后即焚消息已销毁]' : '[阅后即焚消息]';
    if (message.type === 'image') return '[图片]';
    if (message.type === 'video') return '[视频]';
    if (message.type === 'file') return `[文件] ${message.meta?.name || ''}`;
    if (message.type === 'voice') return `[语音] ${message.meta?.duration || 0}s`;
    if (message.encrypted) return '加密消息';
    if (message.senderId === 'bot' || message.meta?.ai === true) return stripMarkdown(message.content);
    return message.content;
  };

  const openBurnMessage = async (message: Message) => {
    if (!me || message.senderId === me.id || message.burned || burnConsumed[message.id]) return;
    try {
      const result = await api.post<{ content: string }>(`/api/messages/${message.id}/view-burn`);
      setBurnConsumed((prev) => ({ ...prev, [message.id]: true }));
      setBurnView({ id: message.id, content: result.content || '' });
    } catch (error: any) {
      toast('无法查看阅后即焚消息', error?.message || '消息可能已销毁', 'danger');
      void refresh().catch(() => undefined);
    }
  };

  const send = async (overrideText?: string) => {
    const rawText = (typeof overrideText === 'string' ? overrideText : draft).trim();
    if (!active || !rawText || sending || !me || !data || noScreenshotBlocked) return;
    if (isAiConv && aiConsent !== true) {
      setAiConsentDismissed(false);
      toast('请先同意 AI 助手条款', '同意服务条款并授权个人数据后才能使用 AI 助手', 'default');
      return;
    }
    const text = rawText;
    const burn = burnMode && burnAvailable;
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
        mentions: mentionTargets,
        ...(burn ? { burnAfterRead: true } : {}),
        // AI 助手会话：附带本机明文上下文（含已解密的聊天记录），让 AI 能总结加密会话内容
        ...(isAiConv ? { assistantContext: buildAssistantLocalContext() } : {})
      };
      if (activeE2e && !burn) {
        try {
          if (active.type === 'direct' && peerId) {
            if (!hasUsableKey(e2eDirectory, peerId)) {
              toast('无法发送加密消息', '对方尚未注册加密密钥，请对方登录后再试', 'danger');
              return;
            }
            const encrypted = await encryptDirect(me.id, peerId, e2eDirectory, text);
            payload = { ...payload, ...encrypted, encrypted: true, e2e: 'direct' };
          } else if (active.type === 'group' && !activeOrganizationGroup) {
            const members = (active.memberIds || []).filter((uid) => uid !== 'bot');
            const missing = members.filter((uid) => !hasUsableKey(e2eDirectory, uid));
            if (missing.length > 0) {
              toast('无法发送加密消息', '群内有成员尚未注册加密密钥，请全员登录后再试', 'danger');
              return;
            } else {
              let e2e = e2eState || active.e2e || null;
              if (!e2e) {
                const created = await createGroupKey(me.id, active.id, members, e2eDirectory);
                try {
                  const stored = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${active.id}/e2e`, {
                    envelopes: created.envelopes,
                    deviceEnvelopes: created.deviceEnvelopes,
                    createdBy: me.id,
                    v: 2
                  });
                  e2e = stored.e2e;
                  cacheGroupKey(me.id, active.id, created.raw);
                } catch {
                  const fresh = await api.get<{ e2e: ConversationE2E | null }>(`/api/conversations/${active.id}/e2e`);
                  e2e = fresh.e2e;
                }
                if (e2e) setE2eState(e2e);
              }
              if (!e2e) {
                toast('加密失败', '无法创建群密钥，请稍后重试', 'danger');
                return;
              }
              const raw = await loadGroupKey(me.id, active.id, e2e, e2eDirectory);
              if (!raw) {
                toast('群密钥同步中', '本设备尚未获得群密钥，请稍候几秒后重试', 'default');
                return;
              }
              try {
                const patch = await buildMissingGroupEnvelopes(me.id, active.id, e2e, members, e2eDirectory);
                if (patch && Object.keys(patch).length > 0) {
                  const merged = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${active.id}/e2e/envelopes`, { envelopes: patch });
                  if (merged.e2e) {
                    e2e = merged.e2e;
                    setE2eState(merged.e2e);
                  }
                }
              } catch {
                /* 补齐信封失败不阻塞本条消息发送 */
              }
              const encrypted = await encryptGroup(me.id, active.id, e2e, e2eDirectory, text);
              if (!encrypted) {
                toast('加密失败', '群密钥不可用，请稍后重试', 'danger');
                return;
              }
              payload = { ...payload, ...encrypted, encrypted: true, e2e: 'group' };
            }
          }
        } catch (error: any) {
          console.error('[wepo] 消息加密失败', error);
          toast('加密失败', error?.message || '已取消发送，请检查会话密钥状态', 'danger');
          return;
        }
      }
      try {
        await api.post(`/api/conversations/${active.id}/messages`, payload);
      } catch (sendError: any) {
        const networkError = !navigator.onLine || sendError instanceof TypeError || /Failed to fetch|NetworkError|Load failed/i.test(String(sendError?.message || ''));
        if (networkError) {
          const pendingItem = {
            id: `pending-${crypto.randomUUID()}`,
            conversationId: active.id,
            display: text,
            payload,
            createdAt: new Date().toISOString()
          };
          savePending([...pendingRef.current, pendingItem]);
          setDraft('');
          setReplyTo(null);
          if (burn) setBurnMode(false);
          toast('网络不可用', '消息已加入待发送队列，网络恢复后自动重发', 'default');
          return;
        }
        throw sendError;
      }
      setDraft('');
      setReplyTo(null);
      if (burn) setBurnMode(false);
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
    const body = { type: kind, content: '', meta, clientId };
    const alreadyDelivered = async (): Promise<boolean> => {
      try {
        const page = await api.get<{ messages?: Array<Record<string, any>> }>(
          `/api/conversations/${conversationId}/messages?limit=20`
        );
        const list = Array.isArray(page) ? (page as any) : page?.messages || [];
        return list.some((m: any) => m && (m.clientId === clientId || m.meta?.clientId === clientId));
      } catch {
        return false;
      }
    };
    let lastError: any = null;
    for (let attempt = 0; attempt < 4; attempt += 1) {
      try {
        await api.post(`/api/conversations/${conversationId}/messages`, body);
        return;
      } catch (error: any) {
        lastError = error;
        const status = Number(error?.status || 0);
        const retryable = !status || status >= 500 || status === 408 || status === 429;
        // 弱网/超时后服务端可能已落库：先按 clientId 查一次，已存在则直接视为发送成功，避免“实际已发出却提示失败/一直转圈”
        if (await alreadyDelivered()) return;
        if (!retryable) break;
        await new Promise((resolve) => window.setTimeout(resolve, 900 * (attempt + 1)));
      }
    }
    // 重试耗尽前再确认一次（覆盖响应丢失但消息已落库的情况）
    if (await alreadyDelivered()) return;
    throw lastError || new Error('消息发送失败');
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
      toast('文件过大', '文件大小超出可上传范围', 'danger');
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

  const startVoiceRecording = async (conversationId: string) => {
    if (!navigator.mediaDevices?.getUserMedia || typeof window.MediaRecorder === 'undefined') {
      toast('无法录音', '当前浏览器不支持录音', 'danger');
      voiceHoldRef.current = false;
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true }
      });
      if (!voiceHoldRef.current) {
        stream.getTracks().forEach((track) => track.stop());
        return;
      }
      mediaStreamRef.current = stream;
      const preferredMime = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg;codecs=opus'].find(
        (type) => typeof MediaRecorder.isTypeSupported === 'function' && MediaRecorder.isTypeSupported(type)
      );
      let recorder: MediaRecorder;
      try {
        recorder = new MediaRecorder(stream, preferredMime ? { mimeType: preferredMime, audioBitsPerSecond: 64000 } : undefined);
      } catch {
        recorder = new MediaRecorder(stream);
      }
      mediaChunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data && event.data.size > 0) mediaChunksRef.current.push(event.data);
      };
      recorder.onerror = () => {
        setRecording(false);
        voiceHoldRef.current = false;
        mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
        mediaStreamRef.current = null;
        mediaRecorderRef.current = null;
        toast('录音失败', '请检查麦克风设备或权限后重试', 'danger');
      };
      recorder.onstop = async () => {
        const duration = Math.max(0, (Date.now() - recordStartRef.current) / 1000);
        const chunks = mediaChunksRef.current;
        mediaChunksRef.current = [];
        mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
        mediaStreamRef.current = null;
        mediaRecorderRef.current = null;
        const canceled = voiceCancelRef.current;
        voiceCancelRef.current = false;
        setRecordCancel(false);
        if (canceled) {
          toast('已取消录音', undefined, 'default');
          return;
        }
        if (chunks.length === 0) {
          toast('录音失败', '未采集到音频，请检查麦克风权限后重试', 'danger');
          return;
        }
        if (duration < 0.6) {
          toast('说话时间太短', '按住说话，松开发送', 'default');
          return;
        }
        const blob = new Blob(chunks, { type: recorder.mimeType || 'audio/webm' });
        if (!blob.size) {
          toast('录音失败', '音频数据为空，请重试', 'danger');
          return;
        }
        const mime = (blob.type || 'audio/webm').split(';')[0] || 'audio/webm';
        const stamp = Date.now();
        const ext = mime.includes('mp4') ? 'm4a' : mime.includes('ogg') ? 'ogg' : mime.includes('mpeg') ? 'mp3' : 'webm';
        let file = new File([blob], `语音-${stamp}.${ext}`, { type: mime });
        // WebM/OGG 统一转为 WAV，避免部分浏览器或内置 WebView 无法播放
        if (!mime.includes('mp4') && !mime.includes('wav') && !mime.includes('mpeg') && !mime.includes('aac')) {
          const wav = await convertVoiceBlobToWav(blob, stamp);
          if (wav) file = wav;
        }
        uploadAndSend(file, 'voice', { conversationId, duration: Math.max(1, Math.round(duration)) });
      };
      recorder.start(250);
      mediaRecorderRef.current = recorder;
      recordStartRef.current = Date.now();
      setRecordSeconds(0);
      setRecordCancel(false);
      voiceCancelRef.current = false;
      setRecording(true);
    } catch (err: any) {
      setRecording(false);
      voiceHoldRef.current = false;
      toast(
        '麦克风未授权',
        err?.name === 'NotAllowedError' ? '请在浏览器设置中允许使用麦克风' : '无法开始录音，请检查麦克风设备',
        'danger'
      );
    }
  };

  const stopVoiceRecording = (cancel = false) => {
    if (cancel) voiceCancelRef.current = true;
    setRecording(false);
    setRecordCancel(cancel);
    const recorder = mediaRecorderRef.current;
    if (recorder && recorder.state !== 'inactive') {
      try {
        recorder.stop();
      } catch {
        mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
      }
    } else {
      mediaStreamRef.current?.getTracks().forEach((track) => track.stop());
    }
  };

  const beginVoiceHold = (event: ReactPointerEvent<HTMLButtonElement>) => {
    if (!active || (event.pointerType === 'mouse' && event.button !== 0)) return;
    event.preventDefault();
    try { event.currentTarget.setPointerCapture(event.pointerId); } catch { /* ignore */ }
    voicePointerIdRef.current = event.pointerId;
    voiceStartYRef.current = event.clientY;
    voiceHoldRef.current = true;
    voiceCancelRef.current = false;
    setRecordCancel(false);
    if (!recording) void startVoiceRecording(active.id);
  };

  const moveVoiceHold = (event: ReactPointerEvent<HTMLButtonElement>) => {
    if (!voiceHoldRef.current || event.pointerId !== voicePointerIdRef.current) return;
    const cancel = event.clientY - voiceStartYRef.current < -70;
    if (cancel !== voiceCancelRef.current) {
      voiceCancelRef.current = cancel;
      setRecordCancel(cancel);
    }
  };

  const endVoiceHold = (event: ReactPointerEvent<HTMLButtonElement>, forceCancel?: boolean) => {
    if (!voiceHoldRef.current) return;
    if (voicePointerIdRef.current !== null && event.pointerId !== voicePointerIdRef.current) return;
    voiceHoldRef.current = false;
    voicePointerIdRef.current = null;
    try { event.currentTarget.releasePointerCapture(event.pointerId); } catch { /* ignore */ }
    stopVoiceRecording(forceCancel === true || voiceCancelRef.current);
  };

  useEffect(() => {
    setVoiceMode(false);
    if (voiceHoldRef.current) {
      voiceHoldRef.current = false;
      stopVoiceRecording(true);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active?.id]);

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

  const deleteMessageForMe = (message: Message) => {
    confirm({
      title: '删除这条消息？',
      message: '将仅从你的聊天记录中移除，对方及其他成员仍可看到该消息，删除后无法恢复；如需双方同时清除请在 3 分钟内使用撤回。',
      confirmText: '仅删除我的记录',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/messages/${message.id}`);
          await refresh();
          toast('已从你的记录中删除', undefined, 'success');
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
    if (!me || !data || !isConversationE2eActive(conv, me.id)) return null;
    try {
      if (conv.type === 'direct') {
        const peer = conv.memberIds.find((uid) => uid !== me.id);
        if (!peer || !hasUsableKey(e2eDirectory, peer)) return null;
        return { ...(await encryptDirect(me.id, peer, e2eDirectory, text)), encrypted: true, e2e: 'direct' as const };
      }
      if (conv.type === 'group' && !isOrganizationGroup(conv)) {
        const groupMembers = (conv.memberIds || []).filter((uid) => uid !== 'bot');
        if (groupMembers.length === 0 || groupMembers.some((uid) => !hasUsableKey(e2eDirectory, uid))) return null;
        let e2e = conv.e2e || null;
        if (!e2e) {
          const created = await createGroupKey(me.id, conv.id, groupMembers, e2eDirectory);
          try {
            const stored = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${conv.id}/e2e`, {
              envelopes: created.envelopes,
              deviceEnvelopes: created.deviceEnvelopes,
              createdBy: me.id,
              v: 2
            });
            e2e = stored.e2e;
            cacheGroupKey(me.id, conv.id, created.raw);
          } catch {
            const fresh = await api.get<{ e2e: ConversationE2E | null }>(`/api/conversations/${conv.id}/e2e`);
            e2e = fresh.e2e;
          }
        }
        if (!e2e) return null;
        const raw = await loadGroupKey(me.id, conv.id, e2e, e2eDirectory);
        if (!raw) return null;
        try {
          const patch = await buildMissingGroupEnvelopes(me.id, conv.id, e2e, groupMembers, e2eDirectory);
          if (patch && Object.keys(patch).length > 0) {
            const merged = await api.post<{ e2e: ConversationE2E }>(`/api/conversations/${conv.id}/e2e/envelopes`, { envelopes: patch });
            if (merged.e2e) e2e = merged.e2e;
          }
        } catch {
          /* ignore */
        }
        const encrypted = await encryptGroup(me.id, conv.id, e2e, e2eDirectory, text);
        if (!encrypted) return null;
        if (conv.id === active?.id) setE2eState(e2e);
        return { ...encrypted, encrypted: true, e2e: 'group' as const };
      }
    } catch (error) {
      console.error('[wepo] 转发加密失败', error);
    }
    return null;
  };

  const translateMessage = async (message: Message) => {
    if (translatingId === message.id) return;
    const plain = textOf(message);
    if (!plain.trim()) {
      toast('暂无可翻译的文字内容', undefined, 'danger');
      return;
    }
    const target: 'zh' | 'en' = /[\u4e00-\u9fa5]/.test(plain) ? 'en' : 'zh';
    setTranslatingId(message.id);
    try {
      const result = await api.post<{ translatedText: string }>('/api/translate', {
        messageId: message.id,
        text: plain,
        target
      });
      setTranslations((prev) => ({ ...prev, [message.id]: { text: result.translatedText, target } }));
    } catch (error: any) {
      toast('翻译失败', error.message, 'danger');
    } finally {
      setTranslatingId('');
    }
  };

  const transcribeMessage = async (message: Message) => {
    if (transcribingId === message.id) return;
    setTranscribingId(message.id);
    try {
      const result = await api.post<{ text: string }>(`/api/messages/${message.id}/transcribe`);
      setTranscriptOverride((prev) => ({ ...prev, [message.id]: result.text }));
    } catch (error: any) {
      toast('转文字失败', error.message, 'danger');
    } finally {
      setTranscribingId('');
    }
  };

  const jumpToMessage = async (messageId: string) => {
    const scrollTo = () => {
      const element = document.getElementById(`msg-${messageId}`);
      if (!element) return false;
      element.scrollIntoView({ behavior: 'smooth', block: 'center' });
      setHighlightId(messageId);
      window.setTimeout(() => setHighlightId((current) => (current === messageId ? '' : current)), 3800);
      return true;
    };
    setChatSearch('');
    window.setTimeout(() => {
      if (scrollTo()) return;
      if (hasMore) {
        void loadOlder().then(() => {
          window.setTimeout(() => {
            if (!scrollTo()) toast('未找到原消息', '原消息可能已被删除或不在当前记录中', 'default');
          }, 450);
        });
      } else {
        toast('未找到原消息', '原消息可能已被删除或不在当前记录中', 'default');
      }
    }, 60);
  };

  const toggleSelect = (messageId: string) => {
    setSelectedIds((prev) => (prev.includes(messageId) ? prev.filter((id) => id !== messageId) : [...prev, messageId]));
  };

  const sendMergedForward = async (conv: Conversation) => {
    const pickedAll = messages.filter((m) => selectedIds.includes(m.id) && !m.recalled && m.type !== 'system');
    if (pickedAll.length === 0) {
      toast('请选择要转发的消息', undefined, 'danger');
      return;
    }
    const picked = pickedAll.slice(0, 25);
    const records = picked.map((m) => ({
      id: m.id,
      senderId: m.senderId,
      senderName: userOf(m.senderId)?.name || '成员',
      type: m.type,
      content: String(m.type === 'text' ? textOf(m) : previewOf(m)).slice(0, 120),
      meta: m.type === 'text' ? {} : {
        name: m.meta?.name,
        ext: m.meta?.ext,
        size: m.meta?.size,
        duration: m.meta?.duration,
        title: m.meta?.title,
        desc: m.meta?.desc,
        cardType: m.meta?.cardType
      },
      createdAt: m.createdAt
    }));
    const meta = {
      cardType: 'chat_record',
      title: '聊天记录',
      desc: `${records[0]?.senderName || '成员'} 等 ${pickedAll.length} 条消息`,
      count: pickedAll.length,
      records
    };
    try {
      await api.post(`/api/conversations/${conv.id}/messages`, {
        type: 'card',
        content: `聊天记录（${pickedAll.length} 条）`,
        meta,
        replyTo: null,
        clientId: crypto.randomUUID()
      });
      toast('已合并转发', `共 ${records.length} 条消息 → ${conv.name}`, 'success');
      setForwardMode('single');
      setForwardMsg(null);
      setForwardQuery('');
      setSelectMode(false);
      setSelectedIds([]);
    } catch (error: any) {
      toast('合并转发失败', error.message, 'danger');
    }
  };

  const saveGroupInfo = async () => {
    if (!active || manageBusy) return;
    if (!manageName.trim()) {
      toast('请填写群名称', undefined, 'danger');
      return;
    }
    setManageBusy(true);
    try {
      await api.patch(`/api/conversations/${active.id}`, {
        name: manageName.trim(),
        announcement: manageAnnouncement.trim()
      });
      await refresh();
      toast('群资料已保存', manageName.trim(), 'success');
    } catch (error: any) {
      toast('保存失败', error.message, 'danger');
    } finally {
      setManageBusy(false);
    }
  };

  const uploadGroupAvatar = (file: File) => {
    if (!active) return;
    if (!file.type.startsWith('image/')) {
      toast('文件类型不支持', '请选择图片文件', 'danger');
      return;
    }
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = async () => {
      const size = Math.min(image.width, image.height);
      const canvas = document.createElement('canvas');
      canvas.width = 256;
      canvas.height = 256;
      const ctx = canvas.getContext('2d');
      if (!ctx) return;
      ctx.drawImage(image, (image.width - size) / 2, (image.height - size) / 2, size, size, 0, 0, 256, 256);
      const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
      URL.revokeObjectURL(objectUrl);
      try {
        await api.patch(`/api/conversations/${active.id}`, { avatarUrl: dataUrl });
        await refresh();
        toast('群头像已更新', undefined, 'success');
      } catch (error: any) {
        toast('群头像更新失败', error.message, 'danger');
      }
    };
    image.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      toast('图片读取失败', undefined, 'danger');
    };
    image.src = objectUrl;
  };

  const toggleGroupAdmin = async (userId: string) => {
    if (!active) return;
    const admins = active.adminIds || [];
    const next = admins.includes(userId) ? admins.filter((id) => id !== userId) : [...admins, userId];
    try {
      await api.patch(`/api/conversations/${active.id}`, { adminIds: next });
      await refresh();
      toast(admins.includes(userId) ? '已取消管理员' : '已设为管理员', userOf(userId)?.name, 'success');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const kickGroupMember = (user: User) => {
    if (!active) return;
    confirm({
      title: `移出群成员「${user.name}」？`,
      message: `移出后 ${user.name} 将无法继续接收该群消息，可稍后重新邀请加入。`,
      confirmText: '确认移出',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/conversations/${active.id}/members/${user.id}`);
          await refresh();
          toast('已移出群成员', user.name, 'success');
        } catch (error: any) {
          toast('移出失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const dissolveGroup = () => {
    if (!active) return;
    confirm({
      title: `解散群聊「${active.name}」？`,
      message: '解散后所有成员将无法再访问该群，群消息与群文件记录会被清除，且无法恢复。',
      confirmText: '确认解散',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/conversations/${active.id}`);
          await refresh();
          setGroupManageOpen(false);
          setInfoOpen(false);
          navigate('/chat?list=1');
          toast('群聊已解散', active.name, 'success');
        } catch (error: any) {
          toast('解散失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const pinConversation = async (conv: Conversation) => {
    try {
      await api.post(`/api/conversations/${conv.id}/pin`);
      await refresh();
      toast(conv.pinned?.includes(me?.id || '') ? '已取消置顶' : '已置顶会话', conv.name, 'success');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const muteConversation = async (conv: Conversation) => {
    try {
      await api.post(`/api/conversations/${conv.id}/mute`);
      await refresh();
      toast(conv.muted?.includes(me?.id || '') ? '已关闭免打扰' : '已开启免打扰', conv.name, 'success');
    } catch (error: any) {
      toast('操作失败', error.message, 'danger');
    }
  };

  const leaveConversationById = (conv: Conversation) => {
    const organization = conv.type === 'group' && (conv.allHands || conv.departmentId);
    if (organization) {
      toast('该群由组织架构同步', '全员群与部门群不支持手动退出', 'default');
      return;
    }
    confirm({
      title: `退出「${conv.name}」？`,
      message: conv.type === 'direct' ? '退出后该单聊会从你的会话列表隐藏，对方仍可发起新会话。' : '退出后你将不再接收该群消息；群文件与历史记录不会删除。',
      confirmText: '确认退出',
      danger: true,
      onConfirm: async () => {
        try {
          await api.post(`/api/conversations/${conv.id}/leave`);
          await refresh();
          if (conv.id === active?.id) navigate('/chat?list=1');
          toast('已退出会话', conv.name, 'success');
        } catch (error: any) {
          toast('退出失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const clearConversationHistory = (conv: Conversation) => {
    confirm({
      title: '删除我的聊天记录？',
      message: '将清除你在当前会话中的历史消息、未读和列表预览，且无法恢复。对方及其他成员的记录不受影响。',
      confirmText: '仅删除我的',
      danger: true,
      onConfirm: async () => {
        try {
          await api.del(`/api/conversations/${conv.id}/messages`);
          if (conv.id === active?.id) {
            setOlderMessages([]);
            setHasMore(false);
          }
          await refresh();
          toast('已删除你的聊天记录', '其他成员的记录保持不变', 'success');
        } catch (error: any) {
          toast('删除失败', error.message, 'danger');
          throw error;
        }
      }
    });
  };

  const forwardTo = async (conv: Conversation) => {
    if (forwardMode === 'merged') {
      await sendMergedForward(conv);
      return;
    }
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
      const targetE2e = isConversationE2eActive(conv, me?.id);
      const encrypted = forwardMsg.type === 'text' ? await encryptForConversation(conv, plain) : null;
      if (targetE2e && forwardMsg.type === 'text' && !encrypted) {
        toast('无法转发', '目标会话已开启端到端加密，但密钥尚未就绪，请稍后重试', 'danger');
        return;
      }
      if (encrypted) payload = { ...payload, ...encrypted };
      await api.post(`/api/conversations/${conv.id}/messages`, payload);
      setForwardMsg(null);
      setForwardQuery('');
      toast('已转发', `发送至「${conv.name}」`, 'success');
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
    startDirectCall(peerId, peer?.name || active.name, mode, active.id);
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
  const peerUser = peerId ? userOf(peerId) : null;
  const peerDeptName = peerUser ? data.departments.find((dept) => dept.id === peerUser.deptId)?.name || '' : '';
  const peerLine = [peerUser?.title, peerDeptName].filter(Boolean).join(' · ');
  const activeTitle = active
    ? isAiConv
      ? '维科 AI'
      : active.type === 'direct'
        ? displayName(peerUser?.name || active.name)
        : displayName(active.name)
    : '';
  const activePeerVerified = isCouncilVerified(peerUser, data.departments || []);
  /** 单聊使用对方头像与姓名，群聊使用群头像与群名称。 */
  const convView = (conv: Conversation) => {
    if (conv.type === 'direct') {
      const peer = (conv.memberIds || []).filter((uid) => uid && uid !== me.id).map((uid) => userOf(uid)).find(Boolean);
      const name = displayName(peer?.name || conv.name);
      return { name, avatarId: peer?.id || conv.id, avatarName: groupLabel(name, conv.type), square: false };
    }
    return { name: displayName(conv.name), avatarId: conv.id, avatarName: groupLabel(conv.name, conv.type), square: true };
  };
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

  const gotoSearchHit = (direction: number) => {
    const marks = Array.from(document.querySelectorAll('.chat-search-mark')) as HTMLElement[];
    if (marks.length === 0) {
      toast('当前没有匹配结果', '换个关键词试试', 'default');
      return;
    }
    const next = (searchCursor + direction + marks.length) % marks.length;
    setSearchCursor(next);
    marks.forEach((mark, index) => mark.classList.toggle('active-hit', index === next));
    marks[next].scrollIntoView({ behavior: 'smooth', block: 'center' });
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
            const locked = Array.isArray(conv.watermarkBy) && conv.watermarkBy.some((uid) => uid && uid !== me.id);
            const view = convView(conv);
            return (
              <button
                key={conv.id}
                className={`conv-item${conv.id === active?.id ? ' active' : ''}`}
                onClick={() => navigate(`/chat/${conv.id}`)}
                onContextMenu={(event) => {
                  event.preventDefault();
                  menuGuardRef.current = Date.now();
                  setConvMenu({ x: event.clientX, y: event.clientY, conv });
                }}
                onTouchStart={(event) => {
                  const touch = event.touches[0];
                  if (!touch) return;
                  if (convPressTimer.current) window.clearTimeout(convPressTimer.current);
                  convPressTimer.current = window.setTimeout(() => {
                    menuGuardRef.current = Date.now();
                    setConvMenu({ x: Math.min(touch.clientX, window.innerWidth - 190), y: touch.clientY - 120, conv });
                  }, 550);
                }}
                onTouchEnd={() => { if (convPressTimer.current) window.clearTimeout(convPressTimer.current); }}
                onTouchMove={() => { if (convPressTimer.current) window.clearTimeout(convPressTimer.current); }}
              >
                <Avatar name={view.avatarName} id={view.avatarId} size={44} square={view.square} />
                <div className="conv-main">
                  <div className="conv-name">
                    {pinned && !(conv.ai === true) ? <Pin size={10} /> : null}
                    <span className="nowrap">{view.name}</span>
                    {conv.ai === true || (conv.memberIds || []).includes('bot') ? <Tag tone="acid">AI</Tag> : null}
                    {conv.allHands ? <Tag tone="ink">10K</Tag> : conv.departmentId ? <Tag tone="ink">部门</Tag> : null}
                    {muted ? <BellOff size={10} color="var(--faint)" /> : null}
                  </div>
                  <span className="conv-preview">
                    {locked ? '🔒 已开启禁止截屏，请在 App 中查看' : (
                      <>
                        {last?.senderId === me.id ? '我: ' : ''}
                        {previewOf(last)}
                      </>
                    )}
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
                <Avatar
                  name={active.type === 'direct' ? groupLabel(activeTitle, 'direct') : groupLabel(active.name, active.type)}
                  id={active.type === 'direct' ? peerUser?.id || peerId || active.id : active.id}
                  size={40}
                  square={active.type !== 'direct'}
                  online={active.type === 'direct' ? peerUser?.online : undefined}
                />
              </button>
              <div>
                <h3>
                  <span className="nowrap">{activeTitle}</span>
                  {activePeerVerified ? (
                    <span className="chat-verified" title="理事会认证"><BadgeCheck size={16} /></span>
                  ) : null}
                  {isAiConv ? <Tag tone="acid">AI</Tag> : null}
                  {active.allHands ? <Tag tone="acid">全员</Tag> : active.departmentId ? <Tag tone="acid">部门群</Tag> : null}
                </h3>
                <div className="chat-sub">
                  {isAiConv ? (
                    <>
                      {botThinking && aiStream === undefined ? (
                        <>
                          <Sparkles size={9} /> 维科 AI 正在思考
                          <span className="ai-dots"><i /><i /><i /></span>
                        </>
                      ) : (
                        <>
                          <Sparkles size={9} /> AI 智能助手 · 可查询数据并代为办理
                        </>
                      )}
                    </>
                  ) : active.type === 'direct' ? (
                    <>
                      {peerLine ? <span className="chat-sub-title">{peerLine}</span> : null}
                      {peerLine ? <span>·</span> : null}
                      <span className={`chat-online${peerUser?.online ? ' is-online' : ''}`}>
                        <i /> {peerUser?.online ? '在线' : '离线'}
                      </span>
                      <span className="chat-sub-sep">·</span>
                      <span className="chat-sub-lock">
                        <Lock size={10} /> {!activeE2e ? '未开启端到端加密' : directSecure ? '端到端加密' : '待对方注册密钥'}
                      </span>
                    </>
                  ) : active.type === 'system' ? (
                    <>
                      <ShieldCheck size={9} /> 平台内置 · 本地会话
                    </>
                  ) : (
                    <>
                      <Users size={9} /> {(active.memberCount || 0).toLocaleString()} 名成员
                      <span>·</span>
                      <Lock size={9} /> {activeOrganizationGroup ? '传输加密' : !activeE2e ? '端到端加密未开启' : groupSecure ? '群密钥加密' : '群密钥未就绪'}
                    </>
                  )}
                </div>
              </div>
            </div>
            <div className="chat-actions">
              <IconBtn label="搜索聊天记录" active={searchOpen} onClick={() => setSearchOpen((prev) => !prev)}>
                <Search size={17} />
              </IconBtn>
              {!isAiConv && canDingActiveGroup ? (
                <IconBtn label="DING 提醒" onClick={() => setDingOpen(true)}>
                  <BellRing size={17} />
                </IconBtn>
              ) : null}
              {!isAiConv ? (
                <>
                  <IconBtn label="语音通话" onClick={() => startCall('audio')}>
                    <Phone size={17} />
                  </IconBtn>
                  <IconBtn label="视频通话" onClick={() => startCall('video')}>
                    <Video size={17} />
                  </IconBtn>
                </>
              ) : null}
              <IconBtn label="会话信息" onClick={() => setInfoOpen(true)}>
                <Info size={17} />
              </IconBtn>
              <div className="chat-more-wrap" ref={moreRef}>
                <IconBtn label="更多操作" active={moreOpen} onClick={() => setMoreOpen((prev) => !prev)}>
                  <MoreHorizontal size={17} />
                </IconBtn>
                {moreOpen ? (
                  <div className="chat-more-menu">
                    {!isAiConv ? (
                      <button onClick={() => { setMoreOpen(false); togglePin(); }}>
                        <Pin size={13} />
                        {active.pinned?.includes(me.id) ? '取消置顶' : '置顶会话'}
                      </button>
                    ) : null}
                    {!isAiConv ? (
                      <button onClick={() => { setMoreOpen(false); toggleMute(); }}>
                        {active.muted?.includes(me.id) ? <BellRing size={13} /> : <BellOff size={13} />}
                        {active.muted?.includes(me.id) ? '关闭免打扰' : '消息免打扰'}
                      </button>
                    ) : null}
                    {!isAiConv && canToggleE2e ? (
                      <button onClick={() => { setMoreOpen(false); void toggleE2e(); }}>
                        <Lock size={13} />
                        {active.type === 'group'
                          ? ((active.e2eEnabledBy || []).length > 0 ? '关闭端到端加密' : '开启端到端加密')
                          : (activeE2eOptIn ? '关闭端到端加密' : '开启端到端加密（需双方开启）')}
                      </button>
                    ) : null}
                    <button onClick={() => { setMoreOpen(false); setInfoOpen(true); }}>
                      <Info size={13} />
                      会话信息
                    </button>
                    <button onClick={() => { setMoreOpen(false); setSelectMode(true); setSelectedIds([]); }}>
                      <ListChecks size={13} />
                      多选消息
                    </button>
                    {!isAiConv && active.type === 'group' && canManageActiveGroup ? (
                      <button onClick={() => { setMoreOpen(false); setGroupManageOpen(true); }}>
                        <Pencil size={13} />
                        群管理
                      </button>
                    ) : null}
                    {!isAiConv ? (
                      <button className="is-danger" onClick={() => { setMoreOpen(false); clearMyHistory(); }}>
                        <Trash2 size={13} />
                        删除我的聊天记录
                      </button>
                    ) : null}
                    {!isAiConv && (active.type === 'direct' || !activeOrganizationGroup) ? (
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

          {noScreenshotBlocked ? (
            <div className="chat-body" style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 32, textAlign: 'center' }}>
              <div style={{ maxWidth: 420 }}>
                <Lock size={30} style={{ color: 'var(--danger)', marginBottom: 10 }} />
                <h3 style={{ marginBottom: 8 }}>该会话已开启“不允许截屏”保护</h3>
                <p className="muted" style={{ lineHeight: 1.7 }}>
                  对方开启了禁止截屏与水印保护。网页版无法在系统层面禁止截屏，为保护会话隐私与内容安全，
                  该会话在网页版禁止查看，请使用维科办公 App 打开。
                </p>
              </div>
            </div>
          ) : (
          <>
          {searchOpen ? (
            <div className="chat-notice">
              <Search size={12} />
              <input
                autoFocus
                value={chatSearch}
                onChange={(event) => setChatSearch(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') {
                    event.preventDefault();
                    gotoSearchHit(event.shiftKey ? -1 : 1);
                  }
                }}
                placeholder="搜索当前会话内容…"
                style={{ border: 0, background: 'transparent', outline: 'none', flex: 1, fontSize: 13 }}
              />
              <span className="mono">{shownMessages.length} 条结果</span>
              <IconBtn label="上一处匹配" onClick={() => gotoSearchHit(-1)}>
                <ArrowLeft size={13} style={{ transform: 'rotate(90deg)' }} />
              </IconBtn>
              <IconBtn label="下一处匹配" onClick={() => gotoSearchHit(1)}>
                <ArrowLeft size={13} style={{ transform: 'rotate(-90deg)' }} />
              </IconBtn>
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

          <div
            className="chat-body"
            ref={bodyRef}
            style={appConfig?.chatBackground?.imageUrl ? {
              backgroundImage: `linear-gradient(rgba(244,242,237,0.72), rgba(244,242,237,0.72)), url("${appConfig.chatBackground.imageUrl}")`,
              backgroundSize: 'cover',
              backgroundPosition: 'center'
            } : undefined}
          >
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
              const isAiMessage = message.senderId === 'bot' || message.meta?.ai === true;
              const replied = message.replyTo ? messages.find((m) => m.id === message.replyTo) : null;
              const repliedImage = replied && !replied.recalled && replied.type === 'image' ? String(replied.meta?.url || '') : '';
              const repliedText = !replied ? '' : replied.recalled ? '消息已撤回'
                : (replied.type === 'image' || replied.type === 'video' || replied.type === 'file' || replied.type === 'voice')
                  ? previewOf(replied)
                  : textOf(replied);
              const readers = typeof message.readCount === 'number'
                ? message.readCount
                : message.readBy.filter((uid) => uid !== me.id && uid !== 'bot').length;
              const recipientCount = message.recipientCount || 0;
              const receiptText = message.id.startsWith('local-')
                ? '发送中'
                : message.id.startsWith('pending-')
                  ? message.meta?.sendFailed ? '发送失败' : '网络恢复后发送'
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
                      id={`msg-${message.id}`}
                      className={`msg-row${mine ? ' mine' : ''}${highlightId === message.id ? ' msg-highlight' : ''}${selectMode && selectedIds.includes(message.id) ? ' msg-selected' : ''}`}
                      initial={{ opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      transition={{ duration: 0.26, ease: [0.16, 1, 0.3, 1] }}
                    >
                      {selectMode ? (
                        <button
                          type="button"
                          className={`msg-select-box${selectedIds.includes(message.id) ? ' checked' : ''}`}
                          aria-label={selectedIds.includes(message.id) ? '取消选择消息' : '选择消息'}
                          onClick={(event) => { event.stopPropagation(); toggleSelect(message.id); }}
                        >
                          {selectedIds.includes(message.id) ? <Check size={12} /> : null}
                        </button>
                      ) : null}
                      <button
                        type="button"
                        className="avatar-link"
                        aria-label={isAiMessage ? '维科 AI' : `查看${displayName(sender?.name || '成员')}主页`}
                        onClick={() => { if (!isAiMessage) openProfile(message.senderId); }}
                      >
                        <Avatar name={isAiMessage ? '维科 AI' : sender?.name || '未知'} id={isAiMessage ? 'bot' : message.senderId} size={30} />
                      </button>
                      <div className="msg-col">
                        <div className="msg-meta">
                          {!mine ? <strong>{isAiMessage ? '维科 AI' : displayName(sender?.name || '未知')}</strong> : null}
                          {!mine && isAiMessage ? <span className="ai-msg-tag">AI</span> : null}
                          <span>{formatTime(message.createdAt)}</span>
                          {message.meta?.ding ? <span className="msg-ding-tag">DING</span> : null}
                          {mine ? <span>{receiptText}</span> : null}
                        </div>
                        <div
                          className={`bubble${isAiMessage ? ' ai-bubble' : ''}${message.meta?.ding ? ' ding-bubble' : ''}${selectMode && selectedIds.includes(message.id) ? ' selected' : ''}`}
                          onContextMenu={(event) => {
                            event.preventDefault();
                            event.stopPropagation();
                            menuGuardRef.current = Date.now();
                            setContextMenu({ x: event.clientX, y: event.clientY, message });
                          }}
                          onTouchStart={(event) => {
                            if (selectMode) return;
                            const touch = event.touches[0];
                            if (!touch) return;
                            if (msgPressTimer.current) window.clearTimeout(msgPressTimer.current);
                            msgPressTimer.current = window.setTimeout(() => {
                              menuGuardRef.current = Date.now();
                              setContextMenu({ x: Math.min(touch.clientX, window.innerWidth - 190), y: Math.max(60, touch.clientY - 160), message });
                            }, 520);
                          }}
                          onTouchEnd={() => { if (msgPressTimer.current) window.clearTimeout(msgPressTimer.current); }}
                          onTouchMove={() => { if (msgPressTimer.current) window.clearTimeout(msgPressTimer.current); }}
                          onClick={() => {
                            if (selectMode) toggleSelect(message.id);
                          }}
                        >
                          <div className="msg-actions">
                            <IconBtn label="回复" onClick={() => setReplyTo(message)}>
                              <Reply size={12} />
                            </IconBtn>
                            <IconBtn label="复制" onClick={() => copyMessage(message)}>
                              <Copy size={12} />
                            </IconBtn>
                            <IconBtn label="转发" onClick={() => { setForwardMode('single'); setForwardMsg(message); }}>
                              <Forward size={12} />
                            </IconBtn>
                            <IconBtn label="多选" onClick={() => { setSelectMode(true); setSelectedIds([message.id]); }}>
                              <ListChecks size={12} />
                            </IconBtn>
                            {message.type === 'text' ? (
                              <IconBtn
                                label={translatingId === message.id ? '翻译中…' : '翻译'}
                                disabled={translatingId === message.id}
                                onClick={() => void translateMessage(message)}
                              >
                                <Languages size={12} />
                              </IconBtn>
                            ) : null}
                            {message.type === 'voice' ? (
                              <IconBtn
                                label={transcribingId === message.id ? '转文字中…' : '转文字'}
                                disabled={transcribingId === message.id}
                                onClick={() => void transcribeMessage(message)}
                              >
                                <FileText size={12} />
                              </IconBtn>
                            ) : null}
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
                            <div
                              className="reply-quote clickable"
                              role="button"
                              tabIndex={0}
                              title="点击跳转到原消息"
                              onClick={(event) => {
                                event.stopPropagation();
                                void jumpToMessage(replied.id);
                              }}
                            >
                              {repliedImage ? (
                                <img
                                  className="reply-quote-thumb"
                                  src={withFileToken(repliedImage)}
                                  alt={replied.meta?.name || '引用的图片'}
                                  loading="lazy"
                                />
                              ) : null}
                              <span className="reply-quote-text">
                                {userOf(replied.senderId)?.name || '对方'}：{repliedText.slice(0, 40)}
                              </span>
                            </div>
                          ) : message.replyTo ? (
                            <div
                              className="reply-quote clickable"
                              role="button"
                              tabIndex={0}
                              title="点击查找原消息"
                              onClick={(event) => {
                                event.stopPropagation();
                                void jumpToMessage(message.replyTo!);
                              }}
                            >
                              <span className="reply-quote-text">引用的消息不在当前记录中，点击查找</span>
                            </div>
                          ) : null}
                          {message.meta?.ding ? (
                            <DingMessageCard text={textOf(message)} mine={mine} />
                          ) : message.type === 'card' && message.meta?.cardType === 'missed_call' ? (
                            <MissedCallCard
                              meta={message.meta}
                              mine={mine}
                              senderName={sender?.name || ''}
                              onCall={(mode) => startCall(mode)}
                              onReply={() => {
                                composerRef.current?.focus();
                                toast('已定位到输入框', '输入消息回复对方', 'default');
                              }}
                            />
                          ) : message.type === 'card' && message.meta?.cardType === 'chat_record' ? (
                            <ChatRecordCard
                              meta={message.meta}
                              onOpen={() => {
                                const records = Array.isArray(message.meta?.records)
                                  ? message.meta.records
                                  : Array.isArray(message.meta?.messages)
                                    ? message.meta.messages
                                    : [];
                                setChatRecord({
                                  title: String(message.meta?.title || '聊天记录'),
                                  desc: String(message.meta?.desc || ''),
                                  records
                                });
                              }}
                            />
                          ) : message.burnAfterRead ? (
                            (() => {
                              const burned = Boolean(message.burned || burnConsumed[message.id]);
                              const canOpen = !burned && !mine;
                              return (
                                <button
                                  type="button"
                                  className="burn-bubble"
                                  disabled={!canOpen}
                                  onClick={(event) => {
                                    event.stopPropagation();
                                    if (canOpen) void openBurnMessage(message);
                                  }}
                                  style={{
                                    display: 'flex',
                                    alignItems: 'center',
                                    gap: 8,
                                    border: 0,
                                    background: 'transparent',
                                    color: 'inherit',
                                    padding: 0,
                                    cursor: canOpen ? 'pointer' : 'default',
                                    textAlign: 'left'
                                  }}
                                >
                                  <Lock size={14} />
                                  <span>
                                    {burned
                                      ? '阅后即焚消息已销毁'
                                      : mine
                                        ? '阅后即焚消息 · 仅对方可查看一次'
                                        : '阅后即焚消息 · 点击查看（仅一次）'}
                                  </span>
                                </button>
                              );
                            })()
                          ) : message.type === 'image' ? (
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
                              <p className="muted" style={{ fontSize: 12 }}>{message.meta?.desc}</p>
                              {message.meta?.url ? (
                                <a href={withFileToken(String(message.meta.url))} target="_blank" rel="noreferrer" className="muted" style={{ fontSize: 12, textDecoration: 'underline' }}>
                                  打开链接
                                </a>
                              ) : null}
                            </div>
                          ) : isAiMessage ? (
                            <MarkdownText text={textOf(message)} highlight={chatSearch.trim()} />
                          ) : (
                            <MessageText text={textOf(message)} highlight={chatSearch.trim()} />
                          )}
                          {message.type === 'voice' ? (
                            <div className="voice-transcript">
                              {transcriptOverride[message.id] || message.transcript ? (
                                <p>{transcriptOverride[message.id] || message.transcript}</p>
                              ) : null}
                              {transcribingId === message.id ? <p className="muted">正在识别语音内容…</p> : null}
                              <button
                                type="button"
                                className="voice-transcript-btn"
                                disabled={transcribingId === message.id}
                                onClick={() => void transcribeMessage(message)}
                              >
                                {transcribingId === message.id
                                  ? '转文字中…'
                                  : transcriptOverride[message.id] || message.transcript
                                    ? '重新转文字'
                                    : '转文字'}
                              </button>
                            </div>
                          ) : null}
                          {translations[message.id] ? (
                            <div className="translation-block">
                              <span className="translation-tag">
                                {translations[message.id].target === 'en' ? 'EN 译文' : '中文译文'}
                              </span>
                              <p>{translations[message.id].text}</p>
                              <button
                                type="button"
                                className="voice-transcript-btn"
                                disabled={translatingId === message.id}
                                onClick={() => void translateMessage(message)}
                              >
                                {translatingId === message.id ? '翻译中…' : '重新翻译'}
                              </button>
                            </div>
                          ) : null}
                        </div>
                      </div>
                    </motion.div>
                  )}
                </div>
              );
            })}
            {isAiConv ? (() => {
              const lastMsg = messages[messages.length - 1];
              const lastIsBot = Boolean(
                lastMsg && (lastMsg.senderId === 'bot' || lastMsg.meta?.ai === true) &&
                !lastMsg.id.startsWith('local-') && !lastMsg.id.startsWith('pending-')
              );
              const streamVisible = aiStream !== undefined && !(
                lastIsBot && lastMsg &&
                (aiStream.length === 0 || lastMsg.content.startsWith(aiStream) || lastMsg.content === aiStream)
              );
              const thinkingVisible = !streamVisible && botThinking;
              if (!streamVisible && !thinkingVisible) return null;
              return (
                <motion.div
                  className="msg-row ai-stream-row"
                  initial={{ opacity: 0, y: 8 }}
                  animate={{ opacity: 1, y: 0 }}
                  transition={{ duration: 0.2 }}
                >
                  <Avatar name="维科 AI" id="bot" size={30} />
                  <div className="msg-col">
                    <div className="msg-meta">
                      <strong>维科 AI</strong>
                      <span className="ai-msg-tag">AI</span>
                    </div>
                    <div className="bubble ai-bubble">
                      {streamVisible && aiStream ? (
                        <>
                          <MarkdownText text={aiStream} />
                          <div className="ai-generating">
                            <span className="ai-dots"><i /><i /><i /></span> 正在生成…
                            <span className="ai-cursor" />
                          </div>
                        </>
                      ) : (
                        <div className="ai-thinking">
                          <span className="ai-dots"><i /><i /><i /></span> 正在思考…
                        </div>
                      )}
                    </div>
                  </div>
                </motion.div>
              );
            })() : typingVisible ? (
              <div className="typing-line">
                <i />
                <i />
                <i />
                {typing?.name || '对方'}正在输入
              </div>
            ) : null}
            <div ref={bottomRef} />
          </div>

          {selectMode ? (
            <div className="chat-select-bar">
              <span className="mono">已选 {selectedIds.length} 条</span>
              <button
                type="button"
                className="btn btn-quiet btn-sm"
                disabled={selectedIds.length === 0}
                onClick={() => {
                  setForwardMode('merged');
                  setForwardQuery('');
                  setForwardMsg(null);
                }}
              >
                <Forward size={12} /> 合并转发
              </button>
              <button
                type="button"
                className="btn btn-quiet btn-sm"
                disabled={selectedIds.length === 0}
                onClick={() => {
                  if (selectedIds.length === 0) return;
                  setSelectedIds([]);
                }}
              >
                清空
              </button>
              <button
                type="button"
                className="btn btn-quiet btn-sm"
                onClick={() => {
                  setSelectMode(false);
                  setSelectedIds([]);
                }}
              >
                取消多选
              </button>
            </div>
          ) : null}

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
              <div className="reply-quote" style={{ marginBottom: 8, display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <span className="reply-quote-text" style={{ display: 'flex', alignItems: 'center', gap: 6, minWidth: 0 }}>
                  {!replyTo.recalled && replyTo.type === 'image' && replyTo.meta?.url ? (
                    <img
                      className="reply-quote-thumb"
                      src={withFileToken(String(replyTo.meta.url))}
                      alt={replyTo.meta?.name || '引用的图片'}
                      loading="lazy"
                    />
                  ) : null}
                  <span className="nowrap">
                    回复 {displayName(userOf(replyTo.senderId)?.name || '成员')}：
                    {replyTo.recalled
                      ? '消息已撤回'
                      : (replyTo.type === 'image' || replyTo.type === 'video' || replyTo.type === 'file' || replyTo.type === 'voice')
                        ? previewOf(replyTo)
                        : textOf(replyTo).slice(0, 60)}
                  </span>
                </span>
                <button className="icon-btn" style={{ width: 20, height: 20 }} onClick={() => setReplyTo(null)}>
                  <X size={12} />
                </button>
              </div>
            ) : null}

            {isAiConv ? (
              <div className="ai-quick-row">
                <div className="ai-quick-head">
                  <Sparkles size={11} /> 快捷指令 · 点击直接问 AI
                </div>
                {aiConsent === true ? (
                  quickPromptsLoading && quickPrompts.length === 0 ? (
                    <span className="muted" style={{ fontSize: 12 }}>正在为你生成个性化快捷指令…</span>
                  ) : quickPrompts.length > 0 ? (
                    <div className="ai-quick-chips">
                      {quickPrompts.map((prompt) => (
                        <button
                          key={prompt}
                          type="button"
                          className="ai-quick-chip"
                          disabled={sending}
                          onClick={() => void send(prompt)}
                        >
                          {prompt}
                        </button>
                      ))}
                    </div>
                  ) : null
                ) : (
                  <button type="button" className="ai-quick-chip" onClick={() => setAiConsentDismissed(false)}>
                    查看并同意 AI 助手服务条款与数据授权
                  </button>
                )}
              </div>
            ) : null}

            <div className="composer-tools">
              {!isAiConv && active.type !== 'system' ? (
                <IconBtn
                  label={voiceMode ? '切换键盘输入' : '语音消息'}
                  active={voiceMode}
                  onClick={() => {
                    if (voiceMode && voiceHoldRef.current) {
                      voiceHoldRef.current = false;
                      stopVoiceRecording(true);
                    }
                    setVoiceMode((prev) => !prev);
                  }}
                >
                  {voiceMode ? <Keyboard size={16} /> : <Mic size={16} />}
                </IconBtn>
              ) : null}
              {!isAiConv && active.type === 'group' && !voiceMode ? (
                <IconBtn label="提醒成员" active={mentionOpen} onClick={insertMention}>
                  <AtSign size={16} />
                </IconBtn>
              ) : null}
              {!voiceMode ? (
                <IconBtn label="表情" active={emojiOpen} onClick={() => setEmojiOpen((prev) => !prev)}>
                  <Smile size={16} />
                </IconBtn>
              ) : null}
              {!isAiConv && !voiceMode ? (
                <>
                  <IconBtn label="图片/视频" onClick={() => imageRef.current?.click()}>
                    <ImageIcon size={16} />
                  </IconBtn>
                  <IconBtn label="文件" onClick={() => fileRef.current?.click()}>
                    <Paperclip size={16} />
                  </IconBtn>
                  {active.type === 'direct' && !active.ai ? (
                    <IconBtn
                      label={burnMode ? '取消阅后即焚' : '阅后即焚（仅查看一次）'}
                      active={burnMode}
                      onClick={() => setBurnMode((prev) => !prev)}
                    >
                      <Lock size={16} />
                    </IconBtn>
                  ) : null}
                  <IconBtn label="全屏输入" onClick={() => setFullInputOpen(true)}>
                    <Maximize2 size={15} />
                  </IconBtn>
                </>
              ) : null}
              <span className="grow" />
              <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
                {isAiConv ? 'WEPO AI' : activeE2e ? 'E2E / AES-256-GCM' : 'PLAIN'}
              </span>
            </div>

            {burnMode && burnAvailable ? (
              <div className="reply-quote" style={{ marginBottom: 8, borderColor: 'var(--danger)' }}>
                <span className="reply-quote-text" style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  <Lock size={12} /> 阅后即焚已开启：本条文字仅对方可查看一次，查看后立即销毁
                </span>
                <button className="icon-btn" style={{ width: 20, height: 20 }} onClick={() => setBurnMode(false)}>
                  <X size={12} />
                </button>
              </div>
            ) : null}

            {voiceMode && !isAiConv && active.type !== 'system' ? (
              <div className="voice-composer">
                <button
                  type="button"
                  className={`voice-hold-btn${recording ? ' recording' : ''}${recordCancel ? ' cancel' : ''}`}
                  onPointerDown={beginVoiceHold}
                  onPointerMove={moveVoiceHold}
                  onPointerUp={(event) => endVoiceHold(event, false)}
                  onPointerCancel={(event) => endVoiceHold(event, true)}
                  onContextMenu={(event) => event.preventDefault()}
                  onKeyDown={(event) => {
                    if ((event.key === ' ' || event.key === 'Enter') && !event.repeat && !recording) {
                      event.preventDefault();
                      voiceHoldRef.current = true;
                      voiceCancelRef.current = false;
                      void startVoiceRecording(active.id);
                    }
                  }}
                  onKeyUp={(event) => {
                    if ((event.key === ' ' || event.key === 'Enter') && voiceHoldRef.current) {
                      event.preventDefault();
                      voiceHoldRef.current = false;
                      stopVoiceRecording(false);
                    }
                  }}
                >
                  {recordCancel ? (
                    <>松开 取消</>
                  ) : recording ? (
                    <>
                      <span className="voice-wave-live"><i /><i /><i /><i /></span>
                      松手 发送 · {recordSeconds}s · 上滑取消
                    </>
                  ) : (
                    <>
                      <Mic size={18} /> 按住 说话
                    </>
                  )}
                </button>
                <div className="voice-mode-tip">
                  按住录音，松开发送；上滑取消。语音将作为语音消息发送到当前会话。
                </div>
              </div>
            ) : (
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
                  placeholder={
                    isAiConv
                      ? (aiConsent === true
                          ? '问问维科 AI，例如：总结今天的待办…'
                          : '请先同意 AI 助手服务条款并授权个人数据后使用')
                      : active.type === 'direct'
                        ? `发送消息给 ${activeTitle}…`
                        : '输入消息，@ 可提醒成员，Enter 发送'
                  }
                  rows={1}
                />
                <button
                  className="send-btn"
                  onClick={() => void send()}
                  disabled={!draft.trim() || sending || (isAiConv && aiConsent !== true)}
                  aria-label="发送"
                >
                  <Send size={17} />
                </button>
              </div>
            )}
            <UploadProgressPanel
              className="chat-upload-progress"
              tasks={uploadTasks}
              onRetry={retryChatUpload}
              onCancel={cancelChatUpload}
              onDismiss={dismissUploadTask}
            />
            <div className="composer-hint">
              <span>
                {isAiConv
                  ? '维科 AI 可查询并代为办理办公事项，回答由大模型生成，请核实关键信息'
                  : active.type === 'system'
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
              <span>
                {draft.split('\n').length > 3 ? (
                  <button type="button" className="composer-expand-hint" onClick={() => setFullInputOpen(true)}>
                    已超过 3 行 · 点击全屏输入
                  </button>
                ) : null}
                {draft.length} / 5000
              </span>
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
          </>
          )}
        </section>
      ) : (
        <section className="chat-main">
          <Empty title="选择一个会话" desc="从左侧选择会话，或发起新的对话" icon={<FileText size={22} />} />
        </section>
      )}

      {burnView ? (
        <div
          role="dialog"
          aria-modal="true"
          onClick={() => setBurnView(null)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 200,
            background: 'rgba(0,0,0,0.72)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 20
          }}
        >
          <div
            onClick={(event) => event.stopPropagation()}
            style={{
              width: '100%',
              maxWidth: 430,
              borderRadius: 16,
              background: 'var(--paper, #f4f2ed)',
              color: 'var(--ink, #1b2a24)',
              padding: 22,
              boxShadow: '0 20px 60px rgba(0,0,0,0.4)'
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13, color: 'var(--danger, #b3261e)', marginBottom: 10 }}>
              <Lock size={13} /> 阅后即焚 · 仅可查看一次，关闭后永久销毁
            </div>
            <div style={{ whiteSpace: 'pre-wrap', lineHeight: 1.7, fontSize: 16 }}>{burnView.content}</div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: 16 }}>
              <button type="button" className="btn btn-primary btn-sm" onClick={() => setBurnView(null)}>
                我已查看，关闭并销毁
              </button>
            </div>
          </div>
        </div>
      ) : null}

      <Modal
        open={isAiConv && aiConsent === false && !aiConsentDismissed}
        onClose={() => { if (!aiConsentBusy) setAiConsentDismissed(true); }}
        title="AI 助手服务条款与数据授权"
        subtitle="使用维科 AI 前，请仔细阅读并同意以下条款"
        width={560}
        footer={
          <>
            <Btn variant="quiet" disabled={aiConsentBusy} onClick={() => setAiConsentDismissed(true)}>暂不同意</Btn>
            <Btn variant="primary" disabled={aiConsentBusy} onClick={() => void agreeAiConsent()}>
              {aiConsentBusy ? '提交中…' : '同意并开始使用'}
            </Btn>
          </>
        }
      >
        <div className="ai-consent-terms">
          {(aiTerms.length > 0 ? aiTerms : FALLBACK_AI_TERMS).map((term, index) => (
            <p key={index}>{term}</p>
          ))}
        </div>
      </Modal>

      <Drawer
        open={infoOpen}
        onClose={() => setInfoOpen(false)}
        title={active ? activeTitle : '会话信息'}
        subtitle={
          active
            ? active.type === 'direct'
              ? peerLine || '单聊'
              : `${active.memberCount || 0} 名成员`
            : ''
        }
      >
        {active ? (
          <div className="chat-info">
            {active.type === 'direct' ? (
              <div className="direct-profile-card">
                <button
                  type="button"
                  className="avatar-link"
                  aria-label={`查看${activeTitle}资料`}
                  onClick={() => {
                    setInfoOpen(false);
                    if (peerId) openProfile(peerId);
                  }}
                >
                  <Avatar
                    id={peerUser?.id || peerId || active.id}
                    name={peerUser?.name || activeTitle}
                    size={64}
                    online={peerUser?.online}
                  />
                </button>
                <div className="direct-profile-main">
                  <div className="direct-profile-name">
                    <strong>{activeTitle}</strong>
                    {activePeerVerified ? (
                      <span className="chat-verified" title="理事会认证"><BadgeCheck size={16} /></span>
                    ) : null}
                  </div>
                  <span>{peerLine || '维科办公成员'}</span>
                  <em className="mono">
                    <i className={`chat-online${peerUser?.online ? ' is-online' : ''}`} />
                    {peerUser?.online ? '在线' : '离线'}
                    {peerUser?.employeeNo ? ` · 工号 ${peerUser.employeeNo}` : ''}
                  </em>
                </div>
                <Btn
                  size="sm"
                  variant="quiet"
                  onClick={() => {
                    setInfoOpen(false);
                    if (peerId) openProfile(peerId);
                  }}
                >
                  查看资料
                </Btn>
              </div>
            ) : (
              <div className="info-block">
                <span className="eyebrow">GROUP / 群资料</span>
                <p>{active.description || '暂无群描述'}</p>
                {active.announcement ? <p style={{ borderTop: '1px solid var(--line)', paddingTop: 8 }}>{active.announcement}</p> : null}
              </div>
            )}
            <div className="info-block">
              <span className="eyebrow">ENCRYPTION</span>
              <p>
                {active.type === 'direct'
                  ? !activeE2e
                    ? (activeE2eOptIn
                        ? '你已开启端到端加密，正在等待对方也开启；双方都开启后消息才会加密传输，当前仍以普通方式传输。'
                        : '端到端加密默认关闭，当前消息以普通方式传输。可在「更多」中开启（需双方都开启才会生效）。')
                    : directSecure
                      ? '单聊已启用端到端加密：双方都已开启，双方公钥在本机协商会话密钥，服务端只保存密文。'
                      : '双方已开启端到端加密，但对方尚未注册加密密钥；对方登录并注册密钥后即可加密发送。'
                  : activeOrganizationGroup
                    ? `${active.allHands ? '全员群' : '部门群'}为保证实时性与审计能力，采用传输加密与服务端留存。`
                    : !activeE2e
                      ? '端到端加密默认关闭，当前群消息以普通方式传输。群主或管理员可在「更多」中开启。'
                      : groupSecure
                        ? '群聊已启用群密钥端到端加密：每位成员持有一份加密的群密钥信封。'
                        : '群已开启端到端加密，群密钥尚未就绪：需要全部成员登录并注册公钥后，首次发送会自动创建群密钥。'}
              </p>
              {active.type === 'direct' && !activeOrganizationGroup ? (
                <div style={{ marginTop: 8 }}>
                  <Btn size="sm" variant={activeE2eOptIn ? 'quiet' : 'primary'} onClick={() => void toggleE2e()}>
                    {activeE2eOptIn ? '关闭我的端到端加密' : '我这边开启端到端加密'}
                  </Btn>
                </div>
              ) : null}
              {active.type === 'group' && !activeOrganizationGroup && canToggleE2e ? (
                <div style={{ marginTop: 8 }}>
                  <Btn size="sm" variant={activeE2e ? 'quiet' : 'primary'} onClick={() => void toggleE2e()}>
                    {activeE2e ? '关闭本群端到端加密' : '开启本群端到端加密'}
                  </Btn>
                </div>
              ) : null}
              {active.type === 'group' && !activeOrganizationGroup ? (
                <p>
                  已注册密钥：
                  {(active.memberIds || []).filter((uid) => data.publicKeys?.[uid]).length} /
                  {(active.memberIds || []).filter((uid) => uid !== 'bot').length} 名成员
                </p>
              ) : null}
            </div>
            {active.type !== 'direct' ? (
            <div>
              <div className="between" style={{ marginBottom: 8 }}>
                <span className="eyebrow">MEMBERS / {active.memberCount || 0}</span>
                <span className="mono" style={{ fontSize: 11, color: 'var(--faint)' }}>
                  {filteredMembers.length} 显示
                </span>
              </div>
              {activeOrganizationGroup ? (
                <p className="mono" style={{ fontSize: 11, color: 'var(--faint)', marginBottom: 8, lineHeight: 1.6 }}>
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
                  <p className="muted" style={{ fontSize: 12, padding: '10px 2px' }}>没有匹配的成员</p>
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
                      {active.adminIds?.includes(user.id) && user.id !== active.ownerId ? <Tag tone="ink">管理员</Tag> : null}
                    </div>
                  ))
                )}
              </div>
              {active.type === 'group' && canManageActiveGroup ? (
                <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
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
                  <Btn
                    size="sm"
                    icon={<Pencil size={12} />}
                    onClick={() => {
                      setManageName(active.name);
                      setManageAnnouncement(active.announcement || '');
                      setGroupManageOpen(true);
                    }}
                  >
                    群管理
                  </Btn>
                </div>
              ) : null}
            </div>
            ) : null}
          </div>
        ) : null}
      </Drawer>

      <Modal
        open={groupManageOpen}
        onClose={() => setGroupManageOpen(false)}
        title="群管理"
        subtitle={active ? `管理「${displayName(active.name)}」的群资料与成员` : ''}
        width={560}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setGroupManageOpen(false)}>关闭</Btn>
            <Btn variant="primary" disabled={manageBusy} onClick={() => void saveGroupInfo()}>
              {manageBusy ? '保存中…' : '保存群资料'}
            </Btn>
          </>
        }
      >
        {active ? (
          <div className="group-manage">
            <div className="group-avatar-row">
              <span className="group-avatar-preview">
                <Avatar name={groupLabel(active.name, active.type)} id={active.id} size={54} square />
              </span>
              <div className="grow">
                <strong>群头像</strong>
                <span>建议使用正方形图片，保存后所有成员同步更新</span>
                <div className="row" style={{ gap: 8, marginTop: 8 }}>
                  <Btn size="sm" icon={<ImageIcon size={13} />} onClick={() => groupAvatarRef.current?.click()}>更换群头像</Btn>
                  {active.avatarUrl ? (
                    <Btn
                      size="sm"
                      variant="quiet"
                      onClick={async () => {
                        try {
                          await api.patch(`/api/conversations/${active.id}`, { avatarUrl: '' });
                          await refresh();
                          toast('群头像已移除', undefined, 'success');
                        } catch (error: any) {
                          toast('操作失败', error.message, 'danger');
                        }
                      }}
                    >
                      移除
                    </Btn>
                  ) : null}
                </div>
                <input
                  ref={groupAvatarRef}
                  type="file"
                  accept="image/*"
                  hidden
                  onChange={(event) => {
                    const file = event.target.files?.[0];
                    if (file) uploadGroupAvatar(file);
                    event.target.value = '';
                  }}
                />
              </div>
            </div>
            <Field label="群名称" required>
              <Input value={manageName} maxLength={60} onChange={(event) => setManageName(event.target.value)} placeholder="群名称（1-60 个字符）" />
            </Field>
            <Field label="群公告" hint={`${manageAnnouncement.length}/1000`}>
              <textarea
                className="textarea"
                rows={3}
                maxLength={1000}
                value={manageAnnouncement}
                onChange={(event) => setManageAnnouncement(event.target.value)}
                placeholder="填写群公告，所有成员进入会话时可看到"
              />
            </Field>
            <div className="manage-member-list">
              <span className="eyebrow">MEMBERS / {memberUsers.length}</span>
              {memberUsers.map((user) => {
                const isOwner = user.id === active.ownerId;
                const isAdmin = Boolean(active.adminIds?.includes(user.id));
                const canAssignAdmin = isOwner || me.role === 'admin' || me.role === 'exec';
                const canKick = !isOwner && user.id !== me.id && canManageActiveGroup;
                return (
                  <div key={user.id} className="member-row">
                    <Avatar name={user.name} id={user.id} size={28} online={user.online} />
                    <div className="grow">
                      <strong>{displayName(user.name)}</strong>
                      <span>{user.title}</span>
                    </div>
                    {isOwner ? <Tag tone="acid"><Crown size={9} /> 群主</Tag> : null}
                    {!isOwner && isAdmin ? <Tag tone="ink">管理员</Tag> : null}
                    {!isOwner && canAssignAdmin ? (
                      <Btn size="sm" variant="quiet" onClick={() => void toggleGroupAdmin(user.id)}>
                        {isAdmin ? '取消管理员' : '设为管理员'}
                      </Btn>
                    ) : null}
                    {canKick ? (
                      <Btn size="sm" variant="quiet" icon={<UserMinus size={12} />} onClick={() => kickGroupMember(user)}>
                        移出
                      </Btn>
                    ) : null}
                  </div>
                );
              })}
            </div>
            {active.ownerId === me.id || me.role === 'admin' || me.role === 'exec' ? (
              <div className="manage-danger-zone">
                <div>
                  <strong>解散群聊</strong>
                  <span>解散后所有成员无法再访问该群，群消息与群文件会被清除。</span>
                </div>
                <Btn size="sm" variant="danger" icon={<Trash2 size={12} />} onClick={dissolveGroup}>解散群聊</Btn>
              </div>
            ) : null}
          </div>
        ) : null}
      </Modal>

      <Modal
        open={fullInputOpen}
        onClose={() => setFullInputOpen(false)}
        title="全屏输入"
        subtitle={active ? `发送到「${displayName(active.name)}」` : ''}
        width={820}
        footer={
          <>
            <Btn variant="quiet" onClick={() => setFullInputOpen(false)}>取消</Btn>
            <Btn
              variant="primary"
              disabled={!draft.trim() || sending}
              onClick={async () => {
                await send();
                setFullInputOpen(false);
              }}
            >
              {sending ? '发送中…' : '发送'}
            </Btn>
          </>
        }
      >
        <textarea
          className="fullscreen-input"
          autoFocus
          value={draft}
          onChange={(event) => setDraft(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
              event.preventDefault();
              void send().then(() => setFullInputOpen(false));
            }
          }}
          placeholder="支持多行长文本输入，Ctrl/⌘ + Enter 发送"
        />
        <div className="between" style={{ marginTop: 8 }}>
          <span className="muted" style={{ fontSize: 12 }}>支持粘贴长文本、换行与 @ 提及（自动识别）</span>
          <span className="mono" style={{ fontSize: 11, color: draft.length > 5000 ? 'var(--danger)' : 'var(--faint)' }}>{draft.length} / 5000</span>
        </div>
      </Modal>

      <Modal
        open={Boolean(chatRecord)}
        onClose={() => setChatRecord(null)}
        title={chatRecord?.title || '聊天记录'}
        subtitle={chatRecord?.desc}
        width={560}
        footer={<Btn variant="primary" onClick={() => setChatRecord(null)}>关闭</Btn>}
      >
        <div className="chat-record-list">
          {(chatRecord?.records || []).length === 0 ? (
            <p className="muted pad">暂无聊天记录内容</p>
          ) : null}
          {(chatRecord?.records || []).map((record, index) => {
            const sender = users.find((u) => u.id === record.senderId || u.name === record.senderName);
            const content = String(record.content || record.text || record.meta?.desc || '').replace(/^【DING】/, '');
            return (
              <div key={record.id || index} className="chat-record-item">
                <div className="chat-record-head">
                  <Avatar name={record.senderName || sender?.name || '成员'} id={record.senderId || sender?.id} size={24} />
                  <strong>{record.senderName || sender?.name || '成员'}</strong>
                  <span className="mono">{record.createdAt ? formatDateTime(record.createdAt) : ''}</span>
                </div>
                <p>{record.type === 'card' && record.meta?.cardType === 'missed_call' ? `[未接来电] ${String(record.meta?.mode || record.meta?.callMode || 'audio') === 'video' ? '视频' : '语音'}通话 · ${record.meta?.reason === 'offline' ? '对方离线' : '无人接听'}` : content}</p>
              </div>
            );
          })}
        </div>
      </Modal>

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
        <p style={{ fontSize: 14, lineHeight: 1.8 }}>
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
            <p className="muted" style={{ fontSize: 13, padding: 12 }}>没有可添加的成员</p>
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
        <p className="muted" style={{ fontSize: 13, lineHeight: 1.7 }}>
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
        <p className="muted" style={{ fontSize: 12 }}>
          已选择 {members.length} 人。端到端加密默认关闭，创建后可在会话「更多」中按会话开启。
        </p>
      </Modal>

      <Modal
        open={Boolean(forwardMsg) || forwardMode === 'merged'}
        onClose={() => { setForwardMsg(null); setForwardMode('single'); }}
        title={forwardMode === 'merged' ? `合并转发（${selectedIds.length} 条）` : '转发消息'}
        subtitle={forwardMode === 'merged' ? '将选中的消息合并为一条聊天记录发送' : '选择要发送到的会话'}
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
            <p className="muted" style={{ fontSize: 13, padding: 12 }}>没有匹配的会话</p>
          ) : null}
          {conversations
            .filter((conv) => conv.id !== active?.id && (!forwardQuery.trim() || conv.name.includes(forwardQuery.trim())))
            .map((conv) => {
              const view = convView(conv);
              return (
                <button key={conv.id} className="member-row" style={{ width: '100%', border: 0, background: 'transparent', padding: '10px 12px', textAlign: 'left' }} onClick={() => forwardTo(conv)}>
                  <Avatar name={view.avatarName} id={view.avatarId} size={34} square={view.square} />
                  <div className="grow">
                    <strong>{view.name}</strong>
                    <span>{conv.type === 'direct' ? '单聊' : `${conv.memberCount} 人`}</span>
                  </div>
                  <Forward size={13} color="var(--faint)" />
                </button>
              );
            })}
        </div>
      </Modal>

      {viewer ? (
        <ImageViewer images={viewer.images} index={viewer.index} onClose={() => setViewer(null)} />
      ) : null}

      {contextMenu ? (
        <div
          className="chat-context-menu"
          style={{ left: Math.max(8, Math.min(contextMenu.x, window.innerWidth - 190)), top: Math.max(8, Math.min(contextMenu.y, window.innerHeight - 320)) }}
          onClick={(event) => event.stopPropagation()}
        >
          <button onClick={() => { setReplyTo(contextMenu.message); setContextMenu(null); }}>
            <Reply size={13} /> 引用回复
          </button>
          <button onClick={() => { void copyMessage(contextMenu.message); setContextMenu(null); }}>
            <Copy size={13} /> 复制文本
          </button>
          <button onClick={() => { setForwardMode('single'); setForwardMsg(contextMenu.message); setContextMenu(null); }}>
            <Forward size={13} /> 转发
          </button>
          <button onClick={() => { setSelectMode(true); setSelectedIds([contextMenu.message.id]); setContextMenu(null); }}>
            <ListChecks size={13} /> 多选
          </button>
          {contextMenu.message.type === 'text' ? (
            <button onClick={() => { void translateMessage(contextMenu.message); setContextMenu(null); }}>
              <Languages size={13} /> 翻译消息
            </button>
          ) : null}
          {contextMenu.message.type === 'voice' ? (
            <button onClick={() => { void transcribeMessage(contextMenu.message); setContextMenu(null); }}>
              <FileText size={13} /> 语音转文字
            </button>
          ) : null}
          <button onClick={() => { void toggleFavorite(contextMenu.message); setContextMenu(null); }}>
            <Star size={13} /> {contextMenu.message.favoritedBy?.includes(me.id) ? '取消收藏' : '收藏'}
          </button>
          {contextMenu.message.meta?.fileId && ['file', 'image', 'video', 'voice'].includes(contextMenu.message.type) ? (
            <button onClick={() => { void saveAttachmentToDrive(contextMenu.message); setContextMenu(null); }}>
              <FolderPlus size={13} /> 存入云盘
            </button>
          ) : null}
          {canRecall(contextMenu.message) ? (
            <button className="is-danger" onClick={() => { recall(contextMenu.message); setContextMenu(null); }}>
              <Trash2 size={13} /> 撤回消息
            </button>
          ) : null}
          {!contextMenu.message.id.startsWith('pending-') && !contextMenu.message.id.startsWith('local-') ? (
            <button className="is-danger" onClick={() => { deleteMessageForMe(contextMenu.message); setContextMenu(null); }}>
              <Trash2 size={13} /> 删除我的这条消息
            </button>
          ) : null}
        </div>
      ) : null}

      {convMenu ? (
        <div
          className="chat-context-menu"
          style={{ left: Math.max(8, Math.min(convMenu.x, window.innerWidth - 190)), top: Math.max(8, Math.min(convMenu.y, window.innerHeight - 260)) }}
          onClick={(event) => event.stopPropagation()}
        >
          <button onClick={() => { void pinConversation(convMenu.conv); setConvMenu(null); }}>
            <Pin size={13} /> {convMenu.conv.pinned?.includes(me.id) ? '取消置顶' : '置顶会话'}
          </button>
          <button onClick={() => { void muteConversation(convMenu.conv); setConvMenu(null); }}>
            {convMenu.conv.muted?.includes(me.id) ? <BellRing size={13} /> : <BellOff size={13} />}
            {convMenu.conv.muted?.includes(me.id) ? '关闭免打扰' : '消息免打扰'}
          </button>
          <button onClick={() => { clearConversationHistory(convMenu.conv); setConvMenu(null); }}>
            <Trash2 size={13} /> 删除我的聊天记录
          </button>
          {convMenu.conv.type === 'direct' || !(convMenu.conv.allHands || convMenu.conv.departmentId) ? (
            <button className="is-danger" onClick={() => { leaveConversationById(convMenu.conv); setConvMenu(null); }}>
              <LogOut size={13} /> 删除并退出会话
            </button>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}

function DingMessageCard({ text, mine }: { text: string; mine: boolean }) {
  const body = text.replace(/^【DING】/, '');
  return (
    <div className={`ding-msg-card${mine ? ' mine' : ''}`}>
      <div className="ding-msg-head">
        <span className="ding-msg-seal"><BellRing size={13} /></span>
        <div>
          <span className="ding-msg-kicker">WEPO · DING 强提醒</span>
          <strong>紧急提醒</strong>
        </div>
        <span className="ding-msg-badge">DING</span>
      </div>
      <p className="ding-msg-text">{body}</p>
      <span className="ding-msg-foot">请尽快确认并回复</span>
    </div>
  );
}

function MissedCallCard({
  meta,
  mine,
  senderName,
  onCall,
  onReply
}: {
  meta: Record<string, unknown>;
  mine: boolean;
  senderName: string;
  onCall: (mode: 'audio' | 'video') => void;
  onReply: () => void;
}) {
  const legacy = Boolean(meta.callMode || meta.status);
  const mode: 'audio' | 'video' = String(meta.mode || meta.callMode || 'audio') === 'video' ? 'video' : 'audio';
  const isVideo = mode === 'video';
  const reason = String(meta.reason || (legacy ? (meta.status === 'declined' ? 'declined' : meta.status === 'canceled' ? 'canceled' : 'timeout') : 'timeout'));
  const callerName = String(meta.callerName || senderName || '对方');
  const reasonLabel = reason === 'offline' ? '呼叫时你不在线' : reason === 'declined' ? '已拒绝' : reason === 'canceled' ? '已取消' : '无人接听';
  const legacyDesc = legacy && meta.desc ? String(meta.desc) : '';
  return (
    <div className={`missed-call-card${mine ? ' mine' : ''}`}>
      <div className="missed-call-head">
        <span className="missed-call-icon">{isVideo ? <Video size={16} /> : <Phone size={16} />}</span>
        <div className="grow">
          <strong>{mine ? '未接来电提醒已发送' : '未接来电'}</strong>
          <span>
            {mine
              ? `${isVideo ? '视频' : '语音'}通话未接通，已提醒对方回电或回复消息`
              : (legacyDesc || `${callerName} 的${isVideo ? '视频' : '语音'}通话（${reasonLabel}）`)}
          </span>
        </div>
      </div>
      {!mine ? (
        <div className="missed-call-actions">
          <button type="button" className="primary" onClick={() => onCall(mode)}>
            {isVideo ? <Video size={13} /> : <Phone size={13} />} 回电
          </button>
          <button type="button" onClick={onReply}><Reply size={13} /> 消息回复</button>
        </div>
      ) : null}
    </div>
  );
}

function ChatRecordCard({ meta, onOpen }: { meta: Record<string, unknown>; onOpen: () => void }) {
  const records = Array.isArray(meta?.records) ? meta.records : Array.isArray(meta?.messages) ? meta.messages : [];
  const lines = records.slice(0, 3).map((record: any) => String(record?.content || record?.text || record?.meta?.desc || '').replace(/^【DING】/, '')).filter(Boolean);
  return (
    <button type="button" className="chat-record-card" onClick={(event) => { event.stopPropagation(); onOpen(); }}>
      <div className="chat-record-card-head">
        <span className="chat-record-icon"><FileText size={15} /></span>
        <div className="grow">
          <strong>{String(meta?.title || '聊天记录')}</strong>
          <span>{String(meta?.desc || `${records.length} 条消息`)} · 点击查看</span>
        </div>
      </div>
      {lines.length > 0 ? (
        <div className="chat-record-preview">
          {lines.map((line, index) => <p key={index}>{line.slice(0, 46)}</p>)}
        </div>
      ) : null}
    </button>
  );
}

function MessageText({ text, highlight }: { text: string; highlight?: string }) {
  const parts = text.split(/(@[^\s@，。！？、]+)/g);
  const term = highlight?.trim();
  const render = (value: string, key: string | number) => {
    if (!term) return <span key={key}>{value}</span>;
    const escaped = term.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const pieces = value.split(new RegExp(`(${escaped})`, 'gi'));
    return (
      <span key={key}>
        {pieces.map((piece, index) =>
          piece.toLowerCase() === term.toLowerCase() ? (
            <mark key={index} className="chat-search-mark">{piece}</mark>
          ) : (
            <span key={index}>{piece}</span>
          )
        )}
      </span>
    );
  };
  return (
    <>
      {parts.map((part, index) =>
        part.startsWith('@') ? (
          <span key={index} className="mention">{part}</span>
        ) : (
          render(part, index)
        )
      )}
    </>
  );
}

type MarkdownBlock =
  | { type: 'heading'; level: number; text: string }
  | { type: 'p'; text: string }
  | { type: 'ul'; items: string[] }
  | { type: 'ol'; items: string[] }
  | { type: 'quote'; text: string }
  | { type: 'code'; lang: string; text: string }
  | { type: 'table'; header: string[]; rows: string[][] }
  | { type: 'hr' };

/** 部分模型会把 Markdown 折叠成单行输出（标题/分割线/列表都挤在一行），这里恢复结构换行。 */
function normalizeMarkdownSource(source: string): string {
  let text = String(source || '').replace(/\r\n?/g, '\n');
  // 强调标记跨行时合并为一行，避免模型在列表项内换行导致 ** 未闭合
  text = text
    .replace(/\*\*([\s\S]*?)\*\*/g, (_m, inner) => `**${String(inner).replace(/\s*\n+\s*/g, ' ')}**`)
    .replace(/__([\s\S]*?)__/g, (_m, inner) => `__${String(inner).replace(/\s*\n+\s*/g, ' ')}__`)
    .replace(/~~([\s\S]*?)~~/g, (_m, inner) => `~~${String(inner).replace(/\s*\n+\s*/g, ' ')}~~`);
  if (text.includes('\n')) return text;
  const hasMarkdown = /(?:^|\s)#{1,4}\s|\*\*[^*]+\*\*|~~[^~]+~~|\s---+\s/.test(text);
  if (!hasMarkdown) return text;
  let next = text
    .replace(/\s+(#{1,4})\s*/g, '\n$1 ')
    .replace(/\s+(-{3,})\s+/g, '\n---\n')
    .replace(/\s+(?=\d+[.)、]\s*\S)/g, '\n');
  if ((next.match(/\s[-*+•]\s+\S/g) || []).length >= 2) {
    next = next.replace(/\s+([-*+•])\s+(?=\S)/g, '\n$1 ');
  }
  return next;
}

function parseMarkdownBlocks(source: string): MarkdownBlock[] {
  const lines = normalizeMarkdownSource(source).split('\n');
  const blocks: MarkdownBlock[] = [];
  const ulPattern = /^\s*[-*+•]\s+(.*)$/;
  const olPattern = /^\s*(\d+)[.)、]\s*(.*)$/;
  const isBlockStart = (line: string) =>
    /^\s*$/.test(line) || /^```/.test(line.trim()) || /^#{1,4}\s*/.test(line) ||
    /^\s*([-*_])\s*(?:\1\s*){2,}$/.test(line) ||
    ulPattern.test(line) || olPattern.test(line) || /^>\s?/.test(line);
  let i = 0;
  while (i < lines.length) {
    const line = lines[i];
    if (/^```/.test(line.trim())) {
      const lang = line.trim().slice(3).trim();
      const code: string[] = [];
      i += 1;
      while (i < lines.length && !/^```/.test(lines[i].trim())) {
        code.push(lines[i]);
        i += 1;
      }
      if (i < lines.length) i += 1;
      blocks.push({ type: 'code', lang, text: code.join('\n') });
      continue;
    }
    if (/^\s*$/.test(line)) {
      i += 1;
      continue;
    }
    const heading = /^(#{1,4})\s*(.+)$/.exec(line);
    if (heading) {
      blocks.push({ type: 'heading', level: heading[1].length, text: heading[2].replace(/\s+#+\s*$/, '').trim() });
      i += 1;
      continue;
    }
    if (/^\s*([-*_])\s*(?:\1\s*){2,}$/.test(line)) {
      blocks.push({ type: 'hr' });
      i += 1;
      continue;
    }
    if (/^>\s?/.test(line)) {
      const quote: string[] = [];
      while (i < lines.length && /^>\s?/.test(lines[i])) {
        quote.push(lines[i].replace(/^>\s?/, ''));
        i += 1;
      }
      blocks.push({ type: 'quote', text: quote.join('\n') });
      continue;
    }
    if (
      line.includes('|') && i + 1 < lines.length &&
      /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$/.test(lines[i + 1])
    ) {
      const splitRow = (row: string) => row.trim().replace(/^\|/, '').replace(/\|$/, '').split('|').map((cell) => cell.trim());
      const header = splitRow(line);
      i += 2;
      const rows: string[][] = [];
      while (i < lines.length && lines[i].includes('|') && !/^\s*$/.test(lines[i])) {
        rows.push(splitRow(lines[i]));
        i += 1;
      }
      blocks.push({ type: 'table', header, rows });
      continue;
    }
    const ul = ulPattern.exec(line);
    if (ul) {
      const items: string[] = [];
      while (i < lines.length) {
        const match = ulPattern.exec(lines[i]);
        if (match) {
          items.push(match[1]);
          i += 1;
        } else if (items.length > 0 && !isBlockStart(lines[i])) {
          items[items.length - 1] += ' ' + lines[i].trim();
          i += 1;
        } else {
          break;
        }
      }
      blocks.push({ type: 'ul', items });
      continue;
    }
    const ol = olPattern.exec(line);
    if (ol) {
      const items: string[] = [];
      while (i < lines.length) {
        const match = olPattern.exec(lines[i]);
        if (match) {
          items.push(match[2]);
          i += 1;
        } else if (items.length > 0 && !isBlockStart(lines[i])) {
          items[items.length - 1] += ' ' + lines[i].trim();
          i += 1;
        } else {
          break;
        }
      }
      blocks.push({ type: 'ol', items });
      continue;
    }
    const para: string[] = [line.trim()];
    i += 1;
    while (i < lines.length && !isBlockStart(lines[i]) && !(lines[i].includes('|') && i + 1 < lines.length && /^\s*\|?\s*:?-{2,}:?/.test(lines[i + 1]))) {
      para.push(lines[i].trim());
      i += 1;
    }
    blocks.push({ type: 'p', text: para.join(' ') });
  }
  return blocks;
}

function renderHighlightedPlain(text: string, key: string, highlight?: string): ReactNode {
  const term = highlight?.trim();
  if (!term) return <span key={key}>{text}</span>;
  const escaped = term.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const pieces = text.split(new RegExp(`(${escaped})`, 'gi'));
  return (
    <span key={key}>
      {pieces.map((piece, index) =>
        piece.toLowerCase() === term.toLowerCase() ? (
          <mark key={index} className="chat-search-mark">{piece}</mark>
        ) : (
          <span key={index}>{piece}</span>
        )
      )}
    </span>
  );
}

function renderInlineMarkdown(text: string, keyPrefix: string, highlight?: string): ReactNode {
  const pattern = /(`[^`\n]+`|\*\*[^*\n]+\*\*|__[^_\n]+__|~~[^~\n]+~~|\*[^*\n]+\*|_[^_\n]+_|\[[^\]\n]+\]\((?:https?:\/\/|mailto:)[^)\s]+\))/g;
  const parts = text.split(pattern).filter((part) => part !== '');
  return parts.map((part, index) => {
    const key = `${keyPrefix}-${index}`;
    if (part.startsWith('`') && part.endsWith('`') && part.length >= 2) {
      return <code key={key} className="md-inline-code">{part.slice(1, -1)}</code>;
    }
    if ((part.startsWith('**') && part.endsWith('**') && part.length >= 4) || (part.startsWith('__') && part.endsWith('__') && part.length >= 4)) {
      return <strong key={key}>{renderInlineMarkdown(part.slice(2, -2), `${key}-b`, highlight)}</strong>;
    }
    if (part.startsWith('~~') && part.endsWith('~~') && part.length >= 4) {
      return <del key={key} className="md-del">{part.slice(2, -2)}</del>;
    }
    if ((part.startsWith('*') && part.endsWith('*') && part.length >= 3) || (part.startsWith('_') && part.endsWith('_') && part.length >= 3)) {
      return <em key={key}>{part.slice(1, -1)}</em>;
    }
    const link = /^\[([^\]]+)\]\(([^)]+)\)$/.exec(part);
    if (link) {
      return (
        <a key={key} href={link[2]} target="_blank" rel="noreferrer" className="md-link">
          {link[1]}
        </a>
      );
    }
    return renderHighlightedPlain(part, key, highlight);
  });
}

/** AI 回复 Markdown 渲染：标题、加粗/斜体、行内代码、代码块、列表、引用、表格、链接、分割线。 */
function MarkdownText({ text, highlight }: { text: string; highlight?: string }) {
  const blocks = useMemo(() => parseMarkdownBlocks(text), [text]);
  if (!blocks.length) return null;
  return (
    <div className="md-body">
      {blocks.map((block, index) => {
        const key = `md-${index}`;
        if (block.type === 'heading') {
          const HeadingTag = (`h${Math.min(4, Math.max(1, block.level + 1))}`) as 'h2' | 'h3' | 'h4' | 'h5';
          return <HeadingTag key={key} className={`md-heading md-h${block.level}`}>{renderInlineMarkdown(block.text, key, highlight)}</HeadingTag>;
        }
        if (block.type === 'hr') return <hr key={key} className="md-hr" />;
        if (block.type === 'code') {
          return (
            <div key={key} className="md-code-block">
              {block.lang ? <span className="md-code-lang">{block.lang}</span> : null}
              <pre><code>{block.text}</code></pre>
            </div>
          );
        }
        if (block.type === 'quote') {
          return (
            <blockquote key={key} className="md-quote">
              <p>{renderInlineMarkdown(block.text.replace(/\n+/g, ' '), key, highlight)}</p>
            </blockquote>
          );
        }
        if (block.type === 'ul' || block.type === 'ol') {
          const ListTag = block.type === 'ul' ? 'ul' : 'ol';
          return (
            <ListTag key={key} className={`md-list md-${block.type}`}>
              {block.items.map((item, ii) => (
                <li key={ii}>{renderInlineMarkdown(item, `${key}-${ii}`, highlight)}</li>
              ))}
            </ListTag>
          );
        }
        if (block.type === 'table') {
          return (
            <div key={key} className="md-table-wrap">
              <table className="md-table">
                <thead>
                  <tr>
                    {block.header.map((cell, ci) => (
                      <th key={ci}>{renderInlineMarkdown(cell, `${key}-h-${ci}`, highlight)}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {block.rows.map((row, ri) => (
                    <tr key={ri}>
                      {row.map((cell, ci) => (
                        <td key={ci}>{renderInlineMarkdown(cell, `${key}-${ri}-${ci}`, highlight)}</td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          );
        }
        return <p key={key} className="md-p">{renderInlineMarkdown(block.text, key, highlight)}</p>;
      })}
    </div>
  );
}
