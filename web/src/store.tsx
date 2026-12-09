import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, clearToken, connectSocket, getToken, loadBootstrap, loginRequest, loginSmsRequest, setToken } from './api';
import type { SocketEvent } from './api';
import { ensureIdentity } from './crypto';
import type { Bootstrap, Notification, User } from './types';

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
  at: number;
}

interface AppContextValue {
  data: Bootstrap | null;
  me: User | null;
  token: string | null;
  ready: boolean;
  loading: boolean;
  theme: 'light' | 'dark';
  wsState: string;
  typing: TypingState | null;
  toasts: Toast[];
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
  followSystem: boolean;
  setFollowSystem: (value: boolean) => void;
  markNotificationRead: (notification: Notification) => Promise<void>;
  sendWs: (payload: Record<string, unknown>) => void;
  onWsEvent: (handler: (event: SocketEvent) => void) => () => void;
}

const AppContext = createContext<AppContextValue | null>(null);

let toastSeq = 1;

export function AppProvider({ children }: { children: ReactNode }) {
  const [data, setData] = useState<Bootstrap | null>(null);
  const [token, setTokenState] = useState<string | null>(getToken());
  const [ready, setReady] = useState(false);
  const [loading, setLoading] = useState(false);
  const [toasts, setToasts] = useState<Toast[]>([]);
  const [confirmState, setConfirmState] = useState<ConfirmState | null>(null);
  const confirmActionRef = useRef<(() => void | Promise<void>) | null>(null);
  const [typing, setTyping] = useState<TypingState | null>(null);
  const [wsState, setWsState] = useState('offline');
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    const stored = localStorage.getItem('wepo.theme');
    if (stored === 'dark' || stored === 'light') return stored;
    return 'light';
  });
  const [followSystem, setFollowSystemState] = useState(
    () => localStorage.getItem('wepo.followSystem') === '1'
  );
  const navigate = useNavigate();
  const socketRef = useRef<ReturnType<typeof connectSocket> | null>(null);
  const wsListenersRef = useRef(new Set<(event: SocketEvent) => void>());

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

  const toggleTheme = useCallback(() => {
    setFollowSystemState(false);
    localStorage.setItem('wepo.followSystem', '0');
    setTheme((prev) => (prev === 'light' ? 'dark' : 'light'));
  }, []);

  const setFollowSystem = useCallback((value: boolean) => {
    setFollowSystemState(value);
    localStorage.setItem('wepo.followSystem', value ? '1' : '0');
    if (value) {
      const dark = window.matchMedia('(prefers-color-scheme: dark)').matches;
      setTheme(dark ? 'dark' : 'light');
    }
  }, []);

  useEffect(() => {
    if (!followSystem) return;
    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => setTheme(media.matches ? 'dark' : 'light');
    apply();
    media.addEventListener('change', apply);
    return () => media.removeEventListener('change', apply);
  }, [followSystem]);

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
    setData(next);
  }, []);

  const clearUnread = useCallback((conversationId: string) => {
    setData((prev) => {
      if (!prev) return prev;
      const counts = { ...(prev.unreadCounts || {}), [conversationId]: 0 };
      return { ...prev, unreadCounts: counts };
    });
  }, []);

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
    ensureIdentity(data.me.id)
      .then((publicKey) => {
        if (cancelled) return;
        const registered = data.publicKeys?.[data.me.id];
        const sameKey =
          registered &&
          registered.x === publicKey.x &&
          registered.y === publicKey.y &&
          registered.crv === publicKey.crv;
        if (!sameKey) {
          api
            .post('/api/keys', { publicKey })
            .then(() => refresh())
            .catch(() => undefined);
        }
      })
      .catch((error) => console.error('[wepo] 生成身份密钥失败', error));
    return () => {
      cancelled = true;
    };
  }, [data?.me.id, data?.publicKeys]);

  useEffect(() => {
    if (!token || !data) {
      socketRef.current?.close();
      socketRef.current = null;
      return;
    }
    socketRef.current?.close();
    const connection = connectSocket(
      token,
      (event) => {
        wsListenersRef.current.forEach((handler) => {
          try {
            handler(event);
          } catch (error) {
            console.error('[wepo] WebSocket 监听器异常', error);
          }
        });
        if (event.type === 'message:new') {
          const message = event.message;
          setData((prev) => {
            if (!prev) return prev;
            if (prev.messages.some((m) => m.id === message.id)) return prev;
            const unreadCounts = { ...(prev.unreadCounts || {}) };
            if (message.senderId !== prev.me.id) {
              unreadCounts[message.conversationId] = (unreadCounts[message.conversationId] || 0) + 1;
            }
            return { ...prev, messages: [...prev.messages, message], unreadCounts };
          });
          if (message.senderId !== data.me.id) {
            setTyping(null);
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
        if (event.type === 'message:favorite') {
          setData((prev) => prev ? {
            ...prev,
            messages: prev.messages.map((m) => m.id === event.messageId
              ? { ...m, favoritedBy: event.favoritedBy, favoriteAt: event.favoriteAt }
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
            setTyping({ conversationId: event.conversationId, name: event.name || '对方', at: Date.now() });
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
          toast(event.notification.title, event.notification.body);
          if (event.notification?.type === 'friend') void refresh().catch(() => undefined);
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
      setWsState
    );
    socketRef.current = connection;
    return () => {
      connection.close();
      if (socketRef.current === connection) socketRef.current = null;
    };
  }, [token, data?.me.id, toast]);

  const login = useCallback(
    async (username: string, password: string) => {
      const result = await loginRequest(username, password);
      setToken(result.token);
      setTokenState(result.token);
      const next = await loadBootstrap();
      setData(next);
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
    socketRef.current?.close();
    socketRef.current = null;
    navigate('/login', { replace: true });
  }, [navigate]);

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
      wsState,
      typing,
      toasts,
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
      followSystem,
      setFollowSystem,
      markNotificationRead,
      sendWs,
      onWsEvent
    }),
    [data, token, ready, loading, theme, wsState, typing, toasts, login, loginSms, logout, refresh, clearUnread, toast, dismissToast, confirm, confirmState, closeConfirm, runConfirm, toggleTheme, followSystem, setFollowSystem, markNotificationRead, sendWs, onWsEvent]
  );

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
}

export function useApp() {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be used inside AppProvider');
  return ctx;
}
