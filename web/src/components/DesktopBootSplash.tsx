import { useCallback, useEffect, useRef, useState } from 'react';
import { desktop, launchInfoSync } from '../desktop';
import { VerifiedBadge } from './OfficialBadge';

const PHASES = [
  'INITIALIZING SECURE KERNEL',
  'SYNCHRONIZING GLOBAL NODES',
  'ESTABLISHING REALTIME CHANNEL',
  'LOADING INTELLIGENT WORKSPACE',
  'WELCOME TO WEPO'
];
const PHASE_LABELS = ['初始化安全内核', '同步全球节点', '建立实时协同通道', '载入智能办公中枢', '欢迎进入维科办公'];

/**
 * 桌面客户端完全冷启动动画：全球视野 · 国际感 · 政务感。
 * 仅在非 --hidden 的冷启动且客户端设置开启启动动画时展示。
 */
export default function DesktopBootSplash() {
  const launch = launchInfoSync();
  const enabled = Boolean(desktop() && launch && launch.coldStart && launch.splashEnabled !== false);
  const [visible, setVisible] = useState(enabled);
  const [leaving, setLeaving] = useState(false);
  const [progress, setProgress] = useState(0);
  const startRef = useRef(0);
  const finishedRef = useRef(false);
  const timersRef = useRef<number[]>([]);
  const rafRef = useRef(0);

  const beginLeave = useCallback(() => {
    if (finishedRef.current) return;
    finishedRef.current = true;
    setLeaving(true);
    const timer = window.setTimeout(() => {
      setVisible(false);
      try {
        document.documentElement.classList.remove('wepo-cold-boot');
      } catch {
        /* ignore */
      }
    }, 820);
    timersRef.current.push(timer);
  }, []);

  useEffect(() => {
    if (!enabled) {
      try {
        document.documentElement.classList.remove('wepo-cold-boot');
      } catch {
        /* ignore */
      }
      return undefined;
    }
    const started = performance.now();
    startRef.current = started;
    const duration = 3050;
    const tick = (now: number) => {
      const t = Math.min(1, Math.max(0, (now - started) / duration));
      const eased = t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
      setProgress(Math.min(100, Math.round(eased * 100)));
      if (t < 1) rafRef.current = requestAnimationFrame(tick);
    };
    rafRef.current = requestAnimationFrame(tick);
    const leaveTimer = window.setTimeout(beginLeave, 3300);
    timersRef.current.push(leaveTimer);
    const cleanupTimers = timersRef.current;
    return () => {
      cancelAnimationFrame(rafRef.current);
      cleanupTimers.forEach((id) => window.clearTimeout(id));
      timersRef.current = [];
    };
  }, [enabled, beginLeave]);

  if (!visible) return null;

  const onSkip = () => {
    if (!startRef.current || performance.now() - startRef.current < 520) return;
    beginLeave();
  };
  const phaseIndex = Math.min(
    PHASES.length - 1,
    Math.floor((progress / 100) * PHASES.length + 0.0001)
  );
  const padded = String(progress).padStart(3, '0');
  const versionLabel = launch?.versionName ? `CLIENT v${launch.versionName}` : 'CLIENT';

  return (
    <div
      className={`wds${leaving ? ' is-leaving' : ''}`}
      role="status"
      aria-label="WEPO 维科办公启动中"
      onClick={onSkip}
    >
      <div className="wds-bg" aria-hidden="true">
        <div className="wds-aurora wds-aurora-a" />
        <div className="wds-aurora wds-aurora-b" />
        <div className="wds-grid" />
        <div className="wds-scan" />
        <div className="wds-vignette" />
        <div className="wds-beam" />
      </div>

      <div className="wds-hud wds-hud-tl">
        <span className="wds-hud-mark">WEPO</span>
        <span className="wds-hud-line" />
        <span>INTERNAL OS / 全球协同中枢</span>
      </div>
      <div className="wds-hud wds-hud-tr">
        <i className="wds-live-dot" />
        <span>SECURE CHANNEL</span>
        <span className="wds-hud-sep">/</span>
        <span>LIVE</span>
      </div>
      <div className="wds-rail wds-rail-left">GLOBAL GOVERNANCE · DIGITAL SILK ROAD · 2026</div>
      <div className="wds-rail wds-rail-right">常任理事会 · 官方认证 · WEPO 维科办公</div>

      <div className="wds-corner wds-c1" />
      <div className="wds-corner wds-c2" />
      <div className="wds-corner wds-c3" />
      <div className="wds-corner wds-c4" />

      <div className="wds-stage">
        <div className="wds-globe" aria-hidden="true">
          <div className="wds-globe-glow" />
          <svg viewBox="0 0 520 520" className="wds-globe-svg">
            <defs>
              <radialGradient id="wds-sphere" cx="42%" cy="36%" r="68%">
                <stop offset="0%" stopColor="rgba(125,247,163,0.20)" />
                <stop offset="45%" stopColor="rgba(23,109,124,0.16)" />
                <stop offset="100%" stopColor="rgba(8,16,20,0)" />
              </radialGradient>
              <linearGradient id="wds-ring" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0%" stopColor="#7df7a3" stopOpacity="0.9" />
                <stop offset="55%" stopColor="#7df7a3" stopOpacity="0.16" />
                <stop offset="100%" stopColor="#ffffff" stopOpacity="0" />
              </linearGradient>
              <linearGradient id="wds-gold" x1="0" y1="0" x2="1" y2="0">
                <stop offset="0%" stopColor="#d8c28c" stopOpacity="0" />
                <stop offset="50%" stopColor="#e7d5a8" stopOpacity="0.9" />
                <stop offset="100%" stopColor="#d8c28c" stopOpacity="0" />
              </linearGradient>
            </defs>
            <circle cx="260" cy="260" r="214" fill="none" stroke="rgba(255,255,255,0.06)" strokeWidth="1" />
            <circle cx="260" cy="260" r="184" fill="none" stroke="rgba(125,247,163,0.18)" strokeWidth="1" strokeDasharray="2 10" className="wds-rot-slow" />
            <circle cx="260" cy="260" r="168" fill="url(#wds-sphere)" />
            <circle cx="260" cy="260" r="168" fill="none" stroke="url(#wds-ring)" strokeWidth="1.4" />
            <g className="wds-lat">
              <ellipse cx="260" cy="260" rx="168" ry="42" />
              <ellipse cx="260" cy="260" rx="168" ry="86" />
              <ellipse cx="260" cy="260" rx="168" ry="128" />
              <ellipse cx="260" cy="260" rx="168" ry="166" />
            </g>
            <g className="wds-mer">
              <ellipse className="wds-meridian m1" cx="260" cy="260" rx="168" ry="168" />
              <ellipse className="wds-meridian m2" cx="260" cy="260" rx="168" ry="168" />
              <ellipse className="wds-meridian m3" cx="260" cy="260" rx="168" ry="168" />
              <ellipse className="wds-meridian m4" cx="260" cy="260" rx="168" ry="168" />
            </g>
            <g className="wds-orbits">
              <ellipse cx="260" cy="260" rx="236" ry="66" transform="rotate(-18 260 260)" stroke="rgba(125,247,163,0.32)" strokeDasharray="96 14 4 14" />
              <ellipse cx="260" cy="260" rx="210" ry="44" transform="rotate(24 260 260)" stroke="rgba(255,255,255,0.16)" strokeDasharray="40 12" />
              <circle r="3.2" fill="#7df7a3">
                <animateMotion dur="11s" repeatCount="indefinite" path="M24,260 A236,66 -18 1 1 496,260 A236,66 -18 1 1 24,260" />
              </circle>
              <circle r="2.4" fill="#cfe9ff">
                <animateMotion dur="16s" repeatCount="indefinite" path="M50,260 A210,44 24 1 1 470,260 A210,44 24 1 1 50,260" />
              </circle>
            </g>
            <g className="wds-hubs">
              <circle cx="152" cy="206" r="2.6" />
              <circle cx="342" cy="178" r="2.2" />
              <circle cx="372" cy="300" r="2.6" />
              <circle cx="196" cy="334" r="2.2" />
              <circle cx="284" cy="248" r="2.8" className="wds-hub-core" />
              <path d="M152 206 L284 248 L372 300 M342 178 L284 248 L196 334" />
            </g>
          </svg>
          <div className="wds-horizon" />
        </div>

        <div className="wds-wordmark">
          <div className="wds-seal">
            <VerifiedBadge label="常任理事会 · 官方认证" size={20} tone="dark" compact />
          </div>
          <h1 className="wds-title" aria-label="WEPO">
            <span>W</span>
            <span>E</span>
            <span>P</span>
            <span>O</span>
          </h1>
          <div className="wds-cn">维科办公</div>
          <div className="wds-rule">
            <i />
            <b>◆</b>
            <i />
          </div>
          <p className="wds-sub">GLOBAL VISION · INTELLIGENT COLLABORATION</p>
          <p className="wds-sub-cn">链接全球 · 智汇办公 · 以科学与教育激发积极变革</p>
        </div>
      </div>

      <div className="wds-bottom">
        <div className="wds-progress-head">
          <div className="wds-phase">
            <span className="wds-phase-en">{PHASES[phaseIndex]}</span>
            <span className="wds-phase-cn">{PHASE_LABELS[phaseIndex]}</span>
          </div>
          <div className="wds-percent">
            {padded}
            <em>%</em>
          </div>
        </div>
        <div className="wds-bar">
          <i style={{ width: `${progress}%` }} />
          <b style={{ left: `${progress}%` }} />
        </div>
        <div className="wds-meta">
          <span>WEPO INTERNAL OS</span>
          <span>{versionLabel}</span>
          <span>SECURE · ALWAYS ONLINE</span>
        </div>
      </div>

      <div className="wds-skip">
        <span>点击任意处进入</span>
      </div>
    </div>
  );
}
