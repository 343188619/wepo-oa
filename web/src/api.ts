import type { Bootstrap, User } from './types';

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
  patch: <T>(path: string, body?: unknown) => request<T>(path, { method: 'PATCH', body }),
  del: <T>(path: string) => request<T>(path, { method: 'DELETE' })
};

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

export function connectSocket(token: string, onEvent: (event: SocketEvent) => void, onState?: (state: string) => void) {
  let closed = false;
  let socket: WebSocket | null = null;
  let retry = 0;
  let timer: number | undefined;

  const open = () => {
    if (closed) return;
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    socket = new WebSocket(`${protocol}//${location.host}/ws?token=${encodeURIComponent(token)}`);
    onState?.('connecting');
    socket.onopen = () => {
      retry = 0;
      onState?.('online');
    };
    socket.onmessage = (event) => {
      try {
        onEvent(JSON.parse(event.data));
      } catch {
        /* ignore malformed frames */
      }
    };
    socket.onclose = () => {
      onState?.('offline');
      if (closed) return;
      retry = Math.min(retry + 1, 6);
      timer = window.setTimeout(open, 600 * retry);
    };
    socket.onerror = () => socket?.close();
  };

  open();

  return {
    close() {
      closed = true;
      if (timer) window.clearTimeout(timer);
      socket?.close();
    },
    send(payload: Record<string, unknown>) {
      if (socket && socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(payload));
    }
  };
}
