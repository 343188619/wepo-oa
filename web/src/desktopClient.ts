import { useCallback, useEffect, useRef, useState } from 'react';
import {
  DESKTOP_DEFAULT_SETTINGS,
  desktop,
  type DesktopSettings,
  type DesktopShellStatus,
  type WepoDesktopBridge
} from './desktop';

const LOCAL_SETTINGS_EVENT = 'wepo:desktop-settings-local';

function mergeSettings(base: DesktopSettings | null | undefined, incoming?: Partial<DesktopSettings> | null): DesktopSettings {
  return { ...DESKTOP_DEFAULT_SETTINGS, ...(base || {}), ...(incoming || {}) } as DesktopSettings;
}

/** 读取并实时同步 Windows 客户端设置（客户端页面、悬浮助手、托盘菜单保持同一份状态）。 */
export function useDesktopSettings() {
  const bridge = desktop();
  const [settings, setSettings] = useState<DesktopSettings>(() => ({
    ...DESKTOP_DEFAULT_SETTINGS,
    ...(bridge?.launchSnapshot ? { splashEnabled: bridge.launchSnapshot.splashEnabled !== false } : {})
  }));
  const [ready, setReady] = useState(!bridge);
  const settingsRef = useRef(settings);
  settingsRef.current = settings;

  useEffect(() => {
    if (!bridge) return undefined;
    let cancelled = false;
    bridge
      .getSettings()
      .then((value) => {
        if (!cancelled && value) setSettings(mergeSettings(value));
      })
      .catch(() => {})
      .finally(() => {
        if (!cancelled) setReady(true);
      });
    const onShellSettings = (event: Event) => {
      const detail = (event as CustomEvent<Partial<DesktopSettings>>).detail;
      if (detail && typeof detail === 'object') setSettings((prev) => mergeSettings(prev, detail));
    };
    const onLocalSettings = (event: Event) => {
      const detail = (event as CustomEvent<Partial<DesktopSettings>>).detail;
      if (detail && typeof detail === 'object') setSettings((prev) => mergeSettings(prev, detail));
    };
    window.addEventListener('wepo:desktop-settings-changed', onShellSettings);
    window.addEventListener(LOCAL_SETTINGS_EVENT, onLocalSettings);
    const off = bridge.onSettingsChanged((value) => {
      if (value && typeof value === 'object') setSettings((prev) => mergeSettings(prev, value));
    });
    return () => {
      cancelled = true;
      window.removeEventListener('wepo:desktop-settings-changed', onShellSettings);
      window.removeEventListener(LOCAL_SETTINGS_EVENT, onLocalSettings);
      try {
        if (typeof off === 'function') off();
      } catch {
        /* ignore */
      }
    };
  }, [bridge]);

  const updateSettings = useCallback(
    async (patch: Partial<DesktopSettings>) => {
      if (!bridge) {
        setSettings((prev) => mergeSettings(prev, patch));
        return mergeSettings(settingsRef.current, patch);
      }
      // 输入型调整（透明度/尺寸/位置）先乐观更新，保证拖拽与滑杆即时跟手
      setSettings((prev) => mergeSettings(prev, patch));
      try {
        const next = await bridge.updateSettings(patch);
        const merged = mergeSettings(settingsRef.current, next);
        setSettings(merged);
        window.dispatchEvent(new CustomEvent(LOCAL_SETTINGS_EVENT, { detail: merged }));
        return merged;
      } catch {
        return mergeSettings(settingsRef.current, patch);
      }
    },
    [bridge]
  );

  return { bridge, settings, ready, updateSettings };
}

/** 轮询客户端运行状态（在线状态、更新进度、运行时长等）。 */
export function useShellStatus(intervalMs = 8000) {
  const bridge = desktop();
  const [status, setStatus] = useState<DesktopShellStatus | null>(null);
  const refresh = useCallback(() => {
    if (!bridge) return Promise.resolve(null);
    return bridge
      .getShellStatus()
      .then((value) => {
        if (value) setStatus(value);
        return value;
      })
      .catch(() => null);
  }, [bridge]);
  useEffect(() => {
    if (!bridge) return undefined;
    void refresh();
    const timer = window.setInterval(() => void refresh(), intervalMs);
    return () => window.clearInterval(timer);
  }, [bridge, refresh, intervalMs]);
  return { status, refresh };
}

export function isDesktopAvailable(): boolean {
  return Boolean(desktop());
}

export type { WepoDesktopBridge };
