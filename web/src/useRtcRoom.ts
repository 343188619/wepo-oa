import { useEffect, useRef, useState } from 'react';
import { api } from './api';
import { useApp } from './store';

const FALLBACK_ICE_SERVERS: RTCIceServer[] = [
  { urls: ['stun:stun.l.google.com:19302', 'stun:stun.cloudflare.com:3478'] },
  { urls: ['stun:stun.miwifi.com:3478', 'stun:stun.qq.com:3478'] }
];

/** 音视频通话采集约束：720p/30fps 高清画面 + 语音优化音频，避免默认 480p 导致画面模糊。 */
export function callMediaConstraints(mode: 'audio' | 'video'): MediaStreamConstraints {
  const audio: MediaTrackConstraints = {
    echoCancellation: true,
    noiseSuppression: true,
    autoGainControl: true,
    channelCount: 1,
    sampleRate: 48000
  };
  if (mode === 'audio') return { audio };
  return {
    audio,
    video: {
      width: { ideal: 1280 },
      height: { ideal: 720 },
      frameRate: { ideal: 30, max: 30 },
      facingMode: 'user'
    }
  };
}

/** 提高编码码率与帧率上限，并设置内容提示，显著改善视频清晰度与流畅度。 */
export async function tuneRtcSenders(pc: RTCPeerConnection) {
  for (const sender of pc.getSenders()) {
    const track = sender.track;
    if (!track) continue;
    try {
      const params = sender.getParameters();
      if (!params.encodings || params.encodings.length === 0) params.encodings = [{}];
      if (track.kind === 'video') {
        params.encodings[0].maxBitrate = 2_000_000;
        params.encodings[0].maxFramerate = 30;
        params.encodings[0].scaleResolutionDownBy = 1;
        params.degradationPreference = 'balanced';
        try { track.contentHint = 'motion'; } catch { /* ignore */ }
      } else if (track.kind === 'audio') {
        params.encodings[0].maxBitrate = 64_000;
        try { track.contentHint = 'speech'; } catch { /* ignore */ }
      }
      await sender.setParameters(params);
    } catch {
      /* 部分旧内核不支持 setParameters 时忽略 */
    }
  }
}

