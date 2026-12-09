import { useMemo } from 'react';
import type { FloorPlan, FloorPlanSectors, SunPath, AnchorSector } from '@luopan/core';

interface FengshuiRadialSvgProps {
  readonly plan: FloorPlan;
  readonly sectors: FloorPlanSectors;
  readonly sunPath: SunPath;
  readonly anchors: readonly AnchorSector[];
}

const CX = 160;
const CY = 160;

/** 天球投影：外环 r=138（高度角 0°），天顶内缩至 r=96（高度角 90°） */
function skyPos(azimuthDeg: number, altitudeDeg: number): { x: number; y: number } {
  const r = 138 - (Math.max(0, Math.min(90, altitudeDeg)) / 90) * 42;
  const rad = (azimuthDeg * Math.PI) / 180;
  return { x: CX + Math.sin(rad) * r, y: CY - Math.cos(rad) * r };
}

export default function FengshuiRadialSvg({ plan, sectors, sunPath, anchors }: FengshuiRadialSvgProps) {
  const north = sectors.northBearingDeg;
  const origin = sectors.origin;

  // 户型缩放：把顶点旋到「真北朝上」后自适应居中
  const { scale } = useMemo(() => {
    let maxD = 0.1;
    for (const p of plan.points) maxD = Math.max(maxD, Math.hypot(p.x - origin.x, p.y - origin.y));
    return { scale: 60 / maxD };
  }, [plan.points, origin.x, origin.y]);

  // 平面坐标 -> 屏幕坐标（真北朝上）
  const toSvg = (px: number, py: number) => {
    const dx = px - origin.x;
    const dy = py - origin.y;
    const dist = Math.hypot(dx, dy);
    const phiTrue = (Math.atan2(dx, dy) * 180) / Math.PI + north;
    const rad = (phiTrue * Math.PI) / 180;
    return { x: CX + scale * dist * Math.sin(rad), y: CY - scale * dist * Math.cos(rad) };
  };

  const polygon = plan.points.map((p) => toSvg(p.x, p.y));
  const polyPoints = polygon.map((p) => `${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ');

  // 当日太阳轨迹（地平线以上）
  const sunSamples = useMemo(
    () => sunPath.samples.filter((s) => s.altitudeDeg > 0).map((s) => ({ ...skyPos(s.azimuthDeg, s.altitudeDeg), alt: s.altitudeDeg })),
    [sunPath],
  );
  const arcPath =
    sunSamples.length > 1
      ? sunSamples.map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join(' ')
      : '';

  const ringPos = (bearingDeg: number, r: number) => {
    const rad = (bearingDeg * Math.PI) / 180;
    return { x: CX + Math.sin(rad) * r, y: CY - Math.cos(rad) * r };
  };

  return (
    <svg
      viewBox="0 0 320 320"
      width="100%"
      style={{ maxWidth: 340, margin: '0 auto', display: 'block' }}
      role="img"
      aria-label="立极点、八宫与当日太阳轨迹实测图"
    >
      {/* 方位基圈 */}
      <circle cx={CX} cy={CY} r={140} fill="var(--surface-2)" stroke="var(--border)" strokeWidth="1" strokeDasharray="3 4" />
      <circle cx={CX} cy={CY} r={96} fill="none" stroke="var(--border)" strokeWidth="0.8" opacity="0.6" />

      {/* 八宫分界线（每 45°，自真北起；起含止不含） */}
      {[22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5].map((b) => {
        const a = ringPos(b, 96);
        const c = ringPos(b, 140);
        return <line key={b} x1={a.x} y1={a.y} x2={c.x} y2={c.y} stroke="var(--border)" strokeWidth="0.8" opacity="0.7" />;
      })}

      {/* 二十四山刻度（每 15°） */}
      {Array.from({ length: 24 }, (_, i) => i * 15).map((b) => {
        const a = ringPos(b, 132);
        const c = ringPos(b, 140);
        return <line key={'m' + b} x1={a.x} y1={a.y} x2={c.x} y2={c.y} stroke="var(--border)" strokeWidth="0.6" opacity="0.5" />;
      })}

      {/* 八宫名与中心方位 */}
      {sectors.palaces.map((s) => {
        const p = ringPos(s.bearingDeg, 116);
        return (
          <text key={s.name} x={p.x} y={p.y + 4} textAnchor="middle" fill="var(--ink-muted)" fontSize="12" fontWeight="700">
            {s.name}
          </text>
        );
      })}

      {/* 当日太阳轨迹 */}
      {arcPath ? <path d={arcPath} fill="none" stroke="var(--gold)" strokeWidth="2.2" strokeLinecap="round" opacity="0.85" /> : null}

      {/* 户型多边形（已旋到真北朝上） */}
      <polygon points={polyPoints} fill="var(--vermilion)" fillOpacity="0.08" stroke="var(--vermilion)" strokeWidth="1.6" strokeLinejoin="round" />

      {/* 立极点 */}
      <circle cx={CX} cy={CY} r="3" fill="var(--vermilion)" />
      <text x={CX + 6} y={CY - 6} fill="var(--ink-muted)" fontSize="9">立极点</text>

      {/* 锚点 */}
      {anchors.map((a) => {
        const rad = (a.bearingDeg * Math.PI) / 180;
        const d = Math.min(60, a.distanceM * scale);
        const x = CX + Math.sin(rad) * d;
        const y = CY - Math.cos(rad) * d;
        return (
          <g key={a.label}>
            <circle cx={x} cy={y} r="3.2" fill="var(--amber)" />
            <text x={x + 5} y={y - 4} fill="var(--ink-muted)" fontSize="9">
              {a.label}
            </text>
          </g>
        );
      })}

      {/* 真北指示 */}
      <text x={CX} y={13} textAnchor="middle" fill="var(--vermilion)" fontSize="11" fontWeight="700">
        真北 N
      </text>
      <line x1={CX} y1={22} x2={CX} y2={34} stroke="var(--vermilion)" strokeWidth="1.4" />
      <polygon points={`${CX},20 ${CX - 3.5},28 ${CX + 3.5},28`} fill="var(--vermilion)" />
      <text x={CX} y={313} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">南 S</text>
      <text x={309} y={CY + 4} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">东 E</text>
      <text x={11} y={CY + 4} textAnchor="middle" fill="var(--ink-muted)" fontSize="11" fontWeight="600">西 W</text>
    </svg>
  );
}
