import { useEffect, useRef, useState } from 'react';
import { EIGHT_PALACES, TWENTY_FOUR_MOUNTAINS, type MountainPosition } from '@luopan/core';

interface LuopanDialProps {
  readonly trueBearing: number;
  readonly magneticBearing: number;
  readonly declination: number;
  readonly mountain: MountainPosition;
  readonly palace: { readonly name: string; readonly index: number; readonly center: number };
  readonly locked: boolean;
  readonly onManualDragDelta: (deltaDeg: number) => void;
}

const CX = 180;
const CY = 180;

function polar(cx: number, cy: number, r: number, angleDegFromTop: number): { x: number; y: number } {
  const rad = (angleDegFromTop * Math.PI) / 180;
  return {
    x: cx + Math.sin(rad) * r,
    y: cy - Math.cos(rad) * r,
  };
}

function sectorPath(cx: number, cy: number, rInner: number, rOuter: number, startDeg: number, endDeg: number): string {
  const p1 = polar(cx, cy, rOuter, startDeg);
  const p2 = polar(cx, cy, rOuter, endDeg);
  const p3 = polar(cx, cy, rInner, endDeg);
  const p4 = polar(cx, cy, rInner, startDeg);
  return [
    `M ${p1.x.toFixed(2)} ${p1.y.toFixed(2)}`,
    `A ${rOuter} ${rOuter} 0 0 1 ${p2.x.toFixed(2)} ${p2.y.toFixed(2)}`,
    `L ${p3.x.toFixed(2)} ${p3.y.toFixed(2)}`,
    `A ${rInner} ${rInner} 0 0 0 ${p4.x.toFixed(2)} ${p4.y.toFixed(2)}`,
    'Z',
  ].join(' ');
}

/** 最短路径角度解卷，防止 359° -> 1° 盘面逆转一整圈 */
function shortestDelta(fromDeg: number, toDeg: number): number {
  let diff = ((toDeg - fromDeg + 540) % 360) - 180;
  if (diff === -180) diff = 180;
  return diff;
}