export function useRtcRoom(roomId: string | null, localStream: MediaStream | null) {
  const { sendWs, onWsEvent, wsState } = useApp();
  const [remoteStreams, setRemoteStreams] = useState<Record<string, MediaStream>>({});
  const [states, setStates] = useState<Record<string, 'connecting' | 'connected' | 'failed'>>({});
  const [iceServers, setIceServers] = useState<RTCIceServer[]>(FALLBACK_ICE_SERVERS);
  const [iceReady, setIceReady] = useState(false);

  useEffect(() => {
    let alive = true;
    api.get<{ iceServers?: RTCIceServer[] }>('/api/rtc/ice')
      .then((result) => {
        if (alive && Array.isArray(result.iceServers) && result.iceServers.length) {
          setIceServers(result.iceServers);
        }
      })
      .catch(() => undefined)
      .finally(() => { if (alive) setIceReady(true); });
    return () => { alive = false; };
  }, []);
  const [ended, setEnded] = useState(false);
  const pcsRef = useRef(new Map<string, RTCPeerConnection>());
  const pendingIceRef = useRef(new Map<string, RTCIceCandidateInit[]>());
  const remoteStreamsRef = useRef(new Map<string, MediaStream>());

  const flushIce = async (peerId: string, pc: RTCPeerConnection) => {
    const pending = pendingIceRef.current.get(peerId) || [];
    pendingIceRef.current.delete(peerId);
    for (const candidate of pending) {
      try {
        await pc.addIceCandidate(candidate);
      } catch {
        /* ignore */
      }
    }
  };

  useEffect(() => {
    if (!roomId || !localStream || wsState !== 'online' || !iceReady) return;
    let cancelled = false;
    setEnded(false);

    const pcs = pcsRef.current;
    pcs.forEach((pc) => pc.close());
    pcs.clear();
    pendingIceRef.current.clear();
    remoteStreamsRef.current.clear();
    setRemoteStreams({});
    setStates({});

    const createPeer = (peerId: string, initiator: boolean) => {
      if (cancelled) return null;
      const existed = pcs.get(peerId);
      if (existed) return existed;
      const pc = new RTCPeerConnection({
        iceServers,
        iceCandidatePoolSize: 2,
        bundlePolicy: 'max-bundle',
        rtcpMuxPolicy: 'require'
      });
      pcs.set(peerId, pc);
      setStates((prev) => ({ ...prev, [peerId]: 'connecting' }));
      localStream.getTracks().forEach((track) => pc.addTrack(track, localStream));
      void tuneRtcSenders(pc);

      pc.onicecandidate = (event) => {
        if (event.candidate) {
          sendWs({ type: 'rtc:ice', roomId, to: peerId, candidate: event.candidate.toJSON() });
        }
      };
      pc.ontrack = (event) => {
        let stream = remoteStreamsRef.current.get(peerId);
        if (!stream) {
          stream = new MediaStream();
          remoteStreamsRef.current.set(peerId, stream);
        }
        stream.addTrack(event.track);
        setRemoteStreams((prev) => ({ ...prev, [peerId]: stream! }));
      };
      let disconnectedSince = 0;
      let restartAttempts = 0;
      let restartTimer: number | undefined;
      const scheduleIceRestart = () => {
        if (cancelled || pc.signalingState === 'closed' || restartTimer !== undefined) return;
        if (restartAttempts >= 4) return;
        restartTimer = window.setTimeout(() => {
          restartTimer = undefined;
          if (pc.connectionState === 'connected' || pc.connectionState === 'closed') return;
          restartAttempts += 1;
          try {
            pc.restartIce();
          } catch {
            /* 旧 WebView 可能不支持 restartIce，下面用重新协商兜底 */
          }
          if (initiator) {
            pc.createOffer({ iceRestart: true })
              .then((offer) => pc.setLocalDescription(offer))
              .then(() => {
                void tuneRtcSenders(pc);
                if (pc.localDescription) {
                  sendWs({ type: 'rtc:offer', roomId, to: peerId, sdp: pc.localDescription.toJSON() });
                }
              })
              .catch(() => undefined);
          }
        }, 2500);
      };
      pc.onconnectionstatechange = () => {
        const state = pc.connectionState;
        setStates((prev) => ({
          ...prev,
          [peerId]: state === 'connected' ? 'connected' : state === 'failed' ? 'failed' : 'connecting'
        }));
        if (state === 'connected') {
          disconnectedSince = 0;
          restartAttempts = 0;
          if (restartTimer !== undefined) window.clearTimeout(restartTimer);
          restartTimer = undefined;
        } else if (state === 'disconnected' || state === 'failed') {
          if (!disconnectedSince) disconnectedSince = Date.now();
          if (state === 'failed' || Date.now() - disconnectedSince >= 8000) scheduleIceRestart();
        }
      };
      const watchdog = window.setInterval(() => {
        if (pc.connectionState === 'disconnected' && Date.now() - disconnectedSince >= 12000) {
          scheduleIceRestart();
        }
      }, 4000);
      const closePeer = () => {
        window.clearInterval(watchdog);
        if (restartTimer !== undefined) window.clearTimeout(restartTimer);
      };
      pc.addEventListener('close', closePeer);

      if (initiator) {
        pc.createOffer()
          .then((offer) => pc.setLocalDescription(offer))
          .then(() => {
            void tuneRtcSenders(pc);
            if (pc.localDescription) {
              sendWs({ type: 'rtc:offer', roomId, to: peerId, sdp: pc.localDescription.toJSON() });
            }
          })
          .catch(() => undefined);
      }
      return pc;
    };

    const unsubscribe = onWsEvent(async (event) => {
      if (event.roomId !== roomId) {
        if (event.type === 'meeting:ended') setEnded(true);
        return;
      }
      try {
        if (event.type === 'rtc:peers') {
          for (const peerId of event.peers || []) createPeer(peerId, true);
        } else if (event.type === 'rtc:peer-joined') {
          createPeer(event.userId, false);
        } else if (event.type === 'rtc:peer-left') {
          const pc = pcs.get(event.userId);
          if (pc) pc.close();
          pcs.delete(event.userId);
          pendingIceRef.current.delete(event.userId);
          remoteStreamsRef.current.delete(event.userId);
          setRemoteStreams((prev) => {
            const next = { ...prev };
            delete next[event.userId];
            return next;
          });
          setStates((prev) => {
            const next = { ...prev };
            delete next[event.userId];
            return next;
          });
        } else if (event.type === 'rtc:offer') {
          const pc = createPeer(event.from, false);
          if (!pc) return;
          await pc.setRemoteDescription(new RTCSessionDescription(event.sdp));
          await flushIce(event.from, pc);
          const answer = await pc.createAnswer();
          await pc.setLocalDescription(answer);
          void tuneRtcSenders(pc);
          if (pc.localDescription) {
            sendWs({ type: 'rtc:answer', roomId, to: event.from, sdp: pc.localDescription.toJSON() });
          }
        } else if (event.type === 'rtc:answer') {
          const pc = pcs.get(event.from);
          if (pc && pc.signalingState !== 'stable') {
            await pc.setRemoteDescription(new RTCSessionDescription(event.sdp));
            await flushIce(event.from, pc);
          }
        } else if (event.type === 'rtc:ice') {
          const pc = pcs.get(event.from);
          if (pc && event.candidate) {
            if (!pc.remoteDescription) {
              const queue = pendingIceRef.current.get(event.from) || [];
              queue.push(event.candidate);
              pendingIceRef.current.set(event.from, queue);
            } else {
              try {
                await pc.addIceCandidate(event.candidate);
              } catch {
                /* 候选到达顺序可能晚于远端描述 */
              }
            }
          }
        } else if (event.type === 'meeting:ended') {
          setEnded(true);
        }
      } catch (error) {
        console.error('[wepo] RTC 信令处理失败', error);
      }
    });

    sendWs({ type: 'rtc:join', roomId });

    return () => {
      cancelled = true;
      unsubscribe();
      sendWs({ type: 'rtc:leave', roomId });
      pcs.forEach((pc) => pc.close());
      pcs.clear();
    };
  }, [roomId, localStream, sendWs, onWsEvent, wsState, iceReady, iceServers]);

  const replaceVideoTrack = async (track: MediaStreamTrack | null) => {
    for (const [peerId, pc] of pcsRef.current) {
      const videoSender = pc.getSenders().find((item) => item.track?.kind === 'video');
      if (videoSender) {
        await videoSender.replaceTrack(track).catch(() => undefined);
        await tuneRtcSenders(pc);
        continue;
      }
      const idleSender = pc.getSenders().find((item) => !item.track);
      if (idleSender) {
        await idleSender.replaceTrack(track).catch(() => undefined);
        continue;
      }
      if (!track) continue;
      try {
        pc.addTransceiver(track, { direction: 'sendrecv' });
        const offer = await pc.createOffer();
        await pc.setLocalDescription(offer);
        if (pc.localDescription) {
          sendWs({ type: 'rtc:offer', roomId, to: peerId, sdp: pc.localDescription.toJSON() });
        }
      } catch {
        /* 重新协商失败时保留原视频轨 */
      }
    }
  };

  return { remoteStreams, states, ended, replaceVideoTrack };
}
