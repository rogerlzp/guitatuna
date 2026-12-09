import { useMemo } from 'react';
import { sunHorizontal, type FloorPlan, type WallSunlight } from '@luopan/core';

interface SunPathFloorplanSvgProps {
  readonly plan: FloorPlan;
  readonly walls: readonly WallSunlight[];
  readonly year: number;
  readonly month: number;
  readonly day: number;
  readonly lat: number;
  readonly lon: number;
  readonly zone: number;
}

const CX = 160;
const CY = 160;

function skyPos(azimuthDeg: number, altitudeDeg: number): { x: number; y: number } {
  // 外环 r=138 (altitude=0°), 天顶内缩至 r=96 (altitude=90°)
  const r = 138 - (Math.max(0, Math.min(90, altitudeDeg)) / 90) * 42;
  const rad = (azimuthDeg * Math.PI) / 180;
  return {
    x: CX + Math.sin(rad) * r,
    y: CY - Math.cos(rad) * r,
  };
}

export default function SunPathFloorplanSvg({
  plan,
  walls,
  year,
  month,
  day,
  lat,
  lon,
  zone,
}: SunPathFloorplanSvgProps) {
  // 采样当日 0..24 时每隔 30 分钟的太阳高度角与方位角
  const sunSamples = useMemo(() => {
    const startUtc = Date.UTC(year, month - 1, day) - zone * 3600000;
    const pts: Array<{ hour: number; alt: number; az: number; x: number; y: number }> = [];
    for (let m = 0; m <= 1440; m += 30) {
      const hp = sunHorizontal(startUtc + m * 60000, lat, lon);
      if (hp.altitudeDeg > 0) {
        const p = skyPos(hp.azimuthDeg, hp.altitudeDeg);
        pts.push({ hour: m / 60, alt: hp.altitudeDeg, az: hp.azimuthDeg, x: p.x, y: p.y });
      }
    }
    return pts;
  }, [year, month, day, lat, lon, zone]);

  const noonSample = useMemo(() => {
    if (sunSamples.length === 0) return null;
    return sunSamples.reduce((best, s) => (s.alt > best.alt ? s : best), sunSamples[0]);
  }, [sunSamples]);

  // 户型缩放：自适应居中到半径 ~68 的方框内
  const bounds = useMemo(() => {
    const xs = plan.points.map((p) => p.x);
    const ys = plan.points.map((p) => p.y);
    const minX = Math.min(...xs);
    const maxX = Math.max(...xs);
    const minY = Math.min(...ys);
    const maxY = Math.max(...ys);
    const w = Math.max(0.1, maxX - minX);
    const h = Math.max(0.1, maxY - minY);
    const scale = 112 / Math.max(w, h);
    return { midX: (minX + maxX) / 2, midY: (minY + maxY) / 2, scale };
  }, [plan.points]);

  const toSvg = (px: number, py: number) => ({
    x: CX + (px - bounds.midX) * bounds.scale,
    y: CY - (py - bounds.midY) * bounds.scale,
  });

  const maxHours = Math.max(1, ...walls.map((w) => w.sunlitHours));

  const arcPath =
    sunSamples.length > 1
      ? sunSamples.map((p, idx) => `${idx === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join(' ')
      : '';

  return (
    <svg
      viewBox="0 0 320 320"
      width="100%"
      style={{ maxWidth: 320, margin: '0 auto', display: 'block' }}
      role="img"
      aria-label="户型朝向与当日太阳轨迹图"
    >
      {/* 方位基圈 */}
      <circle cx={CX} cy={CY} r={140} fill="var(--surface-2)" stroke="var(--border)" strokeWidth="1" strokeDasharray="3 4" />
      <circle cx={CX} cy={CY} r={96} fill="none" stroke="var(--border)" strokeWidth="0.8" opacity="0.6" />

      {/* 东西南北方位标 */}
      <text x={CX} y={13} textAnchor="middle" fill="var(--vermilion)" fontSize="11" fontWeight="700">真北 N</text>
      <text x={CX} y={313} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">南 S</text>
      <text x={309} y={CY + 4} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">东 E</text>
      <text x={11} y={CY + 4} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">西 W</text>

      {/* 当日太阳轨迹弧线 */}
      {arcPath ? (
        <path d={arcPath} fill="none" stroke="var(--gold)" strokeWidth="2.4" strokeLinecap="round" opacity="0.85" />
      ) : null}
      {sunSamples.length > 0 ? (
        <>
          <circle cx={sunSamples[0].x} cy={sunSamples[0].y} r="4.5" fill="var(--amber)" />
          <circle cx={sunSamples[sunSamples.length - 1].x} cy={sunSamples[sunSamples.length - 1].y} r="4.5" fill="var(--vermilion)" />
        </>
      ) : null}
      {noonSample ? (
        <g>
          <circle cx={noonSample.x} cy={noonSample.y} r="8" fill="var(--gold)" opacity="0.25" />
          <circle cx={noonSample.x} cy={noonSample.y} r="4.8" fill="var(--gold)" stroke="var(--surface)" strokeWidth="1.2" />
        </g>
      ) : null}

      {/* 按 northBearingDeg 顺时针旋转的户型多边形 */}
      <g transform={`rotate(${plan.northBearingDeg} ${CX} ${CY})`}>
        <polygon
          points={plan.points
            .map((pt) => {
              const s = toSvg(pt.x, pt.y);
              return `${s.x.toFixed(1)},${s.y.toFixed(1)}`;
            })
            .join(' ')}
          fill="var(--surface)"
          stroke="var(--border-strong)"
          strokeWidth="1"
        />

        {plan.walls.map((wall, idx) => {
          const p1 = toSvg(wall.from.x, wall.from.y);
          const p2 = toSvg(wall.to.x, wall.to.y);
          const ws = walls[idx];
          const ratio = ws ? ws.sunlitHours / maxHours : 0;
          const mx = (p1.x + p2.x) / 2;
          const my = (p1.y + p2.y) / 2;
          return (
            <g key={wall.index}>
              <line
                x1={p1.x}
                y1={p1.y}
                x2={p2.x}
                y2={p2.y}
                stroke={ratio > 0.55 ? 'var(--vermilion)' : ratio > 0.15 ? 'var(--gold)' : 'var(--ink-faint)'}
                strokeWidth={2.5 + ratio * 3}
                strokeLinecap="round"
              />
              <circle cx={mx} cy={my} r="8.5" fill="var(--surface)" stroke="var(--border-strong)" strokeWidth="1" />
              <text
                x={mx}
                y={my}
                textAnchor="middle"
                dominantBaseline="central"
                fill="var(--ink)"
                fontSize="9"
                fontWeight="700"
                transform={`rotate(${-plan.northBearingDeg} ${mx.toFixed(1)} ${my.toFixed(1)})`}
              >
                {wall.index + 1}
              </text>
            </g>
          );
        })}

        {/* 图面 +Y 朝向箭头 */}
        <line x1={CX} y1={CY + 14} x2={CX} y2={CY - 22} stroke="var(--vermilion)" strokeWidth="1.8" />
        <polygon points={`${CX},${CY - 28} ${CX - 4.5},${CY - 19} ${CX + 4.5},${CY - 19}`} fill="var(--vermilion)" />
        <text
          x={CX}
          y={CY + 24}
          textAnchor="middle"
          fill="var(--ink-muted)"
          fontSize="8.5"
          transform={`rotate(${-plan.northBearingDeg} ${CX} ${CY + 24})`}
        >
          主向
        </text>
      </g>
    </svg>
  );
}
