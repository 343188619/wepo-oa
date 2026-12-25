import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, clearToken, connectSocket, getToken, loadBootstrap, loginRequest, loginSmsRequest, setToken } from './api';
import type { SocketEvent } from './api';
import {
  applyDecodedIdentity,
  autoBackupPassphrase,
  createAutoBackup,
  createIdentityBackup,
  decodeIdentityBackup,
  ensureIdentity,
  getDeviceId,
  hasIdentity,
  isIdentityBackupValid
} from './crypto';
import type { DecodedIdentityBackup, IdentityBackupBlob } from './crypto';
import type { Bootstrap, HotConfig, Notification, User } from './types';
import { playDingSpeech, playMessageSound, showBrowserNotification } from './sound';
import { desktop } from './desktop';
import { applyLanguage } from './i18n';

/** 独立悬浮助手窗口为被动客户端：仅同步数据与 AI 流式输出，不重复播放声音、弹窗或系统通知。 */
const ASSISTANT_WINDOW = typeof window !== 'undefined' && (window.location.pathname || '').indexOf('/desktop-assistant') === 0;

type ToastKind = 'default' | 'success' | 'danger';
export interface ToastAction {
  label: string;
  onClick: () => void | Promise<void>;
}
interface Toast {
  id: number;
  title: string;
  body?: string;
  kind: ToastKind;
  action?: ToastAction;
  duration?: number;
}
export interface ConfirmOptions {
  title: string;
  message: ReactNode;
  confirmText?: string;
  cancelText?: string;
  danger?: boolean;
  onConfirm: () => void | Promise<void>;
}
interface ConfirmState extends ConfirmOptions {
  busy: boolean;
  error?: string;
}

interface TypingState {
  conversationId: string;
  name: string;
  userId?: string;
  at: number;
}

export interface DingAlert {
  id: string;
  title: string;
  body: string;
  senderName?: string;
  senderTitle?: string;
  deptName?: string;
  link?: string;
  at: number;
}

export interface AccountStatus {
  status: string;
  freezeReason?: string | null;
  frozenAt?: string | null;
  frozenUntil?: string | null;
  freezeDept?: string | null;
}

export interface UpdateInfo {
  versionCode?: number;
  versionName?: string;
  notes?: string;
  force?: boolean;
  apkUrl?: string;
  publishedAt?: string;
}

export type Lang = 'zh' | 'en';

interface AppContextValue {
  data: Bootstrap | null;
  me: User | null;
  token: string | null;
  ready: boolean;
  loading: boolean;
  theme: 'light' | 'dark';
  themeMode: 'system' | 'light' | 'dark';
  lang: Lang;
  wsState: string;
  typing: TypingState | null;
  /** AI 会话流式输出中的临时文本：conversationId → 当前累计内容（最终 message:new 到达后清除）。 */
  aiStreams: Record<string, string>;
  toasts: Toast[];
  dingAlerts: DingAlert[];
  accountStatus: AccountStatus | null;
  appConfig: HotConfig | null;
  updateInfo: UpdateInfo | null;
  login: (username: string, password: string) => Promise<void>;
  loginSms: (phone: string, code: string) => Promise<void>;
  logout: () => Promise<void>;
  refresh: () => Promise<void>;
  clearUnread: (conversationId: string) => void;
  toast: (title: string, body?: string, kind?: ToastKind, action?: ToastAction, duration?: number) => number;
  dismissToast: (id: number) => void;
  confirm: (options: ConfirmOptions) => void;
  confirmState: ConfirmState | null;
  closeConfirm: () => void;
  runConfirm: () => Promise<void>;
  toggleTheme: () => void;
  setThemeMode: (mode: 'system' | 'light' | 'dark') => void;
  setLang: (lang: Lang) => void;
  followSystem: boolean;
  setFollowSystem: (value: boolean) => void;
  updateSettings: (payload: Record<string, unknown>) => Promise<void>;
  dismissDingAlert: (id: string) => void;
  dismissUpdate: () => void;
  refreshAppConfig: () => Promise<void>;
  markNotificationRead: (notification: Notification) => Promise<void>;
  sendWs: (payload: Record<string, unknown>) => void;
  onWsEvent: (handler: (event: SocketEvent) => void) => () => void;
}

const AppContext = createContext<AppContextValue | null>(null);

let toastSeq = 1;

const systemPrefersDark = () =>
  typeof window !== 'undefined' && window.matchMedia('(prefers-color-scheme: dark)').matches;