export default function LuopanDial({
  trueBearing,
  magneticBearing,
  declination,
  mountain,
  palace,
  locked,
  onManualDragDelta,
}: LuopanDialProps) {
  const svgRef = useRef<SVGSVGElement | null>(null);
  const dragAngleRef = useRef<number | null>(null);

  // 连续渲染角（避免 0/360 跳变）
  const [renderTrue, setRenderTrue] = useState(trueBearing);
  const targetTrueRef = useRef(trueBearing);
  const currentTrueRef = useRef(trueBearing);

  useEffect(() => {
    const delta = shortestDelta(((targetTrueRef.current % 360) + 360) % 360, ((trueBearing % 360) + 360) % 360);
    targetTrueRef.current += delta;
  }, [trueBearing]);

  useEffect(() => {
    let raf = 0;
    const step = () => {
      const diff = targetTrueRef.current - currentTrueRef.current;
      if (Math.abs(diff) > 0.03) {
        currentTrueRef.current += diff * 0.28;
        setRenderTrue(currentTrueRef.current);
        raf = window.requestAnimationFrame(step);
      } else if (currentTrueRef.current !== targetTrueRef.current) {
        currentTrueRef.current = targetTrueRef.current;
        setRenderTrue(currentTrueRef.current);
      }
    };
    raf = window.requestAnimationFrame(step);
    return () => window.cancelAnimationFrame(raf);
  }, [trueBearing]);

  function pointerAngle(clientX: number, clientY: number): number {
    const el = svgRef.current;
    if (!el) return 0;
    const rect = el.getBoundingClientRect();
    const x = clientX - (rect.left + rect.width / 2);
    const y = clientY - (rect.top + rect.height / 2);
    return (Math.atan2(x, -y) * 180) / Math.PI;
  }

  function handlePointerDown(e: React.PointerEvent<SVGSVGElement>) {
    if (locked) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    dragAngleRef.current = pointerAngle(e.clientX, e.clientY);
  }

  function handlePointerMove(e: React.PointerEvent<SVGSVGElement>) {
    if (locked || dragAngleRef.current === null) return;
    const next = pointerAngle(e.clientX, e.clientY);
    const delta = shortestDelta(dragAngleRef.current, next);
    if (Math.abs(delta) > 0.05) {
      dragAngleRef.current = next;
      // 顺时针拖动盘面 -> 对应所指方位角减小
      onManualDragDelta(-delta);
    }
  }

  function handlePointerUp(e: React.PointerEvent<SVGSVGElement>) {
    if (dragAngleRef.current !== null) {
      dragAngleRef.current = null;
      try {
        e.currentTarget.releasePointerCapture(e.pointerId);
      } catch {
        // ignore
      }
    }
  }

  // 磁针在真北盘内的角度 = +declination（因为 trueBearing = magneticBearing + declination）
  const dialRotate = -renderTrue;

  return (
    <div className="dial-wrap">
      <svg
        ref={svgRef}
        viewBox="0 0 360 360"
        width="100%"
        height="100%"
        role="img"
        aria-label={`罗盘表盘，当前真北 ${trueBearing.toFixed(1)} 度，${mountain.name}山，${palace.name}宫`}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
        style={{ cursor: locked ? 'default' : 'grab', display: 'block' }}
      >
        {/* 外圈方盘底座感边框 */}
        <circle cx={CX} cy={CY} r={172} fill="var(--dial-ring)" stroke="var(--border-strong)" strokeWidth="1.5" />
        <circle cx={CX} cy={CY} r={166} fill="var(--dial-face)" stroke="var(--border)" strokeWidth="1" />

        {/* 旋转三层同心盘面（按 -trueBearing 旋转，使目标真北对齐顶部 12 点准星） */}
        <g transform={`rotate(${dialRotate.toFixed(3)} ${CX} ${CY})`}>
          {/* 1. 外环：360° 刻度 */}
          {Array.from({ length: 72 }).map((_, idx) => {
            const deg = idx * 5;
            const isMajor30 = deg % 30 === 0;
            const isMid15 = deg % 15 === 0;
            const rOuter = 164;
            const rInner = isMajor30 ? 151 : isMid15 ? 155 : 159;
            const p1 = polar(CX, CY, rInner, deg);
            const p2 = polar(CX, CY, rOuter, deg);
            const labelPos = polar(CX, CY, 141, deg);
            const cardinal =
              deg === 0 ? '北' : deg === 90 ? '东' : deg === 180 ? '南' : deg === 270 ? '西' : null;
            return (
              <g key={deg}>
                <line
                  x1={p1.x}
                  y1={p1.y}
                  x2={p2.x}
                  y2={p2.y}
                  stroke={deg === 0 ? 'var(--vermilion)' : isMajor30 ? 'var(--ink)' : 'var(--dial-tick)'}
                  strokeWidth={deg === 0 ? 2.2 : isMajor30 ? 1.4 : 0.8}
                />
                {isMajor30 ? (
                  <text
                    x={labelPos.x}
                    y={labelPos.y}
                    textAnchor="middle"
                    dominantBaseline="central"
                    transform={`rotate(${deg} ${labelPos.x.toFixed(1)} ${labelPos.y.toFixed(1)})`}
                    fill={cardinal ? 'var(--vermilion)' : 'var(--ink-muted)'}
                    fontSize={cardinal ? '11' : '9'}
                    fontWeight={cardinal ? '700' : '600'}
                    className={cardinal ? 'font-serif' : 'tabular'}
                  >
                    {cardinal ?? deg}
                  </text>
                ) : null}
              </g>
            );
          })}

          {/* 2. 中环：二十四山（每山 15°，子山居 0°） */}
          <circle cx={CX} cy={CY} r={130} fill="none" stroke="var(--border-strong)" strokeWidth="1" />
          <circle cx={CX} cy={CY} r={92} fill="none" stroke="var(--border-strong)" strokeWidth="1" />
          {TWENTY_FOUR_MOUNTAINS.map((name, i) => {
            const centerDeg = i * 15;
            const start = centerDeg - 7.5;
            const end = centerDeg + 7.5;
            const isHit = i === mountain.index;
            const sepOuter = polar(CX, CY, 130, start);
            const sepInner = polar(CX, CY, 92, start);
            const txtPos = polar(CX, CY, 111, centerDeg);
            return (
              <g key={name}>
                {isHit ? (
                  <path d={sectorPath(CX, CY, 92, 130, start, end)} fill="var(--dial-highlight)" />
                ) : null}
                <line
                  x1={sepInner.x}
                  y1={sepInner.y}
                  x2={sepOuter.x}
                  y2={sepOuter.y}
                  stroke="var(--border)"
                  strokeWidth="0.8"
                />
                <text
                  x={txtPos.x}
                  y={txtPos.y}
                  textAnchor="middle"
                  dominantBaseline="central"
                  transform={`rotate(${centerDeg} ${txtPos.x.toFixed(1)} ${txtPos.y.toFixed(1)})`}
                  fill={isHit ? 'var(--vermilion)' : 'var(--ink)'}
                  fontSize={isHit ? '14' : '12'}
                  fontWeight={isHit ? '700' : '500'}
                  className="font-serif"
                >
                  {name}
                </text>
              </g>
            );
          })}

          {/* 3. 内环：后天八卦八宫（每宫 45°，坎居 0°） */}
          <circle cx={CX} cy={CY} r={54} fill="var(--surface)" stroke="var(--border-strong)" strokeWidth="1.2" />
          {EIGHT_PALACES.map((name, i) => {
            const centerDeg = i * 45;
            const start = centerDeg - 22.5;
            const end = centerDeg + 22.5;
            const isHit = i === palace.index;
            const sepOuter = polar(CX, CY, 92, start);
            const sepInner = polar(CX, CY, 54, start);
            const txtPos = polar(CX, CY, 73, centerDeg);
            return (
              <g key={name}>
                {isHit ? (
                  <path d={sectorPath(CX, CY, 54, 92, start, end)} fill="var(--gold-soft)" />
                ) : null}
                <line
                  x1={sepInner.x}
                  y1={sepInner.y}
                  x2={sepOuter.x}
                  y2={sepOuter.y}
                  stroke="var(--border-strong)"
                  strokeWidth="0.9"
                />
                <text
                  x={txtPos.x}
                  y={txtPos.y}
                  textAnchor="middle"
                  dominantBaseline="central"
                  transform={`rotate(${centerDeg} ${txtPos.x.toFixed(1)} ${txtPos.y.toFixed(1)})`}
                  fill={isHit ? 'var(--gold)' : 'var(--ink-muted)'}
                  fontSize={isHit ? '14' : '12'}
                  fontWeight={isHit ? '700' : '600'}
                  className="font-serif"
                >
                  {name}
                </text>
              </g>
            );
          })}

          {/* 真北 0° 校准基线（在天池内用金色细虚线标出，直观对照磁针偏移） */}
          <line x1={CX} y1={CY - 48} x2={CX} y2={CY - 12} stroke="var(--gold)" strokeWidth="1.4" strokeDasharray="2.5 2.5" />

          {/* 4. 中心天池：磁针指向磁北（相对真北 0° 偏移 +declination） */}
          <g transform={`rotate(${declination.toFixed(2)} ${CX} ${CY})`}>
            {/* 磁针北端（朱砂红尖） */}
            <polygon points={`${CX},${CY - 44} ${CX + 5.5},${CY} ${CX},${CY - 6} ${CX - 5.5},${CY}`} fill="var(--vermilion)" />
            {/* 磁针南端（墨银尾） */}
            <polygon points={`${CX},${CY + 44} ${CX + 5.5},${CY} ${CX},${CY + 6} ${CX - 5.5},${CY}`} fill="var(--ink-faint)" opacity="0.6" />
          </g>
        </g>

        {/* 固定外框：天心十字线 & 顶部朱砂朝向准星 */}
        <line x1={CX} y1={14} x2={CX} y2={346} stroke="var(--vermilion)" strokeWidth="1" opacity="0.55" />
        <line x1={14} y1={CY} x2={346} y2={CY} stroke="var(--vermilion)" strokeWidth="1" opacity="0.35" />

        {/* 顶部「向」三角准星 */}
        <polygon points={`${CX},18 ${CX - 7},4 ${CX + 7},4`} fill="var(--vermilion)" />
        {/* 底部「坐」刻度标 */}
        <rect x={CX - 2} y={346} width="4" height="10" rx="2" fill="var(--gold)" />

        {/* 中心轴承铆钉 */}
        <circle cx={CX} cy={CY} r="4.5" fill="var(--gold)" stroke="var(--surface)" strokeWidth="1.5" />

        {/* 天池底角微字标注（随屏幕固定，不旋转） */}
        <text x={CX} y={CY + 28} textAnchor="middle" fill="var(--ink-faint)" fontSize="8" className="tabular">
          磁 {magneticBearing.toFixed(1)}°
        </text>
      </svg>
    </div>
  );
}
