import { useEffect, useRef, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { BadgeCheck, Mic, MicOff, Phone, PhoneOff, ShieldCheck, Video, VideoOff } from 'lucide-react';
import { useApp } from '../store';
import { Avatar } from '../components/UI';
import { isCouncilVerified } from '../utils';
import { callMediaConstraints, useRtcRoom } from '../useRtcRoom';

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
  const { sendWs, onWsEvent, wsState, data, toast } = useApp();

  const peer = params.get('peer') || '';
  const peerName = params.get('name') || '同事';
  const [mode, setMode] = useState<'audio' | 'video'>(params.get('mode') === 'video' ? 'video' : 'audio');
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
        let actualMode: 'audio' | 'video' = mode;
        let stream: MediaStream;
        try {
          stream = await navigator.mediaDevices.getUserMedia(callMediaConstraints(mode));
        } catch (mediaError) {
          // 摄像头未授权/不可用：视频通话自动降级为语音通话，保证仍可通话
          if (mode !== 'video') throw mediaError;
          stream = await navigator.mediaDevices.getUserMedia(callMediaConstraints('audio'));
          actualMode = 'audio';
          setMode('audio');
          setNotice('摄像头未授权，已切换为语音通话');
          toast('摄像头未授权', '已切换为语音通话，视频暂不可用', 'default');
        }
        if (cancelled) {
          stream.getTracks().forEach((track) => track.stop());
          return;
        }
        streamRef.current = stream;
        setLocalStream(stream);
        setCamOn(actualMode === 'video');
        if (role === 'caller' && params.get('invite') !== '0') {
          sendWs({ type: 'call:invite', to: peer, callId, mode: actualMode });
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
    // 呼叫等待上限 90 秒：与 App 原生端 90 秒无人接听自动发送未接来电卡片保持一致
    const timer = window.setTimeout(() => {
      sendWs({ type: 'call:end', to: peer, callId });
      finish('无人接听');
    }, 90500);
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
  const peerUser = data?.users.find((item) => item.id === peer) || null;
  const peerDept = peerUser ? data?.departments.find((item) => item.id === peerUser.deptId)?.name || '' : '';
  const peerLine = [peerUser?.title, peerDept].filter(Boolean).join(' · ');
  const peerVerified = isCouncilVerified(peerUser, data?.departments || []);
  // App 内以 WebView 打开时按容器判定全屏，不依赖屏幕宽度断点。
  const inApp = typeof navigator !== 'undefined' && /WepoApp/.test(navigator.userAgent);
  const statusText =
    status === 'ringing'
      ? '正在呼叫…'
      : status === 'connecting'
        ? '正在建立加密连接…'
        : status === 'active'
          ? formatDuration(seconds)
          : notice || '通话已结束';

  return (
    <div className={`call-layer ${mode}${inApp ? ' in-app' : ''}`}>
      <div className="call-stage">
        <header className="call-head">
          <div className="call-peer">
            <Avatar id={peer} name={displayName} size={44} />
            <div className="call-peer-text">
              <div className="call-peer-name">
                <strong>{displayName}</strong>
                {peerVerified ? (
                  <span className="call-verified" title="理事会认证">
                    <BadgeCheck size={14} />
                  </span>
                ) : null}
              </div>
              {peerLine ? <span className="call-peer-sub">{peerLine}</span> : null}
            </div>
          </div>
          <span className="call-state">{statusText}</span>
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
          {(!remoteStream && mode === 'audio') || status !== 'active' ? (
            <div className="call-hero">
              <div className={`call-pulse-avatar${status === 'active' ? ' settled' : ''}`}>
                {status !== 'active' ? <span className="call-pulse-ring" /> : null}
                <Avatar id={peer} name={displayName} size={132} />
              </div>
              <div className="call-hero-name">
                {displayName}
                {peerVerified ? (
                  <span className="call-verified" title="理事会认证">
                    <BadgeCheck size={18} />
                  </span>
                ) : null}
              </div>
              {peerLine ? <div className="call-hero-meta">{peerLine}</div> : null}
              <div className="call-hero-status">
                {status === 'ringing'
                  ? '正在呼叫…'
                  : status === 'connecting'
                    ? '正在连接…'
                    : status === 'active'
                      ? formatDuration(seconds)
                      : notice || '通话已结束'}
              </div>
              {status !== 'active' ? (
                <span className="call-secure">
                  <ShieldCheck size={12} /> 端到端加密 · P2P 音视频
                </span>
              ) : null}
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
          <div className="call-ctrl-wrap">
            <button className={`call-ctrl${micOn ? '' : ' off'}`} onClick={toggleMic} aria-label="麦克风">
              {micOn ? <Mic size={21} /> : <MicOff size={21} />}
            </button>
            <span>{micOn ? '麦克风' : '已静音'}</span>
          </div>
          {mode === 'video' ? (
            <div className="call-ctrl-wrap">
              <button className={`call-ctrl${camOn ? '' : ' off'}`} onClick={toggleCam} aria-label="摄像头">
                {camOn ? <Video size={21} /> : <VideoOff size={21} />}
              </button>
              <span>{camOn ? '摄像头' : '已关闭'}</span>
            </div>
          ) : null}
          <div className="call-ctrl-wrap">
            <button className="call-ctrl hangup" onClick={hangup} aria-label="挂断">
              {status === 'ended' ? <Phone size={22} /> : <PhoneOff size={22} />}
            </button>
            <span>挂断</span>
          </div>
        </footer>
      </div>
    </div>
  );
}
