import { fetchBlob } from './api';
import { desktop } from './desktop';

let audioCtx: AudioContext | null = null;

function context(): AudioContext | null {
  try {
    const Ctor = window.AudioContext || (window as any).webkitAudioContext;
    if (!Ctor) return null;
    if (!audioCtx) audioCtx = new Ctor();
    if (audioCtx.state === 'suspended') void audioCtx.resume();
    return audioCtx;
  } catch {
    return null;
  }
}

/** 用 WebAudio 合成提示音，避免依赖外部音频文件。 */
export function playTone(frequency: number, duration = 0.18, offset = 0, volume = 0.14, type: OscillatorType = 'sine') {
  const ctx = context();
  if (!ctx) return;
  try {
    const start = ctx.currentTime + offset;
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(frequency, start);
    gain.gain.setValueAtTime(0, start);
    gain.gain.linearRampToValueAtTime(volume, start + 0.015);
    gain.gain.exponentialRampToValueAtTime(0.0001, start + duration);
    osc.connect(gain).connect(ctx.destination);
    osc.start(start);
    osc.stop(start + duration + 0.02);
  } catch {
    /* 忽略音频播放异常 */
  }
}

/** 多标签页去重：同一时刻只允许一个标签页播放提示音。 */
function claimPlayback(tag: string, windowMs = 1500) {
  try {
    const key = `wepo.sound.${tag}`;
    const last = Number(localStorage.getItem(key) || 0);
    if (Date.now() - last < windowMs) return false;
    localStorage.setItem(key, String(Date.now()));
  } catch {
    /* ignore */
  }
  return true;
}

export function playMessageSound() {
  if (!claimPlayback('message')) return;
  playTone(880, 0.12, 0, 0.1);
  playTone(1174, 0.16, 0.1, 0.1);
}

export function playDingFallback() {
  [0, 0.28, 0.56, 0.84].forEach((offset) => {
    playTone(740, 0.2, offset, 0.2, 'triangle');
    playTone(988, 0.2, offset + 0.1, 0.18, 'triangle');
  });
}

/** 播放 DING 在线语音播报；失败时回退到合成警报音。 */
export async function playDingSpeech(text: string) {
  if (!claimPlayback('ding', 1800)) return;
  try {
    const blob = await fetchBlob('/api/tts/ding', { method: 'POST', body: { text } });
    const url = URL.createObjectURL(blob);
    const audio = new Audio(url);
    audio.volume = 1;
    const cleanup = () => URL.revokeObjectURL(url);
    audio.onended = cleanup;
    audio.onerror = () => {
      cleanup();
      playDingFallback();
    };
    await audio.play();
  } catch {
    playDingFallback();
  }
}

/** 首次用户交互时解锁 AudioContext，确保来电/呼叫铃声能正常播放。 */
if (typeof window !== 'undefined') {
  const unlock = () => {
    context();
    window.removeEventListener('pointerdown', unlock);
    window.removeEventListener('keydown', unlock);
  };
  window.addEventListener('pointerdown', unlock, { passive: true });
  window.addEventListener('keydown', unlock);
}

type CallNote = { freq: number; startMs: number; durMs: number; gain?: number };

function playCallNote(ctx: AudioContext, baseTime: number, note: CallNote, master: number) {
  try {
    const start = baseTime + note.startMs / 1000;
    const dur = Math.max(0.05, note.durMs / 1000);
    const peak = master * (note.gain ?? 1);
    const osc = ctx.createOscillator();
    const harmonic = ctx.createOscillator();
    const harmonicGain = ctx.createGain();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(note.freq, start);
    harmonic.type = 'sine';
    harmonic.frequency.setValueAtTime(note.freq * 2, start);
    harmonicGain.gain.setValueAtTime(0.16, start);
    gain.gain.setValueAtTime(0.0001, start);
    gain.gain.exponentialRampToValueAtTime(Math.max(0.0002, peak), start + 0.012);
    gain.gain.exponentialRampToValueAtTime(0.0001, start + dur);
    osc.connect(gain);
    harmonic.connect(harmonicGain).connect(gain);
    gain.connect(ctx.destination);
    osc.start(start);
    harmonic.start(start);
    osc.stop(start + dur + 0.03);
    harmonic.stop(start + dur + 0.03);
  } catch {
    /* 忽略音频播放异常 */
  }
}

