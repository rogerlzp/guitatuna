import { useState } from 'react';
import {
  luopanReading,
  trueBearingFromMagnetic,
  mountainOf,
  palaceOf,
  DECLINATION_SOURCE,
  exportCompassReading,
  canonicalJson,
  validateExport,
  type LuopanReading,
} from '@luopan/core';
import { deg, downloadJson, fmtBj } from '../lib/format.ts';

interface OrientationEventWithHeading extends DeviceOrientationEvent {
  webkitCompassHeading?: number;
}

export default function Compass() {
  const [magnetic, setMagnetic] = useState(45);
  const [lat, setLat] = useState(31.23);
  const [lon, setLon] = useState(121.47);
  const [manual, setManual] = useState(false);
  const [manualDecl, setManualDecl] = useState(-6.5);
  const [observedAt, setObservedAt] = useState(() => Date.now());
  const [sensorNote, setSensorNote] = useState('');
  const [exportNote, setExportNote] = useState('');

  let reading: LuopanReading | null = null;
  let error = '';
  if (!manual) {
    try {
      reading = luopanReading(magnetic, lat, lon, observedAt);
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  }

  const manualTrue = manual ? trueBearingFromMagnetic(magnetic, manualDecl) : null;
  const manualMountain = manualTrue === null ? null : mountainOf(manualTrue);
  const manualPalace = manualTrue === null ? null : palaceOf(manualTrue);

  function readSensor() {
    const start = () => {
      const handler = (ev: Event) => {
        const e = ev as OrientationEventWithHeading;
        let heading: number | null = null;
        if (typeof e.webkitCompassHeading === 'number') {
          heading = e.webkitCompassHeading;
        } else if (e.absolute === true && typeof e.alpha === 'number') {
          heading = 360 - e.alpha;
        }
        if (heading !== null) {
          setMagnetic(Number(heading.toFixed(1)));
          setSensorNote('已填入传感器读数 ' + heading.toFixed(1) + '°，请自行确认口径后使用。');
        } else {
          setSensorNote('该设备未提供可用的方位读数，请手动输入。');
        }
        window.removeEventListener('deviceorientationabsolute', handler);
        window.removeEventListener('deviceorientation', handler);
      };
      window.addEventListener('deviceorientationabsolute', handler);
      window.addEventListener('deviceorientation', handler);
      setSensorNote('正在读取…');
    };

    const ctor = (window as unknown as {
      DeviceOrientationEvent?: { requestPermission?: () => Promise<string> };
    }).DeviceOrientationEvent;
    const req = ctor?.requestPermission;
    if (typeof req === 'function') {
      req()
        .then((r) => {
          if (r === 'granted') start();
          else setSensorNote('未获得传感器权限。');
        })
        .catch(() => setSensorNote('申请传感器权限失败。'));
    } else {
      start();
    }
  }

  function doExport() {
    if (reading === null) return;
    const env = exportCompassReading(
      reading,
      {
        containsPersonalData: false,
        fields: { magneticBearing: magnetic, latitude: lat, longitude: lon, observedAtUtcMs: observedAt },
      },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      setExportNote('导出校验失败：' + v.errors.join('；'));
      return;
    }
    downloadJson('luopan-compass-' + observedAt + '.json', canonicalJson(env));
    setExportNote('已导出（含口径、来源许可与免责标注）。');
  }

  const trueBearing = reading !== null ? reading.trueBearing : manualTrue;
  const mountain = reading !== null ? reading.mountain : manualMountain;
  const palace = reading !== null ? reading.palace : manualPalace;
  const declination = reading !== null ? reading.declination : manualDecl;

  return (
    <section>
      <h2>罗盘 · 真北校正</h2>

      <div className="grid">
        <label>
          磁北读数（度）
          <input type="number" step="0.1" value={magnetic} onChange={(e) => setMagnetic(Number(e.target.value))} />
        </label>
        <label>
          纬度（北纬为正）
          <input type="number" step="0.0001" value={lat} onChange={(e) => setLat(Number(e.target.value))} />
        </label>
        <label>
          经度（东经为正）
          <input type="number" step="0.0001" value={lon} onChange={(e) => setLon(Number(e.target.value))} />
        </label>
        <label>
          观测时刻（北京时间）
          <span className="row">
            <span>{fmtBj(observedAt, true)}</span>
            <button type="button" onClick={() => setObservedAt(Date.now())}>刷新</button>
          </span>
        </label>
      </div>

      <div className="row wrap">
        <button type="button" onClick={readSensor}>读取手机方向传感器</button>
        <label className="inline">
          <input type="checkbox" checked={manual} onChange={(e) => setManual(e.target.checked)} />
          手动输入磁偏角（不使用 WMM2025）
        </label>
        {manual ? (
          <label className="inline">
            磁偏角（东偏为正）
            <input type="number" step="0.01" value={manualDecl} onChange={(e) => setManualDecl(Number(e.target.value))} />
          </label>
        ) : null}
      </div>
      {sensorNote ? <p className="note">{sensorNote}</p> : null}
      <p className="note">
        浏览器传感器给出的方位在不同系统上口径不一（磁北 / 真北未统一），本工具不对其做校正；桌面浏览器通常没有该传感器，请手动输入。
      </p>

      {error ? <p className="error">无法计算：{error}</p> : null}

      <table className="kv">
        <tbody>
          <tr><th>真北方位</th><td>{deg(trueBearing)}°</td></tr>
          <tr><th>磁偏角（东偏为正）</th><td>{deg(declination)}°</td></tr>
          <tr><th>校正量（真北 − 磁北）</th><td>{deg(declination)}°</td></tr>
          <tr>
            <th>二十四山</th>
            <td>
              {mountain === null ? '—' : mountain.name + '（中心 ' + mountain.center + '°，偏移 ' + deg(mountain.offsetFromCenter) + '°）'}
            </td>
          </tr>
          <tr><th>后天八卦宫</th><td>{palace === null ? '—' : palace.name + '（中心 ' + palace.center + '°）'}</td></tr>
          {reading !== null ? (
            <>
              <tr><th>水平磁场强度</th><td>{deg(reading.horizontalIntensityNt, 1)} nT</td></tr>
              <tr>
                <th>WMM2025 有效期</th>
                <td>{reading.modelValidRange.start} ~ {reading.modelValidRange.end}（{reading.withinModelLifespan ? '在有效期内' : '已外推'}）</td>
              </tr>
            </>
          ) : null}
        </tbody>
      </table>

      {reading !== null && reading.inBlackoutZone ? (
        <p className="error">该地水平磁场强度低于 2000 nT，处于 blackout 区，罗盘读数不可靠。</p>
      ) : null}
      {reading !== null && reading.inCautionZone ? (
        <p className="note">该地水平磁场强度低于 6000 nT，罗盘精度可能下降。</p>
      ) : null}

      <p className="source">
        {manual ? '磁偏角为手动输入，未使用 WMM2025。' : DECLINATION_SOURCE}
      </p>

      {manual ? (
        <p className="note">手动磁偏角模式下不提供结构化导出：引擎导出要求磁偏角来自 WMM2025 并随结果标注来源。</p>
      ) : (
        <div className="row">
          <button type="button" onClick={doExport} disabled={reading === null}>导出结构化 JSON</button>
          {exportNote ? <span className="note">{exportNote}</span> : null}
        </div>
      )}
    </section>
  );
}
