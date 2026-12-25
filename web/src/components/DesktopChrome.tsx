import { useEffect, useState, type MouseEvent as ReactMouseEvent } from 'react';
import { Minus, Square, Copy, X } from 'lucide-react';
import { desktop } from '../desktop';

const WINDOW_STATE_EVENT = 'wepo:desktop-window-state';

export function notifyWindowState(maximized: boolean) {
  try {
    window.dispatchEvent(new CustomEvent(WINDOW_STATE_EVENT, { detail: { maximized } }));
  } catch {
    /* ignore */
  }
}

export async function toggleDesktopMaximize() {
  const bridge = desktop();
  if (!bridge) return false;
  try {
    const maximized = Boolean(await bridge.toggleMaximizeWindow());
    notifyWindowState(maximized);
    return maximized;
  } catch {
    return false;
  }
}

export function isDesktopDragBlocked(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false;
  return Boolean(
    target.closest(
      'button, a, input, textarea, select, [role="button"], [data-no-drag], .popover-wrap, .search-trigger, .user-trigger, .dw-controls'
    )
  );
}

/** 标题栏/顶栏拖拽：直接触发 Windows 原生移动循环，获得系统级流畅拖动与吸附体验。 */
export function handleTitlebarMouseDown(event: ReactMouseEvent) {
  if (event.button !== 0) return;
  if (isDesktopDragBlocked(event.target)) return;
  const bridge = desktop();
  if (!bridge) return;
  event.preventDefault();
  bridge.startWindowDrag();
}

export function handleTitlebarDoubleClick(event: ReactMouseEvent) {
  if (isDesktopDragBlocked(event.target)) return;
  void toggleDesktopMaximize();
}

export function DesktopWindowControls({ variant = 'inline' }: { variant?: 'inline' | 'floating' }) {
  const bridge = desktop();
  const [maximized, setMaximized] = useState(false);

  useEffect(() => {
    if (!bridge) return undefined;
    let cancelled = false;
    bridge
      .isWindowMaximized()
      .then((value) => {
        if (!cancelled) setMaximized(Boolean(value));
      })
      .catch(() => {});
    const onState = (event: Event) => {
      const detail = (event as CustomEvent<{ maximized?: boolean }>).detail;
      if (detail && typeof detail.maximized === 'boolean') setMaximized(detail.maximized);
    };
    window.addEventListener(WINDOW_STATE_EVENT, onState);
    return () => {
      cancelled = true;
      window.removeEventListener(WINDOW_STATE_EVENT, onState);
    };
  }, [bridge]);

  if (!bridge) return null;

  const onMinimize = () => {
    void bridge.minimizeWindow().catch(() => {});
  };
  const onMaximize = () => {
    void toggleDesktopMaximize();
  };
  const onClose = () => {
    bridge.closeWindow();
  };

  return (
    <div className={`dw-controls dw-controls-${variant}`} data-no-drag>
      <button type="button" className="dw-btn" title="最小化" aria-label="最小化" onClick={onMinimize}>
        <Minus size={14} strokeWidth={1.5} />
      </button>
      <button
        type="button"
        className="dw-btn"
        title={maximized ? '还原' : '最大化'}
        aria-label={maximized ? '还原' : '最大化'}
        onClick={onMaximize}
      >
        {maximized ? <Copy size={12} strokeWidth={1.5} /> : <Square size={11} strokeWidth={1.5} />}
      </button>
      <button type="button" className="dw-btn dw-btn-close" title="关闭并最小化到托盘" aria-label="关闭" onClick={onClose}>
        <X size={15} strokeWidth={1.5} />
      </button>
    </div>
  );
}

const RESIZE_ZONES = ['n', 's', 'e', 'w', 'ne', 'nw', 'se', 'sw'] as const;

/** 无边框窗口边缘缩放热区：不依赖系统边框绘制，页面边缘 5px 可直接拖动缩放窗口。 */
export function DesktopResizeHandles() {
  const bridge = desktop();
  const [maximized, setMaximized] = useState(false);

  useEffect(() => {
    if (!bridge) return undefined;
    let cancelled = false;
    bridge
      .isWindowMaximized()
      .then((value) => {
        if (!cancelled) setMaximized(Boolean(value));
      })
      .catch(() => {});
    const onState = (event: Event) => {
      const detail = (event as CustomEvent<{ maximized?: boolean }>).detail;
      if (detail && typeof detail.maximized === 'boolean') setMaximized(detail.maximized);
    };
    window.addEventListener(WINDOW_STATE_EVENT, onState);
    return () => {
      cancelled = true;
      window.removeEventListener(WINDOW_STATE_EVENT, onState);
    };
  }, [bridge]);

  if (!bridge || maximized) return null;

  return (
    <div className="dwr-layer" aria-hidden="true">
      {RESIZE_ZONES.map((zone) => (
        <div
          key={zone}
          className={`dwr-zone is-${zone}`}
          onPointerDown={(event) => {
            if (event.button !== 0) return;
            event.preventDefault();
            event.stopPropagation();
            void bridge.startWindowResize(zone).catch(() => {});
          }}
        />
      ))}
    </div>
  );
}

/** 非主框架页面（登录 / 注册 / 通话 / 下载）的无边框悬浮窗控条。 */
export function DesktopFloatingChrome({ dark = false }: { dark?: boolean }) {
  if (!desktop()) return null;
  return (
    <div
      className={`dw-floatbar${dark ? ' is-dark' : ''}`}
      onMouseDown={handleTitlebarMouseDown}
      onDoubleClick={handleTitlebarDoubleClick}
    >
      <div className="dw-floatbar-brand">
        <img src="/wepo-mark.png" alt="" />
        <span className="dw-floatbar-word">WEPO</span>
        <i />
        <span className="dw-floatbar-sub">WINDOWS CLIENT</span>
      </div>
      <div className="dw-floatbar-drag" />
      <DesktopWindowControls variant="floating" />
    </div>
  );
}
