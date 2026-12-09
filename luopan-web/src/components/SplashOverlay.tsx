import { useEffect, useState } from 'react';

interface SplashOverlayProps {
  readonly onDone: () => void;
}

export default function SplashOverlay({ onDone }: SplashOverlayProps) {
  const [fading, setFading] = useState(false);

  useEffect(() => {
    const firstKey = 'luopan-web.seen-splash.v1';
    let isFirst = true;
    try {
      isFirst = window.localStorage.getItem(firstKey) !== '1';
      window.localStorage.setItem(firstKey, '1');
    } catch {
      // ignore
    }
    const holdMs = isFirst ? 2100 : 1200;
    const t1 = window.setTimeout(() => setFading(true), holdMs);
    const t2 = window.setTimeout(onDone, holdMs + 340);
    return () => {
      window.clearTimeout(t1);
      window.clearTimeout(t2);
    };
  }, [onDone]);

  function skip() {
    setFading(true);
    window.setTimeout(onDone, 180);
  }

  return (
    <div
      className={`splash-overlay${fading ? ' fading' : ''}`}
      onClick={skip}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') skip();
      }}
    >
      <svg
        width="108"
        height="108"
        viewBox="0 0 120 120"
        aria-hidden="true"
        style={{ marginBottom: 18 }}
      >
        <defs>
          <radialGradient id="splashGlow" cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor="#D4AF37" stopOpacity="0.35" />
            <stop offset="100%" stopColor="#D4AF37" stopOpacity="0" />
          </radialGradient>
        </defs>
        <circle cx="60" cy="60" r="58" fill="url(#splashGlow)" />
        <g style={{ transformOrigin: '60px 60px', animation: 'spinSlow 18s linear infinite' }}>
          <circle cx="60" cy="60" r="48" fill="none" stroke="#D4AF37" strokeWidth="1.2" strokeDasharray="3 4" />
          <circle cx="60" cy="60" r="39" fill="none" stroke="rgba(243,239,230,0.28)" strokeWidth="0.9" />
          {Array.from({ length: 24 }).map((_, i) => {
            const a = (i * 15 * Math.PI) / 180;
            const r1 = i % 3 === 0 ? 41 : 43;
            const r2 = 47;
            return (
              <line
                key={i}
                x1={60 + Math.sin(a) * r1}
                y1={60 - Math.cos(a) * r1}
                x2={60 + Math.sin(a) * r2}
                y2={60 - Math.cos(a) * r2}
                stroke={i % 6 === 0 ? '#D4AF37' : 'rgba(243,239,230,0.45)'}
                strokeWidth={i % 6 === 0 ? 1.5 : 0.8}
              />
            );
          })}
        </g>
        <circle cx="60" cy="60" r="22" fill="#141923" stroke="#D4AF37" strokeWidth="1.2" />
        {/* 司南磁针 */}
        <polygon points="60,26 65,60 60,55 55,60" fill="#E25548" />
        <polygon points="60,94 65,60 60,65 55,60" fill="#CBD5E1" />
        <circle cx="60" cy="60" r="3.4" fill="#D4AF37" />
      </svg>

      <div className="font-serif" style={{ fontSize: '1.75rem', fontWeight: 700, letterSpacing: '0.14em' }}>
        真北罗盘
      </div>
      <div style={{ fontSize: '0.88rem', color: 'rgba(243,239,230,0.78)', marginTop: 8 }}>
        可核对的东方历法与真北测量工具
      </div>

      <div className="splash-chips">
        <span className="splash-chip">WMM2025 真北校正</span>
        <span className="splash-chip">零广告 · 无自动续费</span>
        <span className="splash-chip">100% 本地离线</span>
      </div>

      <div className="splash-skip">轻触任意处立即进入</div>
    </div>
  );
}