export function AppProvider({ children }: { children: ReactNode }) {
  const [data, setData] = useState<Bootstrap | null>(null);
  const [token, setTokenState] = useState<string | null>(getToken());
  const [ready, setReady] = useState(false);
  const [loading, setLoading] = useState(false);
  const [toasts, setToasts] = useState<Toast[]>([]);
  const [confirmState, setConfirmState] = useState<ConfirmState | null>(null);
  const confirmActionRef = useRef<(() => void | Promise<void>) | null>(null);
  const [typing, setTyping] = useState<TypingState | null>(null);
  const [aiStreams, setAiStreams] = useState<Record<string, string>>({});
  const [wsState, setWsState] = useState('offline');
  const [dingAlerts, setDingAlerts] = useState<DingAlert[]>([]);
  const [accountStatus, setAccountStatus] = useState<AccountStatus | null>(null);
  const [appConfig, setAppConfig] = useState<HotConfig | null>(null);
  const [updateInfo, setUpdateInfo] = useState<UpdateInfo | null>(null);
  const [themeMode, setThemeModeState] = useState<'system' | 'light' | 'dark'>(() => {
    const stored = localStorage.getItem('wepo.themeMode');
    if (stored === 'system' || stored === 'light' || stored === 'dark') return stored;
    if (localStorage.getItem('wepo.followSystem') === '1') return 'system';
    return localStorage.getItem('wepo.theme') === 'dark' ? 'dark' : 'light';
  });
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    const stored = localStorage.getItem('wepo.themeMode') || localStorage.getItem('wepo.theme');
    if (localStorage.getItem('wepo.themeMode') === 'system') return systemPrefersDark() ? 'dark' : 'light';
    if (localStorage.getItem('wepo.followSystem') === '1') return systemPrefersDark() ? 'dark' : 'light';
    return stored === 'dark' ? 'dark' : 'light';
  });
  const [lang, setLangState] = useState<Lang>(() => {
    const stored = localStorage.getItem('wepo.lang');
    return stored === 'en' ? 'en' : 'zh';
  });
  const navigate = useNavigate();
  const socketRef = useRef<ReturnType<typeof connectSocket> | null>(null);
  const wsListenersRef = useRef(new Set<(event: SocketEvent) => void>());
  const dataRef = useRef<Bootstrap | null>(null);
  dataRef.current = data;
  const lastDingAtRef = useRef<Record<string, number>>({});
  /** 本机密钥登记失败时的重试次数：上限收敛，避免 4 秒一次的刷新风暴。 */
  const identityRegisterAttemptsRef = useRef(0);
  /** 已拉取各端身份备份并归档旧密钥的用户；同一会话只做一次，避免重复请求。 */
  const backupSyncedRef = useRef<string | null>(null);
  /** 本次登录输入的密码（仅内存），用于解密旧版密码保护备份；退出即清空。 */
  const loginPasswordRef = useRef<string | null>(null);

  /**
   * 拉取服务端全部身份备份（shared 跨端自动备份 / android / web）并复位：
   * - 本机没有身份时为当前主身份（换机、重装、重登优先恢复同一身份，旧消息可解）；
   * - 本机已有身份时把其它历史身份归档，旧设备/旧版本加密的消息也能逐个候选密钥解密。
   */
  const pullBackupsAndArchive = useCallback(async (uid: string, password?: string | null) => {
    const passwords = [autoBackupPassphrase(uid), ...(password ? [password] : [])].filter(Boolean) as string[];
    const decodedList: DecodedIdentityBackup[] = [];
    const seen = new Set<string>();
    for (const platform of ['shared', 'android', 'web']) {
      try {
        const res = await api.get<{ backup: IdentityBackupBlob | null; history?: IdentityBackupBlob[] }>(
          `/api/e2e/backup?platform=${platform}`
        );
        const blobs = [...(res.backup ? [res.backup] : []), ...(res.history || [])];
        for (const blob of blobs) {
          for (const pwd of passwords) {
            const data = await decodeIdentityBackup(pwd, blob);
            if (data && (!data.userId || data.userId === uid)) {
              const sig = `${data.publicKey.crv}:${data.publicKey.x}:${data.publicKey.y}`;
              if (!seen.has(sig)) {
                seen.add(sig);
                decodedList.push(data);
              }
              break;
            }
          }
        }
      } catch {
        /* 单个槽读取失败不影响其它槽 */
      }
    }
    let primaryReady = hasIdentity(uid);
    for (const data of decodedList) {
      if (!primaryReady) {
        if (applyDecodedIdentity(uid, data, true)) primaryReady = true;
      } else {
        applyDecodedIdentity(uid, data, false);
      }
    }
    return primaryReady;
  }, []);

  /** 保证当前身份自动备份到 shared 槽（无需密码）；安卓与网页版共用，供换机/重装/跨端登录恢复。 */
  const ensureSharedAutoBackup = useCallback(async (uid: string, publicKey: JsonWebKey) => {
    const sig = `${publicKey.crv}:${publicKey.x}:${publicKey.y}`;
    const markerKey = `wepo.e2e.sharedBackup.${uid}`;
    try {
      if (localStorage.getItem(markerKey) === sig) return;
    } catch {
      /* ignore */
    }
    try {
      const res = await api.get<{ backup: IdentityBackupBlob | null }>('/api/e2e/backup?platform=shared');
      if (res.backup) {
        const data = await decodeIdentityBackup(autoBackupPassphrase(uid), res.backup);
        if (data && data.publicKey.x === publicKey.x && data.publicKey.y === publicKey.y) {
          try {
            localStorage.setItem(markerKey, sig);
          } catch {
            /* ignore */
          }
          return;
        }
      }
    } catch {
      /* 继续尝试上传 */
    }
    const blob = await createAutoBackup(uid);
    if (!blob) return;
    try {
      await api.put('/api/e2e/backup', { platform: 'shared', backup: blob });
      try {
        localStorage.setItem(markerKey, sig);
      } catch {
        /* ignore */
      }
    } catch {
      /* 网络失败下次再试 */
    }
  }, []);

  const dismissToast = useCallback((id: number) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const toast = useCallback((
    title: string,
    body?: string,
    kind: ToastKind = 'default',
    action?: ToastAction,
    duration = action ? 7000 : 4200
  ) => {
    const id = toastSeq++;
    setToasts((prev) => [...prev.slice(-3), { id, title, body, kind, action, duration }]);
    window.setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), duration);
    return id;
  }, []);

  const closeConfirm = useCallback(() => {
    setConfirmState((prev) => (prev?.busy ? prev : null));
    if (!confirmState?.busy) confirmActionRef.current = null;
  }, [confirmState?.busy]);

  const confirm = useCallback((options: ConfirmOptions) => {
    confirmActionRef.current = options.onConfirm;
    setConfirmState({ ...options, busy: false });
  }, []);

  const runConfirm = useCallback(async () => {
    const action = confirmActionRef.current;
    if (!action) return;
    setConfirmState((prev) => (prev ? { ...prev, busy: true, error: undefined } : prev));
    try {
      await action();
      confirmActionRef.current = null;
      setConfirmState(null);
    } catch (error: any) {
      setConfirmState((prev) => prev ? { ...prev, busy: false, error: error?.message || '操作失败，请重试' } : prev);
    }
  }, []);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('wepo.theme', theme);
  }, [theme]);

  useEffect(() => {
    document.documentElement.dataset.reduceMotion = data?.me?.settings?.reduceMotion ? '1' : '0';
  }, [data?.me?.settings]);

  useEffect(() => {
    localStorage.setItem('wepo.lang', lang);
    applyLanguage(lang);
  }, [lang]);

  const setThemeMode = useCallback((mode: 'system' | 'light' | 'dark') => {
    setThemeModeState(mode);
    localStorage.setItem('wepo.themeMode', mode);
    localStorage.setItem('wepo.followSystem', mode === 'system' ? '1' : '0');
    if (mode === 'system') {
      setTheme(systemPrefersDark() ? 'dark' : 'light');
    } else {
      setTheme(mode);
    }
  }, []);

  useEffect(() => {
    document.documentElement.dataset.themeMode = themeMode;
  }, [themeMode]);

  useEffect(() => {
    if (themeMode !== 'system') return;
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => setTheme(media.matches ? 'dark' : 'light');
    apply();
    media.addEventListener('change', apply);
    return () => media.removeEventListener('change', apply);
  }, [themeMode]);

  const toggleTheme = useCallback(() => {
    setThemeMode(theme === 'light' ? 'dark' : 'light');
  }, [theme, setThemeMode]);

  const followSystem = themeMode === 'system';
  const setFollowSystem = useCallback((value: boolean) => {
    setThemeMode(value ? 'system' : theme);
  }, [setThemeMode, theme]);

  const setLang = useCallback((next: Lang) => {
    setLangState(next);
    api.patch('/api/me', { settings: { language: next } }).catch(() => undefined);
  }, []);

  const sendWs = useCallback((payload: Record<string, unknown>) => {
    socketRef.current?.send(payload);
  }, []);

  const onWsEvent = useCallback((handler: (event: SocketEvent) => void) => {
    wsListenersRef.current.add(handler);
    return () => {
      wsListenersRef.current.delete(handler);
    };
  }, []);

  const refresh = useCallback(async () => {
    const next = await loadBootstrap();
    // 拉取期间可能刚收到/刚发出 WebSocket 消息：bootstrap 快照若比 WS 慢半拍，
    // 直接整体替换会让气泡出现后瞬间消失。这里统一做增量合并，快照里没有的本地消息一律保留。
    setData((prev) => {
      if (!prev) return next;
      const convIds = new Set(next.conversations.map((c) => c.id));
      const prevMessages = (prev.messages || []).filter((m) => convIds.has(m.conversationId));
      if (prevMessages.length === 0) return next;
      const nextIds = new Set(next.messages.map((m) => m.id));
      const nextClientIds = new Set(
        next.messages
          .map((m) => (typeof m.meta?.clientId === 'string' ? String(m.meta?.clientId) : ''))
          .filter((cid) => cid.length > 0)
      );
      const prevById = new Map(prevMessages.map((m) => [m.id, m]));
      const mergedNext = next.messages.map((m) => {
        const old = prevById.get(m.id);
        if (!old) return m;
        const readBy = Array.from(new Set([...(old.readBy || []), ...(m.readBy || [])]));
        const readCount = Math.max(old.readCount || 0, m.readCount || 0);
        const recipientCount = Math.max(old.recipientCount || 0, m.recipientCount || 0);
        return {
          ...m,
          readBy,
          readCount,
          recipientCount,
          isRead: m.isRead || old.isRead || (recipientCount > 0 && readCount >= recipientCount)
        };
      });
      const keep = prevMessages.filter((m) => {
        if (nextIds.has(m.id)) return false;
        const cid = typeof m.meta?.clientId === 'string' ? String(m.meta?.clientId) : '';
        return !(cid && nextClientIds.has(cid));
      });
      return { ...next, messages: keep.length > 0 ? [...mergedNext, ...keep] : mergedNext };
    });
  }, []);

  const updateSettings = useCallback(async (payload: Record<string, unknown>) => {
    await api.patch('/api/me', { settings: payload });
    await refresh();
  }, [refresh]);

  const refreshAppConfig = useCallback(async () => {
    try {
      const result = await api.get<{ config: HotConfig }>('/api/app/config');
      setAppConfig(result.config || null);
    } catch {
      /* 运营配置获取失败不阻塞主流程 */
    }
  }, []);

  const clearUnread = useCallback((conversationId: string) => {
    setData((prev) => {
      if (!prev) return prev;
      const counts = { ...(prev.unreadCounts || {}), [conversationId]: 0 };
      return { ...prev, unreadCounts: counts };
    });
  }, []);

  const triggerDing = useCallback((alert: DingAlert) => {
    const dedupeKey = `${alert.link || ''}|${alert.body || ''}`;
    const last = lastDingAtRef.current[dedupeKey] || 0;
    if (Date.now() - last < 5000) return;
    lastDingAtRef.current[dedupeKey] = Date.now();
    setDingAlerts((prev) => [...prev.filter((item) => item.id !== alert.id), alert]);
    if (ASSISTANT_WINDOW) return;
    const settings = dataRef.current?.me?.settings || {};
    if (settings.dingSound !== false) {
      if (settings.dingTts !== false) {
        const speakText = `${alert.deptName || ''}${alert.senderTitle || ''}${alert.senderName || ''}，${alert.body || alert.title}`.replace(/\s+/g, '');
        void playDingSpeech(speakText);
      } else {
        playMessageSound();
      }
    }
    const desktopBridge = desktop();
    if (desktopBridge) {
      desktopBridge.notifyDing({
        title: alert.title,
        body: alert.body,
        senderName: [alert.deptName, alert.senderTitle, alert.senderName].filter(Boolean).join(' · ')
      });
    } else {
      showBrowserNotification(`DING · ${alert.title}`, alert.body, () => {
        if (alert.link) navigate(alert.link);
      });
    }
  }, [navigate]);

  useEffect(() => {
    // App 通话容器通过 URL 注入一次性登录态，避免 WebView 无本地会话时被踢回登录页
    const query = new URLSearchParams(window.location.search);
    const injected = query.get('token');
    if (injected) {
      setToken(injected);
      // 避免 token 留在地址栏、截图或浏览器历史中；保留通话房间参数。
      query.delete('token');
      const search = query.toString();
      window.history.replaceState(null, '', `${window.location.pathname}${search ? `?${search}` : ''}${window.location.hash}`);
    }
    const existing = injected || getToken();
    if (!existing) {
      setReady(true);
      return;
    }
    setLoading(true);
    loadBootstrap()
      .then((next) => {
        setData(next);
        setTokenState(existing);
      })
      .catch(() => {
        clearToken();
        setTokenState(null);
        setData(null);
      })
      .finally(() => {
        setLoading(false);
        setReady(true);
      });
  }, []);

  useEffect(() => {
    if (!data?.me) return;
    let cancelled = false;
    let retryTimer = 0;
    const syncIdentity = async () => {
      try {
        const uid = data.me.id;
        // 首次进入该账号：先拉取各端备份恢复/归档身份（含旧版密码备份），避免直接生成新身份导致旧消息解不开
        if (backupSyncedRef.current !== uid) {
          backupSyncedRef.current = uid;
          await pullBackupsAndArchive(uid, loginPasswordRef.current);
          if (cancelled) return;
        }
        const publicKey = await ensureIdentity(uid);
        if (cancelled) return;
        // 自动把当前身份写入 shared 跨端备份槽（失败不影响正常使用）
        void ensureSharedAutoBackup(uid, publicKey);
        const deviceId = getDeviceId();
        const registered = data.deviceKeys?.[uid]?.[deviceId];
        const sameKey =
          registered &&
          registered.x === publicKey.x &&
          registered.y === publicKey.y &&
          registered.crv === publicKey.crv;
        if (sameKey) {
          identityRegisterAttemptsRef.current = 0;
          return;
        }
        if (identityRegisterAttemptsRef.current >= 4) return;
        identityRegisterAttemptsRef.current += 1;
        try {
          await api.post('/api/keys', { publicKey, deviceId });
          if (!cancelled) await refresh();
        } catch {
          if (!cancelled && identityRegisterAttemptsRef.current < 4) {
            retryTimer = window.setTimeout(() => {
              if (!cancelled) void refresh().catch(() => undefined);
            }, 6000);
          }
        }
      } catch (error) {
        console.error('[wepo] 生成身份密钥失败', error);
        if (!cancelled && identityRegisterAttemptsRef.current < 4) {
          identityRegisterAttemptsRef.current += 1;
          retryTimer = window.setTimeout(() => {
            if (!cancelled) void refresh().catch(() => undefined);
          }, 8000);
        }
      }
    };
    void syncIdentity();
    return () => {
      cancelled = true;
      window.clearTimeout(retryTimer);
    };
  }, [data?.me?.id, data?.deviceKeys, refresh, pullBackupsAndArchive, ensureSharedAutoBackup]);

  // 同步账号冻结状态（刷新后也能立即得到提示，不必等待后续接口 403）。
  useEffect(() => {
    if (!data?.me) {
      setAccountStatus(null);
      return;
    }
    if (data.me.status === 'frozen') {
      setAccountStatus({
        status: 'frozen',
        freezeReason: data.me.freezeReason || null,
        frozenAt: data.me.frozenAt || null,
        frozenUntil: data.me.frozenUntil || null,
        freezeDept: data.me.freezeDept || null
      });
    } else {
      setAccountStatus((prev) => (prev ? null : prev));
    }
  }, [data?.me?.id, data?.me?.status, data?.me?.freezeReason, data?.me?.frozenUntil]);

  useEffect(() => {
    if (!data?.me) {
      setAppConfig(null);
      return;
    }
    void refreshAppConfig();
    const meLang = data.me.settings?.language;
    if (meLang === 'en' || meLang === 'zh') {
      setLangState(meLang);
      localStorage.setItem('wepo.lang', meLang);
    }
  }, [data?.me?.id, refreshAppConfig]);

  useEffect(() => {
    if (!token || !data) {
      socketRef.current?.close();
      socketRef.current = null;
      return;
    }
    socketRef.current?.close();
    // keys:update 广播可能同时来自多台设备/多次补信封，合并节流，避免每个事件都整份刷新 bootstrap
    const keysGate = { at: 0, timer: 0 };
    const connection = connectSocket(
      token,
      (event) => {
        if (event.type === 'keys:update') {
          if (Date.now() - keysGate.at < 10_000) return;
          keysGate.at = Date.now();
          window.clearTimeout(keysGate.timer);
          keysGate.timer = window.setTimeout(() => {
            void refresh().catch(() => undefined);
          }, 800);
          return;
        }
        wsListenersRef.current.forEach((handler) => {
          try {
            handler(event);
          } catch (error) {
            console.error('[wepo] WebSocket 监听器异常', error);
          }
        });
        // AI 会话流式输出：与安卓端一致，增量拼接临时回复，最终由 message:new 替换
        if (event.type === 'ai:stream_start' && event.conversationId) {
          setAiStreams((prev) => ({ ...prev, [event.conversationId]: '' }));
          return;
        }
        if (event.type === 'ai:stream_delta' && event.conversationId) {
          const delta = String(event.delta || '');
          if (!delta) return;
          setAiStreams((prev) => ({
            ...prev,
            [event.conversationId]: (prev[event.conversationId] || '') + delta
          }));
          return;
        }
        if (event.type === 'ai:stream_reset' && event.conversationId) {
          setAiStreams((prev) => ({ ...prev, [event.conversationId]: '' }));
          return;
        }
        if (event.type === 'ai:stream_end' && event.conversationId) {
          setAiStreams((prev) => {
            if (!(event.conversationId in prev)) return prev;
            const next = { ...prev };
            delete next[event.conversationId];
            return next;
          });
          return;
        }
        if (event.type === 'message:new') {
          const message = event.message;
          setData((prev) => {
            if (!prev) return prev;
            const conv = prev.conversations.find((c) => c.id === message.conversationId);
            const isAiConv = Boolean(conv && (conv.ai === true || (conv.memberIds || []).includes('bot')));
            const normalized = isAiConv && message.senderId === prev.me.id
              ? {
                  ...message,
                  recipientCount: 1,
                  readCount: Array.isArray(message.readBy) && message.readBy.includes('bot') ? 1 : 0,
                  isRead: Array.isArray(message.readBy) && message.readBy.includes('bot')
                }
              : message;
            const exists = prev.messages.some((m) => m.id === normalized.id);
            const unreadCounts = { ...(prev.unreadCounts || {}) };
            if (!exists && normalized.senderId !== prev.me.id) {
              unreadCounts[normalized.conversationId] = (unreadCounts[normalized.conversationId] || 0) + 1;
            }
            return {
              ...prev,
              messages: exists ? prev.messages : [...prev.messages, normalized],
              unreadCounts
            };
          });
          if (message.senderId !== data.me.id) {
            setTyping(null);
            const current = dataRef.current;
            const desktopClient = !ASSISTANT_WINDOW && Boolean(desktop());
            const shouldNotify = Boolean(current) && (desktopClient ? document.hidden || !document.hasFocus() : document.hidden);
            if (!ASSISTANT_WINDOW && current && shouldNotify) {
              const settings = current.me.settings || {};
              const conv = current.conversations.find((c) => c.id === message.conversationId);
              const muted = conv?.muted?.includes(current.me.id);
              const chinaHour = Number(new Intl.DateTimeFormat('en-US', { timeZone: 'Asia/Shanghai', hour: '2-digit', hour12: false }).format(new Date()));
              const dnd = settings.noticeDnd === true && (chinaHour >= 22 || chinaHour < 8);
              const isDing = Boolean(message.meta?.ding);
              const sender = current.users.find((u) => u.id === message.senderId);
              if (!muted && !dnd && settings.noticeMessage !== false && settings.noticeSound !== false && !isDing) {
                playMessageSound();
              }
              if (!muted && !dnd && settings.noticeMessage !== false && !isDing) {
                const preview = message.encrypted
                  ? '[加密消息]'
                  : message.type === 'text'
                    ? String(message.content || '').slice(0, 80)
                    : message.type === 'voice' ? '[语音]' : message.type === 'image' ? '[图片]' : message.type === 'file' ? `[文件] ${message.meta?.name || ''}` : '[消息]';
                showBrowserNotification(conv?.name || sender?.name || 'WEPO 新消息', `${sender?.name || ''}：${preview}`, () => {
                  navigate(`/chat/${message.conversationId}`);
                });
              }
            }
          }
          return;
        }
        if (event.type === 'message:recall') {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  messages: prev.messages.map((m) =>
                    m.id === event.messageId ? { ...m, recalled: true, content: '', meta: {} } : m
                  )
                }
              : prev
          );
          return;
        }
        if (event.type === 'message:burned') {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  messages: prev.messages.map((m) =>
                    m.id === event.messageId ? { ...m, burned: true, content: '' } : m
                  )
                }
              : prev
          );
          return;
        }
        if (event.type === 'conversation:read' && event.conversationId) {
          const ids: string[] = Array.isArray(event.messageIds) ? event.messageIds : [];
          const readerId = String(event.userId || '');
          if (!readerId || ids.length === 0) return;
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  messages: prev.messages.map((m) => {
                    if (!ids.includes(m.id)) return m;
                    const readBy = Array.isArray(m.readBy) ? m.readBy : [];
                    if (readBy.includes(readerId)) return m;
                    const readCount = (m.readCount || 0) + 1;
                    const recipientCount = m.recipientCount || 0;
                    return {
                      ...m,
                      readBy: [...readBy, readerId],
                      readCount,
                      isRead: m.isRead || (recipientCount > 0 && readCount >= recipientCount)
                    };
                  })
                }
              : prev
          );
          return;
        }
        if (event.type === 'conversation:e2e-pref' && event.conversationId) {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  conversations: prev.conversations.map((conv) =>
                    conv.id === event.conversationId ? { ...conv, e2eEnabledBy: event.e2eEnabledBy || [] } : conv
                  )
                }
              : prev
          );
          return;
        }
        if (event.type === 'conversation:watermark' && event.conversationId) {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  conversations: prev.conversations.map((conv) =>
                    conv.id === event.conversationId ? { ...conv, watermarkBy: event.watermarkBy || [] } : conv
                  )
                }
              : prev
          );
          return;
        }
        if (event.type === 'message:transcript') {
          setData((prev) => prev ? {
            ...prev,
            messages: prev.messages.map((m) => m.id === event.messageId ? { ...m, transcript: event.transcript } : m)
          } : prev);
          return;
        }
        if (event.type === 'message:favorite') {
          setData((prev) => prev ? {
            ...prev,
            messages: prev.messages.map((m) => m.id === event.messageId
              ? { ...m, favoritedBy: event.favoritedBy, favoriteAt: event.favoriteAt }
              : m)
          } : prev);
          return;
        }
        if (event.type === 'message:envelopes') {
          setData((prev) => prev ? {
            ...prev,
            messages: prev.messages.map((m) => m.id === event.messageId
              ? { ...m, keyEnvelopes: event.keyEnvelopes }
              : m)
          } : prev);
          return;
        }
        if (event.type === 'conversation:new' && event.conversation) {
          setData((prev) => {
            if (!prev || prev.conversations.some((conv) => conv.id === event.conversation.id)) return prev;
            return { ...prev, conversations: [event.conversation, ...prev.conversations] };
          });
          return;
        }
        if (event.type === 'conversation:update' && event.conversation) {
          setData((prev) => prev ? {
            ...prev,
            conversations: prev.conversations.some((conv) => conv.id === event.conversation.id)
              ? prev.conversations.map((conv) => conv.id === event.conversation.id ? event.conversation : conv)
              : [event.conversation, ...prev.conversations]
          } : prev);
          return;
        }
        if (event.type === 'conversation:removed') {
          setData((prev) => prev ? {
            ...prev,
            conversations: prev.conversations.filter((conv) => conv.id !== event.conversationId),
            messages: prev.messages.filter((message) => message.conversationId !== event.conversationId),
            unreadCounts: Object.fromEntries(
              Object.entries(prev.unreadCounts || {}).filter(([id]) => id !== event.conversationId)
            )
          } : prev);
          return;
        }
        if (event.type === 'conversation:history-cleared' && event.userId === data?.me?.id) {
          setData((prev) => {
            if (!prev || prev.me.id !== event.userId) return prev;
            const unreadCounts = { ...(prev.unreadCounts || {}), [event.conversationId]: 0 };
            return {
              ...prev,
              messages: prev.messages.filter((m) => m.conversationId !== event.conversationId),
              unreadCounts
            };
          });
          return;
        }
        if (event.type === 'conversation:read') {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  messages: prev.messages.map((m) => {
                    if (m.conversationId !== event.conversationId || m.readBy.includes(event.userId)) return m;
                    // 新版服务端只广播本次实际变为已读的消息，避免群聊/历史消息被统一误标。
                    if (Array.isArray(event.messageIds) && !event.messageIds.includes(m.id)) return m;
                    const readBy = [...m.readBy, event.userId];
                    const readCount = typeof m.readCount === 'number' ? m.readCount + 1 : readBy.length - 1;
                    return {
                      ...m,
                      readBy,
                      readCount,
                      isRead: typeof m.recipientCount === 'number' && m.recipientCount > 0
                        ? readCount >= m.recipientCount
                        : m.isRead
                    };
                  })
                }
              : prev
          );
          return;
        }
        if (event.type === 'presence') {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  users: prev.users.map((u) => (u.id === event.userId ? { ...u, online: event.online } : u))
                }
              : prev
          );
          return;
        }
        if (event.type === 'typing') {
          if (event.userId !== data.me.id) {
            setTyping((prev) => {
              if (event.active === false) {
                if (!prev) return prev;
                if (event.conversationId && prev.conversationId !== event.conversationId) return prev;
                if (event.userId && prev.userId && prev.userId !== event.userId) return prev;
                return null;
              }
              return {
                conversationId: event.conversationId,
                name: event.name || '对方',
                userId: event.userId,
                at: Date.now()
              };
            });
          }
          return;
        }
        if (event.type === 'friend:update') {
          void refresh().catch(() => undefined);
          return;
        }
        if (event.type === 'notification:new') {
          setData((prev) =>
            prev ? { ...prev, notifications: [event.notification, ...prev.notifications] } : prev
          );
          if (ASSISTANT_WINDOW) return;
          const notice = event.notification;
          if (notice?.type === 'ding') {
            triggerDing({
              id: String(notice.id || Date.now()),
              title: notice.title || 'DING 强提醒',
              body: notice.body || '',
              senderName: notice.senderName,
              senderTitle: notice.senderTitle,
              deptName: notice.deptName,
              link: notice.link,
              at: Date.now()
            });
          } else {
            const desktopNotice = Boolean(desktop());
            if (!desktopNotice || document.hasFocus()) toast(notice.title, notice.body);
            if (document.hidden || (desktopNotice && !document.hasFocus())) {
              showBrowserNotification(notice.title, notice.body, () => {
                if (notice.link) navigate(notice.link);
              });
            }
          }
          if (notice?.type === 'friend') void refresh().catch(() => undefined);
          return;
        }
        if (event.type === 'account:status') {
          if (event.status === 'frozen') {
            setAccountStatus({
              status: 'frozen',
              freezeReason: event.freezeReason || null,
              frozenAt: event.frozenAt || null,
              frozenUntil: event.frozenUntil || null,
              freezeDept: event.freezeDept || null
            });
          } else {
            setAccountStatus(null);
            toast('账号已恢复正常', '所有功能已恢复可用', 'success');
          }
          setData((prev) => prev ? { ...prev, me: { ...prev.me, status: event.status || 'active', freezeReason: event.freezeReason || undefined, frozenUntil: event.frozenUntil || undefined } } : prev);
          return;
        }
        if (event.type === 'app:config') {
          void refreshAppConfig();
          return;
        }
        if (['app:update', 'app:release', 'app:version', 'version:update', 'update:push', 'release:new'].includes(event.type)) {
          // Windows 客户端使用外壳独立更新机制，不展示安卓客户端更新入口与下载弹窗
          if (desktop()) return;
          if (event.versionName || event.versionCode) {
            const info: UpdateInfo = {
              versionCode: event.versionCode,
              versionName: event.versionName,
              notes: event.notes,
              force: Boolean(event.force),
              apkUrl: event.apkUrl,
              publishedAt: event.publishedAt
            };
            setUpdateInfo((prev) => (prev && prev.versionCode === info.versionCode ? prev : info));
            toast('发现新版本', `v${info.versionName || ''}${info.force ? ' · 强制更新' : ''}`, 'default', {
              label: '查看',
              onClick: () => navigate('/download')
            }, 9000);
          }
          return;
        }
        if (event.type === 'approval:update') {
          setData((prev) =>
            prev
              ? {
                  ...prev,
                  approvals: prev.approvals.map((a) => (a.id === event.approval.id ? event.approval : a))
                }
              : prev
          );
          return;
        }
        if (event.type === 'announcement:new') {
          setData((prev) =>
            prev && !prev.announcements.some((a) => a.id === event.announcement.id)
              ? { ...prev, announcements: [event.announcement, ...prev.announcements] }
              : prev
          );
          return;
        }
        if (event.type === 'moment:new') {
          setData((prev) =>
            prev && !prev.moments.some((m) => m.id === event.moment.id)
              ? { ...prev, moments: [event.moment, ...prev.moments] }
              : prev
          );
        }
      },
      setWsState,
      () => {
        // 断线重连成功：补拉一次工作区数据，避免浏览器后台挂起期间漏掉消息
        void refresh().catch(() => undefined);
      }
    );
    socketRef.current = connection;
    return () => {
      window.clearTimeout(keysGate.timer);
      connection.close();
      if (socketRef.current === connection) socketRef.current = null;
    };
  }, [token, data?.me.id, toast, refresh, triggerDing, refreshAppConfig, navigate]);

  const login = useCallback(
    async (username: string, password: string) => {
      const result = await loginRequest(username, password);
      setToken(result.token);
      setTokenState(result.token);
      const uid = result.user?.id;
      // 密码仅保存在内存，用于解密旧版密码保护的身份备份；随后统一拉取 shared/android/web 全部备份，
      // 本机无身份时恢复同一身份（优先 shared 跨端自动备份），已有身份时把旧密钥归档用于解旧消息。
      loginPasswordRef.current = password;
      backupSyncedRef.current = null;
      if (uid) {
        try {
          await pullBackupsAndArchive(uid, password);
          backupSyncedRef.current = uid;
        } catch {
          /* 无备份或网络异常时继续正常流程 */
        }
      }
      const next = await loadBootstrap();
      setData(next);
      // 维护密码加密的身份备份（服务端无有效备份时上传当前身份）。
      if (uid) {
        try {
          await ensureIdentity(uid);
          const saved = await api.get<{ backup: IdentityBackupBlob | null }>('/api/e2e/backup?platform=web');
          const valid = saved.backup ? await isIdentityBackupValid(password, saved.backup) : false;
          if (!valid) {
            const blob = await createIdentityBackup(password, uid);
            if (blob) await api.put('/api/e2e/backup', { platform: 'web', backup: blob });
          }
        } catch {
          /* 备份失败不影响登录 */
        }
      }
      setReady(true);
      navigate('/chat', { replace: true });
    },
    [navigate]
  );

  const loginSms = useCallback(
    async (phone: string, code: string) => {
      const result = await loginSmsRequest(phone, code);
      setToken(result.token);
      setTokenState(result.token);
      loginPasswordRef.current = null;
      backupSyncedRef.current = null;
      const uid = result.user?.id;
      if (uid) {
        try {
          await pullBackupsAndArchive(uid, null);
          backupSyncedRef.current = uid;
        } catch {
          /* ignore */
        }
      }
      const next = await loadBootstrap();
      setData(next);
      setReady(true);
      navigate('/chat', { replace: true });
    },
    [navigate]
  );

  const logout = useCallback(async () => {
    try {
      await api.post('/api/logout');
    } catch {
      /* ignore */
    }
    clearToken();
    setTokenState(null);
    setData(null);
    backupSyncedRef.current = null;
    loginPasswordRef.current = null;
    setDingAlerts([]);
    setAccountStatus(null);
    setUpdateInfo(null);
    socketRef.current?.close();
    socketRef.current = null;
    navigate('/login', { replace: true });
  }, [navigate]);

  const dismissDingAlert = useCallback((id: string) => {
    setDingAlerts((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const dismissUpdate = useCallback(() => setUpdateInfo(null), []);

  const markNotificationRead = useCallback(async (notification: Notification) => {
    if (notification.read) return;
    await api.post(`/api/notifications/${notification.id}/read`);
    setData((prev) =>
      prev
        ? {
            ...prev,
            notifications: prev.notifications.map((n) => (n.id === notification.id ? { ...n, read: true } : n))
          }
        : prev
    );
  }, []);

  const value = useMemo<AppContextValue>(
    () => ({
      data,
      me: data?.me ?? null,
      token,
      ready,
      loading,
      theme,
      themeMode,
      lang,
      wsState,
      typing,
      aiStreams,
      toasts,
      dingAlerts,
      accountStatus,
      appConfig,
      updateInfo,
      login,
      loginSms,
      logout,
      refresh,
      clearUnread,
      toast,
      dismissToast,
      confirm,
      confirmState,
      closeConfirm,
      runConfirm,
      toggleTheme,
      setThemeMode,
      setLang,
      followSystem,
      setFollowSystem,
      updateSettings,
      dismissDingAlert,
      dismissUpdate,
      refreshAppConfig,
      markNotificationRead,
      sendWs,
      onWsEvent
    }),
    [data, token, ready, loading, theme, themeMode, lang, wsState, typing, aiStreams, toasts, dingAlerts, accountStatus, appConfig, updateInfo, login, loginSms, logout, refresh, clearUnread, toast, dismissToast, confirm, confirmState, closeConfirm, runConfirm, toggleTheme, setThemeMode, setLang, followSystem, setFollowSystem, updateSettings, dismissDingAlert, dismissUpdate, refreshAppConfig, markNotificationRead, sendWs, onWsEvent]
  );

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
}

export function useApp() {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be used inside AppProvider');
  return ctx;
}
