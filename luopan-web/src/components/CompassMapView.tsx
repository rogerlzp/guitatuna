import { useState } from 'react';
import type { LuopanReading } from '@luopan/core';
import { magneticMeridianDeg, mapRotationDeg } from '../lib/compassOverlay.ts';
import { fmtSignedDeg } from '../lib/format.ts';

interface CompassMapViewProps {
  readonly reading: LuopanReading | null;
  readonly trueBearing: number;
  readonly declination: number;
  readonly latitude: number;
  readonly longitude: number;
}

const CX = 160;
const CY = 160;
const R = 140;
const MAP_RADIUS_M = 1000;
const M_PER_DEG_LAT = 111320;

function polar(r: number, angleDegFromTop: number): { x: number; y: number } {
  const rad = (angleDegFromTop * Math.PI) / 180;
  return { x: CX + Math.sin(rad) * r, y: CY - Math.cos(rad) * r };
}

/**
 * 离线示意地图（真北朝上 / 航向朝上两种模式）。
 *
 * 不含任何在线底图：以观测点为中心画经纬网、距离刻度、真北/磁北子午线，
 * 并把朝向指针按引擎真北读数旋转。所有角度取自 luopan-core 的 luopanReading。
 */
export default function CompassMapView({
  reading,
  trueBearing,
  declination,
  latitude,
  longitude,
}: CompassMapViewProps) {
  const [headingUp, setHeadingUp] = useState(false);

  const mPerUnit = MAP_RADIUS_M / R;
  const mPerDegLon = M_PER_DEG_LAT * Math.cos((latitude * Math.PI) / 180);

  const mapRot = headingUp ? mapRotationDeg(trueBearing) : 0;
  const headingAngle = headingUp ? 0 : trueBearing;

  // 经纬网：以 0.002° 为步长铺线（~222m 纬距 / ~190m 经距，随纬度变化）
  const step = 0.002;
  const latLines: number[] = [];
  const lonLines: number[] = [];
  for (let k = -6; k <= 6; k++) {
    const dy = ((k * step) * M_PER_DEG_LAT) / mPerUnit;
    const dx = ((k * step) * mPerDegLon) / mPerUnit;
    if (k !== 0 && Math.abs(dy) <= R) latLines.push(dy);
    if (k !== 0 && Math.abs(dx) <= R) lonLines.push(dx);
  }

  const scaleBarUnits = 500 / mPerUnit;
  const magLineAngle = magneticMeridianDeg(declination);
  const trueTop = polar(R - 8, 0);
  const magTop = polar(R - 8, magLineAngle);
  const headingTip = polar(R - 26, headingAngle);
  const headingBase = polar(R - 58, headingAngle);
  const headingLeft = polar(R - 52, headingAngle - 7);
  const headingRight = polar(R - 52, headingAngle + 7);
  const magLabel = polar(R - 22, magLineAngle);

  return (
    <div className="card">
      <div className="card-title-row">
        <h3 className="card-title">地图罗盘 · 真北叠加</h3>
        <span className="tabular" style={{ color: 'var(--ink-muted)', fontSize: '0.8rem' }}>
          {headingUp ? '航向朝上' : '北朝上'}
        </span>
      </div>

      <div className="pill-row">
        <button
          type="button"
          className={`pill${headingUp ? '' : ' active'}`}
          onClick={() => setHeadingUp(false)}
        >
          北朝上
        </button>
        <button
          type="button"
          className={`pill${headingUp ? ' active' : ''}`}
          onClick={() => setHeadingUp(true)}
        >
          航向朝上
        </button>
      </div>

      <svg
        viewBox="0 0 320 320"
        width="100%"
        height="auto"
        role="img"
        aria-label={`地图罗盘，观测点北纬 ${latitude.toFixed(3)}° 东经 ${longitude.toFixed(3)}°，真北 ${trueBearing.toFixed(1)}°`}
        style={{ display: 'block', margin: '4px auto 0', maxWidth: 340 }}
      >
        <circle cx={CX} cy={CY} r={R + 4} fill="var(--surface-2)" stroke="var(--border)" strokeWidth="1" />

        {/* 旋转地图层：经纬网 + 距离刻圈 + 真北/磁北子午线 */}
        <g transform={`rotate(${mapRot.toFixed(3)} ${CX} ${CY})`}>
          <circle cx={CX} cy={CY} r={R - 40} fill="none" stroke="var(--border)" strokeWidth="0.8" strokeDasharray="3 4" />
          <circle cx={CX} cy={CY} r={R - 8} fill="none" stroke="var(--border-strong)" strokeWidth="1" />

          {latLines.map((dy) => (
            <line key={`la${dy.toFixed(1)}`} x1={CX - R} y1={CY - dy} x2={CX + R} y2={CY - dy} stroke="var(--border)" strokeWidth="0.6" />
          ))}
          {lonLines.map((dx) => (
            <line key={`lo${dx.toFixed(1)}`} x1={CX - dx} y1={CY - R} x2={CX + dx} y2={CY + R} stroke="var(--border)" strokeWidth="0.6" />
          ))}

          {/* 真北子午线（金） */}
          <line x1={CX} y1={CY} x2={trueTop.x} y2={trueTop.y} stroke="var(--gold)" strokeWidth="2" />
          <polygon points={`${trueTop.x},${trueTop.y} ${CX - 4},${CY - R + 14} ${CX + 4},${CY - R + 14}`} fill="var(--gold)" />
          <text
            x={CX}
            y={CY - R + 8}
            textAnchor="middle"
            fill="var(--gold)"
            fontSize="10"
            fontWeight="700"
            className="font-serif"
            transform={`rotate(${(-mapRot).toFixed(2)} ${CX} ${CY - R + 8})`}
          >
            真北
          </text>

          {/* 磁北子午线（朱） */}
          <line x1={CX} y1={CY} x2={magTop.x} y2={magTop.y} stroke="var(--vermilion)" strokeWidth="2" strokeDasharray="6 3" />
          <text
            x={magLabel.x}
            y={magLabel.y}
            textAnchor="middle"
            dominantBaseline="central"
            fill="var(--vermilion)"
            fontSize="10"
            fontWeight="700"
            transform={`rotate(${(-mapRot).toFixed(2)} ${magLabel.x.toFixed(1)} ${magLabel.y.toFixed(1)})`}
          >
            磁北
          </text>

          {/* 磁偏角弧 */}
          {Math.abs(declination) > 0.05 ? (
            <path
              d={`M ${polar(52, 0).x} ${polar(52, 0).y} A 52 52 0 ${Math.abs(declination) > 180 ? 1 : 0} ${
                declination > 0 ? 1 : 0
              } ${polar(52, magLineAngle).x} ${polar(52, magLineAngle).y}`}
              fill="none"
              stroke="var(--amber)"
              strokeWidth="1.4"
            />
          ) : null}
        </g>

        {/* 朝向指针（不在旋转层内，按模式定角） */}
        <polygon
          points={`${headingTip.x.toFixed(1)},${headingTip.y.toFixed(1)} ${headingLeft.x.toFixed(1)},${headingLeft.y.toFixed(1)} ${CX},${CY} ${headingRight.x.toFixed(1)},${headingRight.y.toFixed(1)}`}
          fill="var(--ink)"
          opacity="0.9"
        />
        <line
          x1={CX}
          y1={CY}
          x2={headingBase.x}
          y2={headingBase.y}
          stroke="var(--ink)"
          strokeWidth="2"
          opacity="0.5"
        />

        {/* 观测点 */}
        <circle cx={CX} cy={CY} r="4" fill="var(--surface)" stroke="var(--ink)" strokeWidth="1.6" />
        <circle cx={CX} cy={CY} r="1.6" fill="var(--vermilion)" />
      </svg>

      {/* 比例尺 */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, justifyContent: 'center', marginTop: 2 }}>
        <svg width={scaleBarUnits + 16} height="16" role="img" aria-label="比例尺 500 米">
          <line x1="8" y1="8" x2={8 + scaleBarUnits} y2="8" stroke="var(--ink-muted)" strokeWidth="1.4" />
          <line x1="8" y1="3" x2="8" y2="13" stroke="var(--ink-muted)" strokeWidth="1.4" />
          <line x1={8 + scaleBarUnits} y1="3" x2={8 + scaleBarUnits} y2="13" stroke="var(--ink-muted)" strokeWidth="1.4" />
        </svg>
        <span className="tabular" style={{ fontSize: '0.76rem', color: 'var(--ink-muted)' }}>
          500 m（全图半径约 1 km）
        </span>
      </div>

      <table className="kv-table" style={{ marginTop: 8 }}>
        <tbody>
          <tr>
            <th>观测坐标</th>
            <td className="tabular">
              北纬 {latitude.toFixed(4)}°，东经 {longitude.toFixed(4)}°
            </td>
          </tr>
          <tr>
            <th>真北朝向</th>
            <td className="tabular" style={{ color: 'var(--vermilion)' }}>
              {trueBearing.toFixed(2)}°
            </td>
          </tr>
          <tr>
            <th>磁偏角（真−磁）</th>
            <td className="tabular">{fmtSignedDeg(declination, 2)}°</td>
          </tr>
          <tr>
            <th>地磁强度</th>
            <td className="tabular">{reading ? `${reading.horizontalIntensityNt.toFixed(0)} nT` : '—'}</td>
          </tr>
        </tbody>
      </table>

      <div className="source-box">
        金色实线为真北子午线，朱色虚线为磁北子午线，两线夹角即磁偏角；经纬网与距离圈为离线示意，不含在线底图。
      </div>
    </div>
  );
}
