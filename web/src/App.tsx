import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { AnimatePresence, motion } from 'framer-motion';
import Layout from './components/Layout';
import { CallProvider } from './call';
import { useApp } from './store';
import Login from './pages/Login';
import Register from './pages/Register';
import Chat from './pages/Chat';
import Contacts from './pages/Contacts';
import Workbench from './pages/Workbench';
import Moments from './pages/Moments';
import Videos from './pages/Videos';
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
import Admin from './pages/Admin';
import NotFound from './pages/NotFound';
import DownloadPage from './pages/Download';
import CallPage from './pages/CallPage';

export default function App() {
  const { data, ready, loading } = useApp();
  const location = useLocation();

  if (!ready || loading) {
    return (
      <div className="boot">
        <img className="boot-logo" src="/wepo-mark.png" alt="WEPO" />
        <span className="mono">WEPO / INITIALIZING</span>
      </div>
    );
  }

  return (
    <Routes>
      <Route path="/login" element={data ? <Navigate to="/chat" replace /> : <Login />} />
      <Route path="/download" element={<DownloadPage />} />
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
        <Route path="/videos" element={<Videos />} />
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
        <Route path="/settings" element={<Settings />} />
        <Route path="/admin" element={<Admin />} />
        <Route path="/search" element={<Workbench />} />
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}
