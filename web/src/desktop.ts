/** Windows 桌面客户端（Python + WebView2 高性能外壳）桥接 API；在普通浏览器中为 undefined。 */
export interface DesktopUpdateResult {
  status: 'latest' | 'available' | 'downloading' | 'error';
  versionName?: string;
  versionCode?: number;
  message?: string;
}

export interface DesktopSettings {
  autoStart: boolean;
  splashEnabled: boolean;
  assistantEnabled: boolean;
  assistantOpacity: number;
  assistantWidth: number;
  assistantHeight: number;
  assistantX: number | null;
  assistantY: number | null;
  aiWidth: number;
  aiHeight: number;
  aiX: number | null;
  aiY: number | null;
  callAlertEnabled: boolean;
  dingAlertEnabled: boolean;
  nativeToastEnabled: boolean;
}

export interface DesktopLaunchInfo {
  coldStart: boolean;
  hiddenLaunch: boolean;
  splashEnabled?: boolean;
  versionName?: string;
  versionCode?: number;
}

export interface DesktopShellStatus {
  versionName: string;
  versionCode: number;
  packaged: boolean;
  online: boolean;
  healthKnown: boolean;
  autoStart: boolean;
  launch: { coldStart: boolean; hiddenLaunch: boolean };
  pid: number;
  startedAt: number;
  uptime: number;
  exePath: string;
  dataDir: string;
  logsDir: string;
  updatesDir: string;
  webviewVersion: string;
  settings: DesktopSettings;
  update: {
    downloading: boolean;
    progress: number;
    pending: boolean;
    pendingVersion: string;
    latest: string;
  };
}

export interface WepoDesktopBridge {
  isDesktop: true;
  platform: 'windows' | string;
  /** 桌面端 WebSocket 基地址（内嵌页面走本地静态服务，WebSocket 直连 OA 服务器以获得更低延迟）。 */
  wsBase?: string;
  launchSnapshot?: DesktopLaunchInfo | null;
  getVersion: () => Promise<{ versionName: string; versionCode: number; packaged?: boolean }>;
  getLaunchInfo: () => Promise<DesktopLaunchInfo>;
  getAutoStart: () => Promise<boolean>;
  setAutoStart: (enabled: boolean) => Promise<boolean>;
  checkForUpdates: () => Promise<DesktopUpdateResult>;
  getSettings: () => Promise<DesktopSettings>;
  updateSettings: (patch: Partial<DesktopSettings>) => Promise<DesktopSettings>;
  getShellStatus: () => Promise<DesktopShellStatus>;
  /** 主窗口登录态就绪后通知外壳显示独立悬浮助手窗口。 */
  setAssistantReady: (ready: boolean) => Promise<boolean>;
  /** 悬浮助手窗口在紧凑卡片与展开的维科 AI 视图之间切换并调整窗口尺寸。 */
  setAssistantExpanded: (expanded: boolean) => Promise<boolean>;
  /** 在客户端主窗口中打开指定路由并聚焦主窗口。 */
  openInMain: (route: string) => Promise<boolean>;
  minimizeWindow: () => Promise<boolean>;
  toggleMaximizeWindow: () => Promise<boolean>;
  isWindowMaximized: () => Promise<boolean>;
  startWindowDrag: () => void;
  startWindowResize: (edge: 'n' | 's' | 'e' | 'w' | 'ne' | 'nw' | 'se' | 'sw') => Promise<boolean>;
  closeWindow: () => void;
  installUpdate: () => Promise<{ started: boolean; versionName?: string }>;
  openLogsDir: () => void;
  openDataDir: () => void;
  reloadApp: () => void;
  navigateTo: (route: string) => void;
  notifyIncomingCall: (info: { callId?: string; fromName?: string; mode?: string }) => void;
  clearCallAlert: () => void;
  notifyDing: (info: { title?: string; body?: string; senderName?: string }) => void;
  setUnread: (count: number) => void;
  showNotification: (payload: { id: string; title: string; body?: string }) => void;
  onNotificationClick: (handler: (id: string) => void) => () => void;
  onNavigate: (handler: (route: string) => void) => () => void;
  onSettingsChanged: (handler: (settings: DesktopSettings) => void) => () => void;
  openExternal: (url: string) => void;
  focusWindow: () => void;
  quit: () => void;
}

declare global {
  interface Window {
    WepoDesktop?: WepoDesktopBridge;
    __WEPO_LAUNCH__?: DesktopLaunchInfo;
  }
}

export function desktop(): WepoDesktopBridge | undefined {
  if (typeof window === 'undefined') return undefined;
  return window.WepoDesktop;
}

export const DESKTOP_DEFAULT_SETTINGS: DesktopSettings = {
  autoStart: true,
  splashEnabled: true,
  assistantEnabled: true,
  assistantOpacity: 0.96,
  assistantWidth: 248,
  assistantHeight: 384,
  assistantX: null,
  assistantY: null,
  aiWidth: 420,
  aiHeight: 560,
  aiX: null,
  aiY: null,
  callAlertEnabled: true,
  dingAlertEnabled: true,
  nativeToastEnabled: true
};

export function launchInfoSync(): DesktopLaunchInfo | null {
  if (typeof window === 'undefined') return null;
  return window.__WEPO_LAUNCH__ || window.WepoDesktop?.launchSnapshot || null;
}
