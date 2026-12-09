import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { Mic, MicOff, Phone, PhoneOff, ShieldCheck, Video, VideoOff } from 'lucide-react';
import { useApp } from './store';
import { useRtcRoom } from './useRtcRoom';
import { Avatar } from './components/UI';

type CallMode = 'audio' | 'video';
type CallStatus = 'ringing' | 'incoming' | 'connecting' | 'active';

interface CallSession {
  callId: string;
  peerId: string;
  peerName: string;
  mode: CallMode;
  role: 'caller' | 'callee';
  status: CallStatus;
}

interface CallContextValue {
  startCall: (peerId: string, peerName: string, mode: CallMode, conversationId?: string) => void;
}

const CallContext = createContext<CallContextValue | null>(null);

const formatDuration = (seconds: number) =>
  `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`;

export function CallProvider({ children }: { children: ReactNode }) {
  const { toast, sendWs, onWsEvent, wsState } = useApp();
  const [session, setSession] = useState<CallSession | null>(null);
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(true);
  const [seconds, setSeconds] = useState(0);
  const sessionRef = useRef<CallSession | null>(null);
  const localStreamRef = useRef<MediaStream | null>(null);

  const applySession = (next: CallSession | null) => {
    sessionRef.current = next;
    setSession(next);
  };

  const cleanup = useCallback(() => {
    localStreamRef.current?.getTracks().forEach((track) => track.stop());
    localStreamRef.current = null;
    setLocalStream(null);
    applySession(null);
    setSeconds(0);
    setMicOn(true);
    setCamOn(true);
  }, []);

  const roomId =
    session && (session.status === 'connecting' || session.status === 'active')
      ? `call-${session.callId}`
      : null;
  const { remoteStreams } = useRtcRoom(roomId, localStream);

  useEffect(() => {
    return () => {
      localStreamRef.current?.getTracks().forEach((track) => track.stop());
      localStreamRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (!session || session.status !== 'active') return;
    const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000);
    return () => window.clearInterval(timer);
  }, [session?.callId, session?.status]);

  useEffect(() => {
    if (!session || session.status !== 'connecting') return;
    if (Object.keys(remoteStreams).length === 0) return;
    applySession({ ...session, status: 'active' });
  }, [remoteStreams, session?.callId, session?.status]);

  useEffect(() => {
    if (!session || session.role !== 'caller' || session.status !== 'ringing') return;
    const timer = window.setTimeout(() => {
      sendWs({ type: 'call:end', to: session.peerId, callId: session.callId });
      toast('无人接听', '对方未在时限内接听', 'default');
      cleanup();
    }, 35000);
    return () => window.clearTimeout(timer);
  }, [session?.callId, session?.role, session?.status, sendWs, toast, cleanup]);

  const beginMedia = async (mode: CallMode) => {
    try {
      if (!navigator.mediaDevices?.getUserMedia) {
        toast('无法发起通话', '当前浏览器不支持音视频采集', 'danger');
        return false;
      }
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: true,
        video: mode === 'video'
      });
      localStreamRef.current = stream;
      setLocalStream(stream);
      setMicOn(true);
      setCamOn(mode === 'video');
      return true;
    } catch {
      toast(
        '无法发起通话',
        mode === 'video' ? '请允许使用麦克风与摄像头' : '请允许使用麦克风',
        'danger'
      );
      return false;
    }
  };

  const startCall = useCallback(
    (peerId: string, peerName: string, mode: CallMode) => {
      if (sessionRef.current) {
        toast('正在通话中', '请先结束当前通话', 'default');
        return;
      }
      if (wsState !== 'online') {
        toast('无法发起通话', '实时连接尚未建立，请稍后重试', 'danger');
        return;
      }
      const callId = crypto.randomUUID();
      applySession({ callId, peerId, peerName, mode, role: 'caller', status: 'ringing' });
      sendWs({ type: 'call:invite', to: peerId, callId, mode });
    },
    [sendWs, toast, wsState]
  );

  useEffect(() => {
    return onWsEvent((event) => {
      if (event.type === 'call:incoming') {
        if (sessionRef.current) {
          sendWs({ type: 'call:busy', to: event.from, callId: event.callId });
          return;
        }
        applySession({
          callId: String(event.callId),
          peerId: String(event.from),
          peerName: String(event.fromName || '同事'),
          mode: event.mode === 'audio' ? 'audio' : 'video',
          role: 'callee',
          status: 'incoming'
        });
        return;
      }
      if (!sessionRef.current || sessionRef.current.callId !== event.callId) return;
      if (event.type === 'call:accepted') {
        const current = sessionRef.current;
        beginMedia(current.mode).then((ok) => {
          if (!ok) {
            sendWs({ type: 'call:end', to: current.peerId, callId: current.callId });
            cleanup();
            return;
          }
          applySession({ ...current, status: 'connecting' });
        });
        return;
      }
      if (event.type === 'call:rejected') {
        toast('通话已拒绝', '对方拒绝了这次通话', 'default');
        cleanup();
        return;
      }
      if (event.type === 'call:busy') {
        toast('对方正在通话中', '请稍后再试', 'default');
        cleanup();
        return;
      }
      if (event.type === 'call:unavailable') {
        toast('无法接通', '对方当前不在线', 'danger');
        cleanup();
        return;
      }
      if (event.type === 'call:ended') {
        toast('通话已结束', undefined, 'default');
        cleanup();
      }
    });
  }, [onWsEvent, sendWs, toast, cleanup]);

  const accept = async () => {
    const current = sessionRef.current;
    if (!current || current.role !== 'callee' || current.status !== 'incoming') return;
    const ok = await beginMedia(current.mode);
    if (!ok) {
      sendWs({ type: 'call:reject', to: current.peerId, callId: current.callId });
      cleanup();
      return;
    }
    applySession({ ...current, status: 'connecting' });
    sendWs({ type: 'call:accept', to: current.peerId, callId: current.callId });
  };

  const hangup = () => {
    const current = sessionRef.current;
    if (!current) return;
    sendWs({
      type: current.status === 'incoming' ? 'call:reject' : 'call:end',
      to: current.peerId,
      callId: current.callId
    });
    cleanup();
  };

  const toggleMic = () => {
    const track = localStreamRef.current?.getAudioTracks()[0];
    if (track) track.enabled = !micOn;
    setMicOn((value) => !value);
  };

  const toggleCam = () => {
    const track = localStreamRef.current?.getVideoTracks()[0];
    if (track) track.enabled = !camOn;
    setCamOn((value) => !value);
  };

  const remoteStream = Object.values(remoteStreams)[0] || null;

  return (
    <CallContext.Provider value={{ startCall }}>
      {children}
      {session ? (
        session.status === 'incoming' ? (
          <div className="call-layer">
            <div className="call-incoming-card">
              <span className="eyebrow">INCOMING / {session.mode === 'video' ? 'VIDEO' : 'AUDIO'}</span>
              <Avatar name={session.peerName} id={session.peerId} size={76} />
              <strong>{session.peerName}</strong>
              <p>邀请你进行{session.mode === 'video' ? '视频' : '语音'}通话</p>
              <span className="call-secure"><ShieldCheck size={11} /> P2P 加密通话</span>
              <div className="call-incoming-actions">
                <button className="call-action reject" onClick={hangup} aria-label="拒绝通话">
                  <PhoneOff size={20} />
                </button>
                <button className="call-action accept" onClick={accept} aria-label="接听通话">
                  <Phone size={20} />
                </button>
              </div>
            </div>
          </div>
        ) : (
          <div className={`call-layer ${session.mode}`}>
            <div className="call-stage">
              <header className="call-head">
                <div>
                  <strong>{session.peerName}</strong>
                  <span>
                    {session.status === 'ringing'
                      ? '正在呼叫…'
                      : session.status === 'connecting'
                        ? '正在建立加密连接…'
                        : formatDuration(seconds)}
                  </span>
                </div>
                <span className="call-secure"><ShieldCheck size={11} /> P2P 加密通话</span>
              </header>

              <div className="call-media">
                {remoteStream ? (
                  <video
                    className={`call-remote${session.mode === 'audio' ? ' audio' : ''}`}
                    autoPlay
                    playsInline
                    ref={(node) => {
                      if (!node) return;
                      if (node.srcObject !== remoteStream) node.srcObject = remoteStream;
                      if (node.paused) void node.play().catch(() => undefined);
                    }}
                  />
                ) : null}
                {!remoteStream || session.status !== 'active' ? (
                  <div className="call-waiting">
                    <Avatar name={session.peerName} id={session.peerId} size={92} />
                    <span>{session.status === 'ringing' ? '等待对方接听' : '正在连接'}</span>
                  </div>
                ) : null}
                {session.mode === 'video' && localStream ? (
                  <div className={`call-pip${camOn ? '' : ' off'}`}>
                    <video
                      autoPlay
                      muted
                      playsInline
                      ref={(node) => {
                        if (node && node.srcObject !== localStream) node.srcObject = localStream;
                      }}
                    />
                    {!camOn ? <span>摄像头已关闭</span> : null}
                  </div>
                ) : null}
              </div>

              <footer className="call-controls">
                <button className={`call-ctrl${micOn ? '' : ' off'}`} onClick={toggleMic} aria-label="麦克风">
                  {micOn ? <Mic size={19} /> : <MicOff size={19} />}
                </button>
                {session.mode === 'video' ? (
                  <button className={`call-ctrl${camOn ? '' : ' off'}`} onClick={toggleCam} aria-label="摄像头">
                    {camOn ? <Video size={19} /> : <VideoOff size={19} />}
                  </button>
                ) : null}
                <button className="call-ctrl hangup" onClick={hangup} aria-label="挂断">
                  <PhoneOff size={20} />
                </button>
              </footer>
            </div>
          </div>
        )
      ) : null}
    </CallContext.Provider>
  );
}

export function useCall() {
  const context = useContext(CallContext);
  if (!context) throw new Error('useCall must be used inside CallProvider');
  return context;
}
