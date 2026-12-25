import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import App from './App';
import { AppProvider } from './store';
import ErrorBoundary from './components/ErrorBoundary';
import './styles.css';
import './desktop.css';

const isEditable = (target: EventTarget | null) =>
  target instanceof HTMLElement && Boolean(target.closest('input, textarea, [contenteditable="true"]'));

const isChatContent = (target: EventTarget | null) =>
  target instanceof HTMLElement && Boolean(target.closest('.chat-body, .chat-info, .selectable, .bubble, .reply-quote, .notification-body'));

// 统一拦截浏览器原生控件：右键/长按菜单、拖拽、双指缩放、Ctrl+滚轮缩放、页面复制
document.addEventListener('contextmenu', (event) => {
  if (!isEditable(event.target) && !isChatContent(event.target)) event.preventDefault();
});
document.addEventListener('selectstart', (event) => {
  if (!isEditable(event.target) && !isChatContent(event.target)) event.preventDefault();
});
document.addEventListener('dragstart', (event) => {
  if (!isEditable(event.target)) event.preventDefault();
});
document.addEventListener('copy', (event) => {
  if (!isEditable(event.target)) event.preventDefault();
});
document.addEventListener('cut', (event) => {
  if (!isEditable(event.target)) event.preventDefault();
});
document.addEventListener('gesturestart', (event) => event.preventDefault());
document.addEventListener(
  'touchmove',
  (event) => {
    if (event.touches.length > 1) event.preventDefault();
  },
  { passive: false }
);
document.addEventListener(
  'wheel',
  (event) => {
    if (event.ctrlKey) event.preventDefault();
  },
  { passive: false }
);
document.addEventListener('keydown', (event) => {
  if ((event.ctrlKey || event.metaKey) && ['+', '-', '=', '0'].includes(event.key)) event.preventDefault();
});

// PWA：注册 Service Worker（仅缓存静态资源，API/WS 不缓存）
if ('serviceWorker' in navigator && location.protocol === 'https:') {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js').catch(() => undefined);
  });
}

// WebView 容器通过 URL 传入登录令牌：在 React 启动前写入本地存储，避免页面先建立连接时缺少身份。
try {
  const params = new URLSearchParams(location.search);
  const token = params.get('token');
  if (token) {
    localStorage.setItem('wepo.token', token);
    params.delete('token');
    const query = params.toString();
    history.replaceState(null, '', location.pathname + (query ? `?${query}` : '') + location.hash);
  }
} catch {
  /* 忽略隐私模式下的存储异常 */
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ErrorBoundary>
      <BrowserRouter>
        <AppProvider>
          <App />
        </AppProvider>
      </BrowserRouter>
    </ErrorBoundary>
  </StrictMode>
);
