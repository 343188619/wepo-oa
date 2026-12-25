import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { BadgeCheck, Circle, Mic, MicOff, Phone, PhoneOff, ShieldCheck, Video, VideoOff } from 'lucide-react';
import { useApp } from './store';
import { callMediaConstraints, useRtcRoom } from './useRtcRoom';
import { api } from './api';
import {
  playCallConnectedTone,
  playCallHangupTone,
  startIncomingRingtone,
  startOutgoingRingtone,
  stopCallTones
} from './sound';
import { uploadFile } from './upload';
import { desktop } from './desktop';
import { Avatar } from './components/UI';
import { displayName, isCouncilVerified } from './utils';

type CallMode = 'audio' | 'video';
type CallStatus = 'ringing' | 'incoming' | 'connecting' | 'active';

interface CallSession {
  callId: string;
  peerId: string;
  peerName: string;
  mode: CallMode;
  role: 'caller' | 'callee';
  status: CallStatus;
  conversationId?: string;
}

interface CallContextValue {
  startCall: (peerId: string, peerName: string, mode: CallMode, conversationId?: string) => void;
}

const CallContext = createContext<CallContextValue | null>(null);

const formatDuration = (seconds: number) =>
  `${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`;

export function CallProvider({ children }: { children: ReactNode }) {
  const { data, toast, sendWs, onWsEvent, wsState, refresh } = useApp();
  const [session, setSession] = useState<CallSession | null>(null);
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const [micOn, setMicOn] = useState(true);
  const [camOn, setCamOn] = useState(true);
  const [seconds, setSeconds] = useState(0);
  const [recording, setRecording] = useState(false);
  const sessionRef = useRef<CallSession | null>(null);
  const localStreamRef = useRef<MediaStream | null>(null);
  const dataRef = useRef(data);
  dataRef.current = data;
  const recorderRef = useRef<MediaRecorder | null>(null);
  const recordChunksRef = useRef<Blob[]>([]);
  const recordStartRef = useRef(0);
  const recordMetaRef = useRef<{ peerName: string; mode: CallMode } | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const remoteStreamsRef = useRef<Record<string, MediaStream>>({});
  const outcomeRef = useRef<'connected' | 'missed' | 'declined' | 'canceled' | ''>('');
  const answeredAtRef = useRef(0);
  const connectedToneRef = useRef(false);
  const endToneRef = useRef(false);

  const applySession = (next: CallSession | null) => {
    sessionRef.current = next;
    setSession(next);
  };

  const stopRecordingAndUpload = useCallback(() => {
    const recorder = recorderRef.current;
    const duration = recordStartRef.current ? (Date.now() - recordStartRef.current) / 1000 : 0;
    const meta = recordMetaRef.current;
    recordMetaRef.current = null;
    recordStartRef.current = 0;
    recorderRef.current = null;
    if (audioCtxRef.current) {
      try { void audioCtxRef.current.close(); } catch { /* ignore */ }
      audioCtxRef.current = null;
    }
    setRecording(false);
    if (!recorder || recorder.state === 'inactive') return;
    recorder.onstop = () => {
      const chunks = recordChunksRef.current;
      recordChunksRef.current = [];
      if (chunks.length === 0 || duration < 1) return;
      const blob = new Blob(chunks, { type: recorder.mimeType || 'audio/webm' });
      const ext = blob.type.includes('mp4') ? 'm4a' : blob.type.includes('ogg') ? 'ogg' : 'webm';
      const stamp = new Date().toLocaleString('zh-CN', { hour12: false }).replace(/[^\d]/g, '').slice(0, 12);
      const file = new File([blob], `通话录音-${meta?.peerName || '同事'}-${stamp}.${ext}`, { type: blob.type || 'audio/webm' });
      uploadFile(file, { source: 'drive', visibility: 'private' })
        .then(() => {
          toast('通话录音已保存', `${file.name} 已上传到云盘`, 'success');
          void refresh().catch(() => undefined);
        })
        .catch(() => {
          toast('通话录音上传失败', '可在云盘重新上传录音文件', 'danger');
        });
    };
    try {
      recorder.stop();
    } catch {
      /* ignore */
    }
  }, [toast, refresh]);

  const saveCallLog = useCallback(() => {
    const current = sessionRef.current;
    const meId = dataRef.current?.me?.id;
    if (!current || !meId) return;
    let outcome = outcomeRef.current;
    if (!outcome) {
      outcome = current.status === 'active' || answeredAtRef.current ? 'connected' : (current.role === 'caller' ? 'missed' : 'declined');
    }
    const duration = answeredAtRef.current ? Math.max(1, Math.round((Date.now() - answeredAtRef.current) / 1000)) : 0;
    const record = {
      id: current.callId,
      peerId: current.peerId,
      peerName: current.peerName,
      mode: current.mode,
      direction: current.role === 'caller' ? 'out' : 'in',
      outcome,
      duration,
      at: new Date().toISOString()
    };
    try {
      const key = `wepo.calllog.${meId}`;
      const raw = JSON.parse(localStorage.getItem(key) || '[]');
      const list = Array.isArray(raw) ? raw : [];
      list.unshift(record);
      localStorage.setItem(key, JSON.stringify(list.slice(0, 100)));
    } catch {
      /* ignore */
    }
    outcomeRef.current = '';
    answeredAtRef.current = 0;
  }, []);

  const cleanup = useCallback((withTone = false) => {
    desktop()?.clearCallAlert();
    if (withTone && !endToneRef.current) {
      endToneRef.current = true;
      playCallHangupTone();
    }
    stopCallTones();
    stopRecordingAndUpload();
    saveCallLog();
    localStreamRef.current?.getTracks().forEach((track) => track.stop());
    localStreamRef.current = null;
    setLocalStream(null);
    applySession(null);
    setSeconds(0);
    setMicOn(true);
    setCamOn(true);
  }, [stopRecordingAndUpload, saveCallLog]);

  const findDirectConversationId = (peerId: string) => {
    const current = dataRef.current;
    const meId = current?.me?.id;
    if (!current || !meId) return undefined;
    return current.conversations.find(
      (conv) => conv.type === 'direct' && conv.memberIds.includes(meId) && conv.memberIds.includes(peerId)
    )?.id;
  };

  /**
   * 未接来电卡片：与安卓端保持完全一致——仅主叫方在「对方不在线」或「90 秒无人接听」时发送；
   * 被叫拒接、主叫取消、忙线等情况不发送卡片。meta 字段与 App 端统一：
   * cardType / title / mode / reason(offline|timeout) / callId / callerId / callerName / callAt。
   */
  const sendMissedCallCard = useCallback(async (
    conversationId: string | undefined,
    peerId: string,
    mode: CallMode,
    reason: 'offline' | 'timeout',
    callId: string
  ) => {
    const convId = conversationId || findDirectConversationId(peerId);
    if (!convId) return;
    const me = dataRef.current?.me;
    try {
      await api.post(`/api/conversations/${convId}/messages`, {
        type: 'card',
        content: '未接来电',
        meta: {
          cardType: 'missed_call',
          title: '未接来电',
          mode,
          reason,
          callId,
          callerId: me?.id || '',
          callerName: me?.name || '',
          callAt: Date.now()
        },
        replyTo: null,
        clientId: crypto.randomUUID()
      });
    } catch {
      /* 未接来电卡片发送失败不阻塞通话收尾 */
    }
  }, []);

  // 来电/去电铃声：来电循环钟琴旋律，去电循环回铃音；接通或结束时立即停止
  useEffect(() => {
    if (!session) return undefined;
    if (session.status === 'incoming') return startIncomingRingtone();
    if (session.role === 'caller' && session.status === 'ringing') return startOutgoingRingtone();
    stopCallTones();
    return undefined;
  }, [session?.callId, session?.status, session?.role]);

  // 接通提示音：媒体真正连通（active）时播放一次
  useEffect(() => {
    if (!session) {
      connectedToneRef.current = false;
      return;
    }
    if (session.status === 'active' && !connectedToneRef.current) {
      connectedToneRef.current = true;
      playCallConnectedTone();
    }
  }, [session?.callId, session?.status]);

  // 手动通话录音：接通后由用户点击「录音」开始，停止或结束通话时自动保存到云盘
  const startCallRecording = () => {
    const current = sessionRef.current;
    if (!current || recorderRef.current) return;
    if (current.status !== 'active') {
      toast('暂时无法录音', '请等待通话接通后再开始录音', 'default');
      return;
    }
    if (typeof MediaRecorder === 'undefined') {
      toast('无法录音', '当前浏览器不支持录音', 'danger');
      return;
    }
    const local = localStreamRef.current;
    if (!local) return;
    try {
      const AudioCtor = window.AudioContext || (window as any).webkitAudioContext;
      const ctx = new AudioCtor();
      audioCtxRef.current = ctx;
      const dest = ctx.createMediaStreamDestination();
      ctx.createMediaStreamSource(new MediaStream(local.getAudioTracks())).connect(dest);
      const remote = Object.values(remoteStreamsRef.current)[0];
      if (remote && remote.getAudioTracks().length > 0) {
        ctx.createMediaStreamSource(new MediaStream(remote.getAudioTracks())).connect(dest);
      }
      const preferred = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4'].find(
        (type) => typeof MediaRecorder.isTypeSupported === 'function' && MediaRecorder.isTypeSupported(type)
      );
      const recorder = new MediaRecorder(dest.stream, preferred ? { mimeType: preferred } : undefined);
      recordChunksRef.current = [];
      recorder.ondataavailable = (event) => {
        if (event.data.size > 0) recordChunksRef.current.push(event.data);
      };
      recorder.start(1000);
      recorderRef.current = recorder;
      recordStartRef.current = Date.now();
      recordMetaRef.current = { peerName: current.peerName, mode: current.mode };
      setRecording(true);
      toast('已开始录音', '停止录音或结束通话后将自动保存到云盘', 'default');
    } catch {
      toast('无法录音', '麦克风被占用或未授权', 'danger');
    }
  };

  const toggleRecording = () => {
    if (recording) {
      stopRecordingAndUpload();
      toast('录音已停止', '正在保存录音到云盘', 'default');
    } else {
      startCallRecording();
    }
  };

  const roomId =
    session && (session.status === 'connecting' || session.status === 'active')
      ? `call-${session.callId}`
      : null;
  const { remoteStreams } = useRtcRoom(roomId, localStream);
  remoteStreamsRef.current = remoteStreams;

  useEffect(() => {
    return () => {
      localStreamRef.current?.getTracks().forEach((track) => track.stop());
      localStreamRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (!session || session.status !== 'active') return undefined;
    const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000);
    return () => window.clearInterval(timer);
  }, [session?.callId, session?.status]);

  useEffect(() => {
    if (!session || session.status !== 'connecting') return;
    if (Object.keys(remoteStreams).length === 0) return;
    outcomeRef.current = 'connected';
    answeredAtRef.current = Date.now();
    applySession({ ...session, status: 'active' });
  }, [remoteStreams, session?.callId, session?.status]);

  useEffect(() => {
    if (!session || session.status !== 'connecting') return;
    if (answeredAtRef.current === 0) answeredAtRef.current = Date.now();
  }, [session?.status]);

  useEffect(() => {
    if (!session || session.role !== 'caller' || session.status !== 'ringing') return undefined;
    const timer = window.setTimeout(() => {
      const current = sessionRef.current;
      sendWs({ type: 'call:end', to: session.peerId, callId: session.callId });
      void sendMissedCallCard(current?.conversationId, session.peerId, session.mode, 'timeout', session.callId);
      toast('无人接听', '对方 90 秒无人接听，已发送未接来电卡片提醒回电', 'default');
      outcomeRef.current = 'missed';
      cleanup(true);
    }, 90500);
    return () => window.clearTimeout(timer);
  }, [session?.callId, session?.role, session?.status, sendWs, toast, cleanup, sendMissedCallCard]);

  // 被叫长时间未处理时自动收起，避免振铃无限持续
  useEffect(() => {
    if (!session || session.status !== 'incoming') return undefined;
    const timer = window.setTimeout(() => {
      const current = sessionRef.current;
      if (!current) return;
      sendWs({ type: 'call:reject', to: current.peerId, callId: current.callId });
      cleanup(true);
    }, 95000);
    return () => window.clearTimeout(timer);
  }, [session?.callId, session?.status, sendWs, cleanup]);

  const beginMedia = async (mode: CallMode): Promise<CallMode | false> => {
    if (!navigator.mediaDevices?.getUserMedia) {
      toast('无法发起通话', '当前浏览器不支持音视频采集', 'danger');
      return false;
    }
    const setup = (stream: MediaStream, actualMode: CallMode): CallMode => {
      localStreamRef.current = stream;
      setLocalStream(stream);
      setMicOn(true);
      setCamOn(actualMode === 'video');
      return actualMode;
    };
    try {
      const stream = await navigator.mediaDevices.getUserMedia(callMediaConstraints(mode));
      return setup(stream, mode);
    } catch {
      if (mode === 'video') {
        // 摄像头未授权或不可用：仍允许语音通话，仅视频通话不可用
        try {
          const audioStream = await navigator.mediaDevices.getUserMedia(callMediaConstraints('audio'));
          toast('摄像头未授权', '已切换为语音通话，视频暂不可用', 'default');
          return setup(audioStream, 'audio');
        } catch {
          /* 继续走失败提示 */
        }
      }
      toast(
        '无法发起通话',
        mode === 'video' ? '请允许使用麦克风（摄像头未授权时仍可语音通话）' : '请允许使用麦克风',
        'danger'
      );
      return false;
    }
  };

  const startCall = useCallback(
    (peerId: string, peerName: string, mode: CallMode, conversationId?: string) => {
      if (sessionRef.current) {
        toast('正在通话中', '请先结束当前通话', 'default');
        return;
      }
      if (wsState !== 'online') {
        toast('无法发起通话', '实时连接尚未建立，请稍后重试', 'danger');
        return;
      }
      const user = dataRef.current?.users.find((item) => item.id === peerId);
      const convId = conversationId || findDirectConversationId(peerId);
      const callId = crypto.randomUUID();
      // 与安卓端一致：对方离线时不进入呼叫页，直接发送未接来电卡片提醒回电
      if (user && user.role !== 'bot' && !user.online) {
        void sendMissedCallCard(convId, peerId, mode, 'offline', callId);
        toast('对方当前离线', '已发送未接来电卡片提醒对方回电', 'default');
        return;
      }
      connectedToneRef.current = false;
      endToneRef.current = false;
      applySession({
        callId,
        peerId,
        peerName: user?.name || peerName,
        mode,
        role: 'caller',
        status: 'ringing',
        conversationId: convId
      });
      sendWs({ type: 'call:invite', to: peerId, callId, mode });
    },
    [sendWs, toast, wsState, sendMissedCallCard]
  );

  useEffect(() => {
    return onWsEvent((event) => {
      if (event.type === 'call:incoming') {
        if (sessionRef.current) {
          sendWs({ type: 'call:busy', to: event.from, callId: event.callId });
          return;
        }
        const fromId = String(event.from);
        const user = dataRef.current?.users.find((item) => item.id === fromId);
        connectedToneRef.current = false;
        endToneRef.current = false;
        applySession({
          callId: String(event.callId),
          peerId: fromId,
          peerName: user?.name || String(event.fromName || '同事'),
          mode: event.mode === 'audio' ? 'audio' : 'video',
          role: 'callee',
          status: 'incoming',
          conversationId: findDirectConversationId(fromId)
        });
        desktop()?.notifyIncomingCall({
          callId: String(event.callId),
          fromName: user?.name || String(event.fromName || '同事'),
          mode: event.mode === 'audio' ? 'audio' : 'video'
        });
        return;
      }
      if (!sessionRef.current || sessionRef.current.callId !== event.callId) return;
      if (event.type === 'call:accepted') {
        const current = sessionRef.current;
        beginMedia(current.mode).then((actualMode) => {
          if (!actualMode) {
            sendWs({ type: 'call:end', to: current.peerId, callId: current.callId });
            cleanup(true);
            return;
          }
          applySession({ ...current, mode: actualMode, status: 'connecting' });
        });
        return;
      }
      if (event.type === 'call:rejected') {
        toast('通话已拒绝', '对方拒绝了这次通话', 'default');
        outcomeRef.current = 'declined';
        cleanup(true);
        return;
      }
      if (event.type === 'call:busy') {
        toast('对方正在通话中', '请稍后再试', 'default');
        outcomeRef.current = 'missed';
        cleanup(true);
        return;
      }
      if (event.type === 'call:unavailable') {
        toast('无法接通', '对方当前不在线，已发送未接来电卡片提醒回电', 'danger');
        const current = sessionRef.current;
        outcomeRef.current = 'missed';
        if (current?.role === 'caller') {
          void sendMissedCallCard(current.conversationId, current.peerId, current.mode, 'offline', current.callId);
        }
        cleanup(true);
        return;
      }
      if (event.type === 'call:ended') {
        toast('通话已结束', undefined, 'default');
        if (answeredAtRef.current === 0) outcomeRef.current = 'missed';
        cleanup(true);
      }
    });
  }, [onWsEvent, sendWs, toast, cleanup, sendMissedCallCard]);

  const accept = async () => {
    const current = sessionRef.current;
    if (!current || current.role !== 'callee' || current.status !== 'incoming') return;
    const actualMode = await beginMedia(current.mode);
    if (!actualMode) {
      sendWs({ type: 'call:reject', to: current.peerId, callId: current.callId });
      cleanup(true);
      return;
    }
    applySession({ ...current, mode: actualMode, status: 'connecting' });
    sendWs({ type: 'call:accept', to: current.peerId, callId: current.callId });
  };

  const hangup = () => {
    const current = sessionRef.current;
    if (!current) return;
    if (current.status === 'incoming') {
      sendWs({ type: 'call:reject', to: current.peerId, callId: current.callId });
      outcomeRef.current = 'declined';
    } else if (current.role === 'caller' && current.status === 'ringing') {
      sendWs({ type: 'call:end', to: current.peerId, callId: current.callId });
      outcomeRef.current = 'canceled';
    } else {
      sendWs({ type: 'call:end', to: current.peerId, callId: current.callId });
      if (answeredAtRef.current === 0) outcomeRef.current = 'missed';
    }
    cleanup(true);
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

  const peerUser = session ? data?.users.find((item) => item.id === session.peerId) || null : null;
  const peerName = displayName(session?.peerName || peerUser?.name || '同事');
  const peerDept = peerUser ? data?.departments.find((item) => item.id === peerUser.deptId)?.name || '' : '';
  const peerLine = [peerUser?.title, peerDept].filter(Boolean).join(' · ');
  const peerVerified = isCouncilVerified(peerUser, data?.departments || []);
  const statusText = !session
    ? ''
    : session.status === 'ringing'
      ? '正在呼叫…'
      : session.status === 'connecting'
        ? '正在建立加密连接…'
        : formatDuration(seconds);

  return (
    <CallContext.Provider value={{ startCall }}>
      {children}
      {session ? (
        session.status === 'incoming' ? (
          <div className="call-layer incoming">
            <div className="call-incoming">
              <div className="call-incoming-glow" />
              <div className="call-incoming-top">
                <span className="call-kind-pill">
                  {session.mode === 'video' ? <Video size={13} /> : <Phone size={13} />}
                  {session.mode === 'video' ? '视频来电' : '语音来电'}
                </span>
              </div>
              <div className="call-incoming-center">
                <div className="call-pulse-avatar">
                  <span className="call-pulse-ring" />
                  <span className="call-pulse-ring second" />
                  <Avatar id={session.peerId} name={peerName} size={132} />
                </div>
                <strong className="call-peer-big">
                  {peerName}
                  {peerVerified ? (
                    <span className="call-verified" title="理事会认证"><BadgeCheck size={20} /></span>
                  ) : null}
                </strong>
                {peerLine ? <div className="call-peer-big-meta">{peerLine}</div> : null}
                <p className="call-incoming-tip">
                  邀请你进行{session.mode === 'video' ? '视频' : '语音'}通话
                </p>
                <span className="call-secure"><ShieldCheck size={12} /> 端到端加密 · P2P 音视频</span>
              </div>
              <div className="call-incoming-actions">
                <div className="call-incoming-action">
                  <button className="call-action reject" onClick={hangup} aria-label="拒绝">
                    <PhoneOff size={28} />
                  </button>
                  <span>拒绝</span>
                </div>
                <div className="call-incoming-action">
                  <button className="call-action accept" onClick={accept} aria-label="接听">
                    <Phone size={28} />
                  </button>
                  <span>接听</span>
                </div>
              </div>
            </div>
          </div>
        ) : (
          <div className={`call-layer ${session.mode}${session.status === 'active' ? ' active' : ''}`}>
            <div className="call-stage">
              <header className="call-head">
                <Avatar id={session.peerId} name={peerName} size={42} />
                <div className="call-peer-text">
                  <div className="call-peer-name">
                    <strong>{peerName}</strong>
                    {peerVerified ? (
                      <span className="call-verified" title="理事会认证"><BadgeCheck size={14} /></span>
                    ) : null}
                  </div>
                  {peerLine ? <span className="call-peer-sub">{peerLine}</span> : null}
                </div>
                <span className="call-kind-pill small">
                  {session.mode === 'video' ? '视频通话' : '语音通话'}
                </span>
                <span className="call-state">{statusText}</span>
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
                {session.mode === 'audio' || session.status !== 'active' ? (
                  <div className="call-hero">
                    <div className={`call-pulse-avatar${session.status === 'active' ? ' settled' : ''}`}>
                      {session.status !== 'active' ? <span className="call-pulse-ring" /> : null}
                      <Avatar id={session.peerId} name={peerName} size={132} />
                    </div>
                    <div className="call-hero-name">
                      {peerName}
                      {peerVerified ? (
                        <span className="call-verified" title="理事会认证"><BadgeCheck size={18} /></span>
                      ) : null}
                    </div>
                    {peerLine ? <div className="call-hero-meta">{peerLine}</div> : null}
                    <div className={`call-hero-status${session.mode === 'video' && session.status === 'active' ? ' overlay' : ''}`}>
                      {session.mode === 'video' && session.status === 'active' ? '对方已关闭摄像头' : statusText}
                    </div>
                    {session.status !== 'active' ? (
                      <span className="call-secure"><ShieldCheck size={12} /> 端到端加密 · P2P 音视频</span>
                    ) : null}
                    {recording ? (
                      <div className="call-rec-chip"><i /> 正在录音 · 停止或结束后自动保存到云盘</div>
                    ) : null}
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
                <div className="call-ctrl-wrap">
                  <button className={`call-ctrl${micOn ? '' : ' off'}`} onClick={toggleMic} aria-label="麦克风">
                    {micOn ? <Mic size={21} /> : <MicOff size={21} />}
                  </button>
                  <span>{micOn ? '麦克风' : '已静音'}</span>
                </div>
                {session.mode === 'video' ? (
                  <div className="call-ctrl-wrap">
                    <button className={`call-ctrl${camOn ? '' : ' off'}`} onClick={toggleCam} aria-label="摄像头">
                      {camOn ? <Video size={21} /> : <VideoOff size={21} />}
                    </button>
                    <span>{camOn ? '摄像头' : '已关闭'}</span>
                  </div>
                ) : null}
                <div className="call-ctrl-wrap">
                  <button
                    className={`call-ctrl${recording ? ' active' : ''}`}
                    onClick={toggleRecording}
                    aria-label={recording ? '停止录音' : '录音'}
                  >
                    <Circle size={20} fill={recording ? 'currentColor' : 'none'} />
                  </button>
                  <span>{recording ? '停止录音' : '录音'}</span>
                </div>
                <div className="call-ctrl-wrap">
                  <button className="call-ctrl hangup" onClick={hangup} aria-label="挂断">
                    <PhoneOff size={22} />
                  </button>
                  <span>挂断</span>
                </div>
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