// 与安卓端 CallTones 一致的合成提示音：来电铃声、去电回铃、接通、挂断
const INCOMING_NOTES: CallNote[] = [
  { freq: 659.25, startMs: 0, durMs: 520, gain: 0.92 },
  { freq: 783.99, startMs: 280, durMs: 560, gain: 0.78 },
  { freq: 1046.5, startMs: 560, durMs: 820, gain: 0.95 },
  { freq: 987.77, startMs: 1180, durMs: 520, gain: 0.55 },
  { freq: 783.99, startMs: 1480, durMs: 620, gain: 0.68 },
  { freq: 659.25, startMs: 2060, durMs: 640, gain: 0.72 },
  { freq: 587.33, startMs: 2440, durMs: 520, gain: 0.52 },
  { freq: 523.25, startMs: 2800, durMs: 940, gain: 0.66 },
  { freq: 261.63, startMs: 560, durMs: 1500, gain: 0.28 },
  { freq: 196, startMs: 2440, durMs: 1400, gain: 0.22 }
];
const OUTGOING_NOTES: CallNote[] = [
  { freq: 523.25, startMs: 0, durMs: 440, gain: 0.62 },
  { freq: 783.99, startMs: 300, durMs: 660, gain: 0.54 },
  { freq: 261.63, startMs: 300, durMs: 700, gain: 0.2 }
];
const CONNECTED_NOTES: CallNote[] = [
  { freq: 659.25, startMs: 0, durMs: 300, gain: 0.92 },
  { freq: 880, startMs: 150, durMs: 540, gain: 0.86 },
  { freq: 440, startMs: 150, durMs: 520, gain: 0.28 }
];
const HANGUP_NOTES: CallNote[] = [
  { freq: 783.99, startMs: 0, durMs: 300, gain: 0.86 },
  { freq: 587.33, startMs: 160, durMs: 540, gain: 0.78 },
  { freq: 392, startMs: 160, durMs: 520, gain: 0.24 }
];

let activeRingStop: (() => void) | null = null;

function stopActiveRingtone() {
  if (activeRingStop) {
    try { activeRingStop(); } catch { /* ignore */ }
    activeRingStop = null;
  }
}

function loopCallNotes(notes: CallNote[], loopMs: number, master: number) {
  stopActiveRingtone();
  const ctx = context();
  if (!ctx) return () => undefined;
  let stopped = false;
  const tick = () => {
    if (stopped || !ctx) return;
    const base = ctx.currentTime + 0.03;
    notes.forEach((note) => playCallNote(ctx, base, note, master));
  };
  tick();
  const timer = window.setInterval(tick, loopMs);
  const stop = () => {
    if (stopped) return;
    stopped = true;
    window.clearInterval(timer);
    if (activeRingStop === stop) activeRingStop = null;
  };
  activeRingStop = stop;
  return stop;
}

/** 来电铃声：温润钟琴质感的分解旋律循环播放。 */
export function startIncomingRingtone() {
  if (!claimPlayback('ring', 3000)) return () => undefined;
  try { navigator.vibrate?.([420, 260, 420, 900]); } catch { /* ignore */ }
  return loopCallNotes(INCOMING_NOTES, 3800, 0.16);
}

/** 去电回铃音：C5→G5 上行双音循环播放。 */
export function startOutgoingRingtone() {
  if (!claimPlayback('ringback', 1800)) return () => undefined;
  return loopCallNotes(OUTGOING_NOTES, 1500, 0.14);
}

/** 停止所有通话铃声。 */
export function stopCallTones() {
  stopActiveRingtone();
  try { navigator.vibrate?.(0); } catch { /* ignore */ }
}

/** 接通提示音（单次）。 */
export function playCallConnectedTone() {
  stopCallTones();
  const ctx = context();
  if (!ctx) return;
  const base = ctx.currentTime + 0.02;
  CONNECTED_NOTES.forEach((note) => playCallNote(ctx, base, note, 0.18));
}

/** 挂断 / 拒绝提示音（单次）。 */
export function playCallHangupTone() {
  stopCallTones();
  const ctx = context();
  if (!ctx) return;
  const base = ctx.currentTime + 0.02;
  HANGUP_NOTES.forEach((note) => playCallNote(ctx, base, note, 0.18));
}

/** 兼容旧调用：来电/呼叫振铃音，返回停止函数。 */
export function startRingtone() {
  return startIncomingRingtone();
}

export function notifyPermission(): NotificationPermission | 'unsupported' {
  if (typeof Notification === 'undefined') return 'unsupported';
  return Notification.permission;
}

export async function requestNotifyPermission(): Promise<NotificationPermission | 'unsupported'> {
  if (typeof Notification === 'undefined') return 'unsupported';
  if (Notification.permission === 'granted') return 'granted';
  try {
    return await Notification.requestPermission();
  } catch {
    return Notification.permission;
  }
}

const desktopNotificationHandlers = new Map<string, () => void>();
let desktopNotificationBound = false;

function bindDesktopNotificationClicks() {
  if (desktopNotificationBound) return;
  const bridge = desktop();
  if (!bridge?.onNotificationClick) return;
  desktopNotificationBound = true;
  bridge.onNotificationClick((id) => {
    const handler = desktopNotificationHandlers.get(id);
    desktopNotificationHandlers.delete(id);
    try {
      handler?.();
    } catch {
      /* ignore */
    }
  });
}

export function showBrowserNotification(title: string, body?: string, onClick?: () => void) {
  const bridge = desktop();
  if (bridge?.showNotification) {
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`;
    if (onClick) desktopNotificationHandlers.set(id, onClick);
    bindDesktopNotificationClicks();
    try {
      bridge.showNotification({ id, title, body: body || '' });
    } catch {
      /* ignore */
    }
    return;
  }
  if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
  try {
    const notification = new Notification(title, {
      body: body || '',
      icon: '/wepo-mark.png',
      tag: title + (body || ''),
      renotify: true
    } as NotificationOptions);
    notification.onclick = () => {
      window.focus();
      notification.close();
      onClick?.();
    };
    window.setTimeout(() => notification.close(), 12000);
  } catch {
    /* 某些浏览器仅支持 ServiceWorker 通知，忽略 */
  }
}
