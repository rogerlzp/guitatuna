import { useEffect, useRef, useState } from 'react';
import type { LuopanReading } from '@luopan/core';
import { tapeOffsetFraction } from '../lib/compassOverlay.ts';
import { fmtSignedDeg } from '../lib/format.ts';

interface CompassArViewProps {
  readonly reading: LuopanReading | null;
  readonly magnetic: number;
  readonly trueBearing: number;
  readonly declination: number;
  readonly onManualHeading: (deg: number) => void;
}

const TAPE_SPAN = 120;

function cardinalLabel(b: number): string | null {
  const m = ((b % 360) + 360) % 360;
  if (m === 0) return '北';
  if (m === 90) return '东';
  if (m === 180) return '南';
  if (m === 270) return '西';
  return null;
}

function normalize(deg: number): number {
  const m = deg % 360;
  return m < 0 ? m + 360 : m;
}

/**
 * AR 罗盘：相机取景 + 朝向读数叠加。
 *
 * 相机朝向（磁北）经引擎 luopanReading 换算为真北读数，叠加带上的方位角与引擎逐度一致。
 * 相机或方向传感器不可用时，回退为手动输入磁北读数（读数仍走同一引擎）。
 */
export default function CompassArView({
  reading,
  magnetic,
  trueBearing,
  declination,
  onManualHeading,
}: CompassArViewProps) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [camState, setCamState] = useState<'idle' | 'pending' | 'on' | 'denied'>('idle');

  function stopCamera() {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    if (videoRef.current) videoRef.current.srcObject = null;
  }

  async function startCamera() {
    const md = navigator.mediaDevices;
    if (!md || typeof md.getUserMedia !== 'function') {
      setCamState('denied');
      return;
    }
    setCamState('pending');
    try {
      const stream = await md.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
      streamRef.current = stream;
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => undefined);
      }
      setCamState('on');
    } catch {
      setCamState('denied');
    }
  }

  useEffect(() => stopCamera, []);

  // 罗盘带：按 15° 铺刻度，中心为当前真北朝向
  const ticks: { b: number; x: number }[] = [];
  for (let b = 0; b < 360; b += 15) {
    const x = tapeOffsetFraction(b, trueBearing, TAPE_SPAN);
    if (x >= -0.03 && x <= 1.03) ticks.push({ b, x });
  }

  const trueNorthX = tapeOffsetFraction(0, trueBearing, TAPE_SPAN);
  const magNorthX = tapeOffsetFraction(declination, trueBearing, TAPE_SPAN);

  return (
    <>
      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">AR 罗盘 · 相机朝向</h3>
          <span className="tabular" style={{ color: 'var(--ink-muted)', fontSize: '0.8rem' }}>
            {camState === 'on' ? '取景中' : camState === 'pending' ? '启动中…' : '未取景'}
          </span>
        </div>

        <div className="ar-stage">
          <video ref={videoRef} className="ar-video" autoPlay playsInline muted />
          {camState !== 'on' ? (
            <div className="ar-placeholder">
              <span className="font-serif" style={{ fontSize: '1.6rem', color: 'var(--vermilion)' }}>
                {camState === 'denied' ? '⊘' : '◉'}
              </span>
              <p className="note-text" style={{ textAlign: 'center', maxWidth: 260 }}>
                {camState === 'denied'
                  ? '未获得相机权限或当前环境不支持摄像头。可继续使用下方手动读数，方位换算仍走引擎。'
                  : '开启相机后，将手机朝向目标方向，叠加带会显示该方向的真北读数。'}
              </p>
            </div>
          ) : null}

          {/* 叠加层：横向罗盘带 + 中心准星 */}
          <svg className="ar-overlay" viewBox="0 0 320 240" preserveAspectRatio="none" aria-hidden="true">
            {/* 中心准星 */}
            <line x1="160" y1="104" x2="160" y2="126" stroke="var(--vermilion)" strokeWidth="1.4" />
            <line x1="142" y1="120" x2="178" y2="120" stroke="var(--vermilion)" strokeWidth="1.4" />
            <circle cx="160" cy="120" r="10" fill="none" stroke="var(--vermilion)" strokeWidth="1" opacity="0.7" />

            {/* 罗盘带底衬 */}
            <rect x="0" y="18" width="320" height="34" fill="rgba(0,0,0,0.42)" />

            {ticks.map(({ b, x }) => {
              const px = x * 320;
              const label = cardinalLabel(b);
              const isMajor = b % 45 === 0;
              return (
                <g key={b}>
                  <line
                    x1={px}
                    y1={isMajor ? 26 : 32}
                    x2={px}
                    y2={46}
                    stroke={label ? 'var(--vermilion)' : '#ffffff'}
                    strokeWidth={isMajor ? 1.3 : 0.8}
                    opacity={label ? 1 : 0.65}
                  />
                  {label ? (
                    <text x={px} y={24} textAnchor="middle" fill="var(--vermilion)" fontSize="10" fontWeight="700" className="font-serif">
                      {label}
                    </text>
                  ) : isMajor ? (
                    <text x={px} y={24} textAnchor="middle" fill="#ffffff" fontSize="8" className="tabular" opacity="0.85">
                      {b}
                    </text>
                  ) : null}
                </g>
              );
            })}

            {/* 真北 / 磁北 指示 */}
            {trueNorthX >= -0.03 && trueNorthX <= 1.03 ? (
              <rect x={trueNorthX * 320 - 1} y="18" width="2" height="34" fill="var(--gold)" />
            ) : null}
            {magNorthX >= -0.03 && magNorthX <= 1.03 && Math.abs(declination) > 0.05 ? (
              <rect x={magNorthX * 320 - 1} y="18" width="2" height="34" fill="var(--vermilion)" opacity="0.7" />
            ) : null}

            {/* 中心朝向指针 */}
            <polygon points="160,64 154,50 166,50" fill="var(--vermilion)" />
          </svg>
        </div>

        <div className="pill-row" style={{ justifyContent: 'center' }}>
          {camState === 'on' ? (
            <button type="button" className="pill" onClick={stopCamera}>
              ⏹ 关闭相机
            </button>
          ) : (
            <button type="button" className="pill active" onClick={startCamera} disabled={camState === 'pending'}>
              ▶ 开启相机取景
            </button>
          )}
        </div>
      </div>

      <div className="card">
        <div className="reading-hero">
          <div>
            <div className="section-label">相机朝向 · 真北读数</div>
            <div className="reading-deg tabular">{trueBearing.toFixed(2)}°</div>
          </div>
          <div style={{ textAlign: 'right' }}>
            <div className="section-label">磁北读数</div>
            <div className="reading-facing tabular">{magnetic.toFixed(1)}°</div>
          </div>
        </div>

        <div className="pill-row" style={{ marginTop: 10, justifyContent: 'space-between', color: 'var(--ink-muted)', fontSize: '0.82rem' }}>
          <span className="tabular">磁偏角（真−磁）：{fmtSignedDeg(declination, 2)}°</span>
          <span className="tabular">
            {reading ? `${reading.mountain.name}山 · ${reading.palace.name}宫` : '—'}
          </span>
        </div>

        <label className="field" style={{ marginTop: 10 }}>
          手动磁北读数（无方向传感器时）
          <input
            type="range"
            min={0}
            max={359.9}
            step={0.1}
            value={magnetic}
            onChange={(e) => onManualHeading(normalize(Number(e.target.value)))}
          />
        </label>

        <div className="source-box">
          叠加带角度由本软件依据 luopan-core 真北换算得出；相机与方向传感器仅提供磁北读数，不参与磁偏角计算。无传感器时请手动输入磁北读数。
        </div>
      </div>
    </>
  );
}
