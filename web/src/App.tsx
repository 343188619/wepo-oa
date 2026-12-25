import { useEffect, type ReactNode } from 'react';
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import Layout from './components/Layout';
import GlobalOverlays from './components/GlobalOverlays';
import DesktopBootSplash from './components/DesktopBootSplash';
import { DesktopFloatingChrome, DesktopResizeHandles } from './components/DesktopChrome';
import FloatingAssistantWindow from './components/FloatingAssistantWindow';
import { CallProvider } from './call';
import { useApp } from './store';
import { desktop } from './desktop';
import DesktopSettings from './pages/DesktopSettings';
import Login from './pages/Login';
import Register from './pages/Register';
import Chat from './pages/Chat';
import Contacts from './pages/Contacts';
import Workbench from './pages/Workbench';
import Moments from './pages/Moments';
import Attendance from './pages/Attendance';
import Approvals from './pages/Approvals';
import Documents from './pages/Documents';
import Announcements from './pages/Announcements';
import Drive from './pages/Drive';
import CalendarPage from './pages/CalendarPage';
import Meetings from './pages/Meetings';
import HR from './pages/HR';
import Tools from './pages/Tools';
import Settings from './pages/Settings';
import Me from './pages/Me';
import Admin from './pages/Admin';
import NotFound from './pages/NotFound';
import DownloadPage from './pages/Download';
import CallPage from './pages/CallPage';
import Notifications from './pages/Notifications';
import Blacklist from './pages/Blacklist';
import About from './pages/About';
import Search from './pages/Search';
import Help from './pages/Help';
import Assistant from './pages/Assistant';
import CallLog from './pages/CallLog';

export default function App() {
  const { data, ready, loading } = useApp();
  const location = useLocation();
  const navigate = useNavigate();
  const isDesktop = Boolean(desktop());
  const isAssistantWindow = location.pathname.indexOf('/desktop-assistant') === 0;

  useEffect(() => {
    if (!isDesktop) return undefined;
    if (isAssistantWindow) {
      document.documentElement.classList.add('wepo-assistant-window');
      document.documentElement.classList.remove('wepo-cold-boot');
      document.body.classList.remove('desktop-client');
      return () => {
        document.documentElement.classList.remove('wepo-assistant-window');
      };
    }
    document.documentElement.classList.add('desktop-client');
    document.body.classList.add('desktop-client');
    const off = desktop()?.onNavigate?.((route) => {
      if (route) navigate(route);
    });
    return () => {
      document.documentElement.classList.remove('desktop-client');
      document.body.classList.remove('desktop-client');
      try {
        if (typeof off === 'function') off();
      } catch {
        /* ignore */
      }
    };
  }, [isDesktop, isAssistantWindow, navigate]);

  // 主窗口登录态变化时，通知外壳显示/隐藏独立悬浮助手窗口（关闭主窗口不影响悬浮助手）
  useEffect(() => {
    if (!isDesktop || isAssistantWindow) return;
    const bridge = desktop();
    if (!bridge) return;
    void bridge.setAssistantReady(Boolean(data?.me)).catch(() => {});
  }, [isDesktop, isAssistantWindow, data?.me, ready]);

  if (isAssistantWindow) {
    if (!ready || loading) return <div className="faw-boot" />;
    return <FloatingAssistantWindow />;
  }

  let content: ReactNode;
  if (!ready || loading) {
    content = (
      <div className="boot">
        <img className="boot-logo" src="/wepo-mark.png" alt="WEPO" />
        <span className="mono">WEPO / INITIALIZING</span>
      </div>
    );
  } else {
    const standaloneRoute = !data || /^\/(login|register|call|download)(\/|$)/.test(location.pathname);
    const showFloatingChrome = isDesktop && standaloneRoute;
    content = (
      <>
        {showFloatingChrome ? <DesktopFloatingChrome dark={location.pathname.startsWith('/call')} /> : null}
        <Routes>
        <Route path="/login" element={data ? <Navigate to="/chat" replace /> : <Login />} />
        <Route path="/download" element={desktop() ? <Navigate to="/desktop" replace /> : <DownloadPage />} />
        <Route path="/about" element={data ? <Navigate to="/settings/about" replace /> : <About />} />
        <Route path="/register/:token" element={<Register />} />
        <Route
          path="/call/:callId"
          element={data ? <CallPage /> : <Navigate to="/login" replace state={{ from: location.pathname }} />}
        />
        <Route
          element={
            data ? (
              <CallProvider>
                <Layout />
              </CallProvider>
            ) : (
              <Navigate to="/login" replace state={{ from: location.pathname }} />
            )
          }
        >
          <Route index element={<Navigate to="/chat" replace />} />
          <Route path="/chat" element={<Chat />} />
          <Route path="/chat/:id" element={<Chat />} />
          <Route path="/contacts" element={<Contacts />} />
          <Route path="/workbench" element={<Workbench />} />
          <Route path="/moments" element={<Moments />} />
          <Route path="/videos" element={<Navigate to="/workbench" replace />} />
          <Route path="/attendance" element={<Attendance />} />
          <Route path="/approvals" element={<Approvals />} />
          <Route path="/approvals/:id" element={<Approvals />} />
          <Route path="/documents" element={<Documents />} />
          <Route path="/documents/:id" element={<Documents />} />
          <Route path="/announcements" element={<Announcements />} />
          <Route path="/announcements/:id" element={<Announcements />} />
          <Route path="/drive" element={<Drive />} />
          <Route path="/calendar" element={<CalendarPage />} />
          <Route path="/meetings" element={<Meetings />} />
          <Route path="/meetings/:id" element={<Meetings />} />
          <Route path="/hr" element={<HR />} />
          <Route path="/tools" element={<Tools />} />
          <Route path="/tools/favorites" element={<Tools />} />
          <Route path="/tools/transfer" element={<Tools />} />
          <Route path="/notifications" element={<Notifications />} />
          <Route path="/blacklist" element={<Blacklist />} />
          <Route path="/about" element={<About />} />
          <Route path="/settings/about" element={<About />} />
          <Route path="/help" element={<Help />} />
          <Route path="/assistant" element={<Assistant />} />
          <Route path="/calls" element={<CallLog />} />
          <Route path="/search" element={<Search />} />
          <Route path="/me" element={<Me />} />
          <Route path="/desktop" element={<DesktopSettings />} />
          <Route path="/settings" element={<Settings />} />
          <Route path="/admin" element={<Admin />} />
          <Route path="*" element={<NotFound />} />
        </Route>
        </Routes>
        <GlobalOverlays />
      </>
    );
  }

  return (
    <>
      {content}
      {isDesktop && !isAssistantWindow ? <DesktopResizeHandles /> : null}
      <DesktopBootSplash />
    </>
  );
}
