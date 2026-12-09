import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Mic, MicOff, Phone, PhoneOff, ShieldCheck, Video, VideoOff } from 'lucide-react';
import { useApp } from '../store';
import { useRtcRoom } from '../useRtcRoom';

type CallStatus = 'ringing' | 'connecting' | 'active' | 'ended';

const formatDuration = (seconds: number) =>
  `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`;

/**
 * 微信式私聊音视频通话页，供 App WebView 以 /call/:callId 直接加载。
 * 主叫进入后发送 call:invite；被叫已在原生接听层发送 call:accept 后进入。
 */
export default function CallPage() {
  const { callId = '' } = useParams();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const { sendWs, onWsEvent, wsState, data } = useApp();

  const peer = params.get('peer') || '';
  const peerName = params.get('name') || '同事';
  const mode = params.get('mode') === 'video' ? 'video' : 'audio';
  const role = params.get('role') === 'callee' ? 'callee' : 'caller';

  const [status, setStatus] = useState<CallStatus>(role === 'caller' ? 'ringing' : 'connecting');
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(mode === 'video');
  const [seconds, setSeconds] = useState(0);
  const [notice, setNotice] = useState('');

  const streamRef = useRef<MediaStream | null>(null);
  const acquiringRef = useRef(false);
  const endedRef = useRef(false);
  const roomId = localStream && (status === 'connecting' || status === 'active') ? `call-${callId}` : null;
  const { remoteStreams } = useRtcRoom(roomId, localStream);

  const closePage = () => {
    try {
      (window as unknown as { WepoCall?: { end: () => void } }).WepoCall?.end();
    } catch {
      /* 非 App 容器环境忽略 */
    }
    navigate('/chat', { replace: true });
  };

  const finish = (text: string) => {
    if (endedRef.current) return;
    endedRef.current = true;
    setStatus('ended');
    setNotice(text);
    window.setTimeout(closePage, 1400);
  };

  useEffect(() => {
    let cancelled = false;
    endedRef.current = false;
    if (wsState !== 'online' || streamRef.current || acquiringRef.current) return undefined;
    acquiringRef.current = true;
    (async () => {
      try {
        if (!navigator.mediaDevices?.getUserMedia) throw new Error('unsupported');
        const stream = await navigator.mediaDevices.getUserMedia({
          audio: true,
          video: mode === 'video'
        });
        if (cancelled) {
          stream.getTracks().forEach((track) => track.stop());
          return;
        }
        streamRef.current = stream;
        setLocalStream(stream);
        setCamOn(mode === 'video');
        if (role === 'caller' && params.get('invite') !== '0') {
          sendWs({ type: 'call:invite', to: peer, callId, mode });
        } else if (role === 'callee' && params.get('accept') !== '0') {
          sendWs({ type: 'call:accept', to: peer, callId });
        }
      } catch {
        setStatus('ended');
        setNotice(mode === 'video' ? '无法使用麦克风或摄像头' : '无法使用麦克风');
        sendWs({ type: role === 'caller' ? 'call:end' : 'call:reject', to: peer, callId });
        window.setTimeout(closePage, 1600);
      }
    })();
    return () => {
      cancelled = true;
      acquiringRef.current = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [wsState, callId, mode, peer, role]);

  useEffect(() => {
    return onWsEvent((event) => {
      if (String(event.callId || '') !== callId) return;
      if (event.type === 'call:accepted' && role === 'caller') {
        setStatus('connecting');
        return;
      }
      if (event.type === 'call:rejected') {
        finish('对方拒绝了通话');
        return;
      }
      if (event.type === 'call:busy') {
        finish('对方正在通话中');
        return;
      }
      if (event.type === 'call:unavailable') {
        finish('对方当前不在线');
        return;
      }
      if (event.type === 'call:ended') {
        finish('通话已结束');
      }
    });
  }, [callId, onWsEvent, role]);

  useEffect(() => {
    if (status !== 'ringing' || role !== 'caller') return undefined;
    const timer = window.setTimeout(() => {
      sendWs({ type: 'call:end', to: peer, callId });
      finish('无人接听');
    }, 35000);
    return () => window.clearTimeout(timer);
  }, [status, role, peer, callId, sendWs]);

  useEffect(() => {
    if (status !== 'active') return undefined;
    const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000);
    return () => window.clearInterval(timer);
  }, [status]);

  useEffect(() => {
    if (status !== 'connecting') return;
    if (Object.keys(remoteStreams).length > 0) setStatus('active');
  }, [remoteStreams, status]);

  useEffect(() => {
    return () => {
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    };
  }, []);

  const hangup = () => {
    sendWs({ type: status === 'ringing' ? 'call:end' : 'call:end', to: peer, callId });
    finish(status === 'ringing' ? '已取消呼叫' : '通话已结束');
  };

  const toggleMic = () => {
    const track = streamRef.current?.getAudioTracks()[0];
    if (track) track.enabled = !micOn;
    setMicOn((value) => !value);
  };

  const toggleCam = () => {
    const track = streamRef.current?.getVideoTracks()[0];
    if (track) track.enabled = !camOn;
    setCamOn((value) => !value);
  };

  const remoteStream = Object.values(remoteStreams)[0] || null;
  const displayName = peerName || data?.me?.name || '同事';

  return (
    <div className={`call-layer ${mode}`}>
      <div className="call-stage">
        <header className="call-head">
          <div>
            <strong>{displayName}</strong>
            <span>
              {status === 'ringing'
                ? '正在呼叫…'
                : status === 'connecting'
                  ? '正在建立加密连接…'
                  : status === 'active'
                    ? formatDuration(seconds)
                    : notice || '通话已结束'}
            </span>
          </div>
          <span className="call-secure">
            <ShieldCheck size={11} /> P2P 加密通话
          </span>
        </header>

        <div className="call-media">
          {remoteStream ? (
            <video
              className={`call-remote${mode === 'audio' ? ' audio' : ''}`}
              autoPlay
              playsInline
              ref={(node) => {
                if (!node) return;
                if (node.srcObject !== remoteStream) node.srcObject = remoteStream;
                if (node.paused) void node.play().catch(() => undefined);
              }}
            />
          ) : null}
          {!remoteStream || status !== 'active' ? (
            <div className="call-waiting">
              <div className="call-waiting-avatar">{displayName.slice(-1)}</div>
              <span>
                {status === 'ringing'
                  ? '等待对方接听'
                  : status === 'connecting'
                    ? '正在连接'
                    : notice || '通话已结束'}
              </span>
            </div>
          ) : null}
          {mode === 'video' && localStream ? (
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
          {mode === 'video' ? (
            <button className={`call-ctrl${camOn ? '' : ' off'}`} onClick={toggleCam} aria-label="摄像头">
              {camOn ? <Video size={19} /> : <VideoOff size={19} />}
            </button>
          ) : null}
          <button className="call-ctrl hangup" onClick={hangup} aria-label="挂断">
            {status === 'ended' ? <Phone size={20} /> : <PhoneOff size={20} />}
          </button>
        </footer>
      </div>
    </div>
  );
}
