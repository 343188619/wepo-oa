import { useId } from 'react';

/** 常任理事会官方认证蓝 V 徽章（花瓣形印章 + 白色勾选）。 */
export function BlueVSeal({ size = 22, className = '' }: { size?: number; className?: string }) {
  const id = useId().replace(/:/g, '');
  const lobes = 16;
  const points: string[] = [];
  for (let i = 0; i < lobes * 2; i += 1) {
    const angle = (Math.PI * i) / lobes - Math.PI / 2;
    const radius = i % 2 === 0 ? 15 : 13.15;
    points.push(`${(16 + Math.cos(angle) * radius).toFixed(2)},${(16 + Math.sin(angle) * radius).toFixed(2)}`);
  }
  return (
    <svg
      className={`blue-v-seal ${className}`}
      width={size}
      height={size}
      viewBox="0 0 32 32"
      aria-hidden="true"
    >
      <defs>
        <linearGradient id={`bv-${id}`} x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="#56b8ff" />
          <stop offset="48%" stopColor="#1e7dff" />
          <stop offset="100%" stopColor="#0b4fd8" />
        </linearGradient>
        <linearGradient id={`bv-hi-${id}`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#ffffff" stopOpacity="0.6" />
          <stop offset="70%" stopColor="#ffffff" stopOpacity="0" />
        </linearGradient>
      </defs>
      <polygon points={points.join(' ')} fill={`url(#bv-${id})`} />
      <circle cx="16" cy="16" r="12.2" fill="none" stroke="rgba(255,255,255,0.48)" strokeWidth="0.9" />
      <circle cx="16" cy="16" r="10.2" fill={`url(#bv-hi-${id})`} />
      <path
        d="M10.7 16.4l3.5 3.5 7.1-7.3"
        fill="none"
        stroke="#ffffff"
        strokeWidth="2.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

export function VerifiedBadge({
  label = '常任理事会官方认证',
  size = 22,
  tone = 'dark',
  compact = false,
  className = ''
}: {
  label?: string;
  size?: number;
  tone?: 'dark' | 'light';
  compact?: boolean;
  className?: string;
}) {
  return (
    <span className={`verified-badge tone-${tone}${compact ? ' compact' : ''} ${className}`} title="常任理事会官方认证">
      <BlueVSeal size={size} />
      <span className="verified-badge-copy">
        {!compact ? <em>OFFICIAL VERIFIED</em> : null}
        <strong>{label}</strong>
      </span>
    </span>
  );
}
