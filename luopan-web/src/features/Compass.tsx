import { useEffect, useState } from 'react';
import {
  luopanReading,
  trueBearingFromMagnetic,
  mountainOf,
  palaceOf,
  normalizeBearing,
  DECLINATION_SOURCE,
  exportCompassReading,
  canonicalJson,
  validateExport,
  type LuopanReading,
} from '@luopan/core';
import LuopanDial from '../components/LuopanDial.tsx';
import CompassMapView from '../components/CompassMapView.tsx';
import CompassArView from '../components/CompassArView.tsx';
import type { LocationState } from '../lib/appStore.ts';
import { deg, fmtBj, fmtSignedDeg, oppositeBearing } from '../lib/format.ts';
import {
  exportJsonSmart,
  hasNativeCompassSensor,
  isNativeAndroid,
  startNativeCompass,
  stopNativeCompass,
  type NativeCompassSample,
} from '../lib/nativeBridge.ts';

interface OrientationEventWithHeading extends DeviceOrientationEvent {
  webkitCompassHeading?: number;
}

interface CompassProps {
  readonly location: LocationState;
  readonly onOpenCityPicker: () => void;
  readonly onSyncToSunlight: (trueBearingDeg: number) => void;
  readonly onOpenYijingByPalace: (palaceName: string) => void;
  readonly onToast: (msg: string) => void;
}

export default function Compass({
  location,
  onOpenCityPicker,
  onSyncToSunlight,
  onOpenYijingByPalace,
  onToast,
}: CompassProps) {
  const nativeSensorAvailable = isNativeAndroid() && hasNativeCompassSensor();
  const [magnetic, setMagnetic] = useState(45);
  const [manualDeclMode, setManualDeclMode] = useState(false);
  const [manualDecl, setManualDecl] = useState(-6.5);
  const [observedAt, setObservedAt] = useState(() => Date.now());
  const [liveSensor, setLiveSensor] = useState(nativeSensorAvailable);
  const [locked, setLocked] = useState(false);
  const [nativeSample, setNativeSample] = useState<NativeCompassSample | null>(null);
  const [webSensorNote, setWebSensorNote] = useState('');
  const [showCalibTip, setShowCalibTip] = useState(false);
  const [showPro, setShowPro] = useState(false);
  const [view, setView] = useState<'dial' | 'map' | 'ar'>('dial');

  // 原生 Android 连续传感器监听
  useEffect(() => {
    if (!nativeSensorAvailable || !liveSensor || locked) {
      stopNativeCompass();
      return;
    }
    const ok = startNativeCompass((sample) => {
      setNativeSample(sample);
      setMagnetic(Number(normalizeBearing(sample.heading).toFixed(1)));
    });
    if (!ok) {
      setLiveSensor(false);
      setWebSensorNote('未检测到可用磁场传感器，已切换为手拨盘模式。');
    }
    return () => {
      stopNativeCompass();
    };
  }, [nativeSensorAvailable, liveSensor, locked]);

  // Web 浏览器端传感器触发（用于非原生端体验）
  function triggerWebSensor() {
    if (nativeSensorAvailable) {
      setLocked(false);
      setLiveSensor((v) => !v);
      return;
    }

    let settled = false;
    let timer: number | undefined;

    function cleanup() {
      window.removeEventListener('deviceorientationabsolute', onOrientation);
      window.removeEventListener('deviceorientation', onOrientation);
      if (timer !== undefined) window.clearTimeout(timer);
    }

    function finish(message: string) {
      if (settled) return;
      settled = true;
      cleanup();
      setWebSensorNote(message);
    }

    function onOrientation(ev: Event) {
      const e = ev as OrientationEventWithHeading;
      let heading: number | null = null;
      if (typeof e.webkitCompassHeading === 'number') {
        heading = e.webkitCompassHeading;
      } else if (e.absolute === true && typeof e.alpha === 'number') {
        heading = (360 - e.alpha) % 360;
      }
      if (heading === null) return;
      setLocked(false);
      setMagnetic(Number(normalizeBearing(heading).toFixed(1)));
      finish('已读取设备方向 ' + heading.toFixed(1) + '°（如与真北有差，可直接手拨盘面微调）。');
    }

    const start = () => {
      window.addEventListener('deviceorientationabsolute', onOrientation);
      window.addEventListener('deviceorientation', onOrientation);
      setWebSensorNote('正在读取方向传感器…');
      timer = window.setTimeout(() => finish('当前浏览器未提供绝对方向读数，请直接拨动罗盘或手动输入角度。'), 2000);
    };

    const ctor = (window as unknown as {
      DeviceOrientationEvent?: { requestPermission?: () => Promise<string> };
    }).DeviceOrientationEvent;
    const req = ctor?.requestPermission;
    if (typeof req === 'function') {
      req()
        .then((r) => {
          if (r === 'granted') start();
          else setWebSensorNote('未获得传感器权限，请直接拨动罗盘。');
        })
        .catch(() => setWebSensorNote('申请传感器权限失败，请直接拨动罗盘。'));
    } else {
      start();
    }
  }

  let reading: LuopanReading | null = null;
  let error = '';
  if (!manualDeclMode) {
    try {
      reading = luopanReading(magnetic, location.lat, location.lon, observedAt);
    } catch (e) {
      error = e instanceof Error ? e.message : String(e);
    }
  }

  const trueBearing =
    reading !== null
      ? reading.trueBearing
      : trueBearingFromMagnetic(magnetic, manualDecl);
  const declination = reading !== null ? reading.declination : manualDecl;
  const mountain = reading !== null ? reading.mountain : mountainOf(trueBearing);
  const palace = reading !== null ? reading.palace : palaceOf(trueBearing);
  const sitMountain = mountainOf(oppositeBearing(trueBearing));

  // 磁场干扰判断（地磁一般 25~65 µT，过低/过高或 accuracy <= 1 提示校准）
  const fieldUt = nativeSample ? nativeSample.fieldUt : null;
  const lowAccuracy = nativeSample ? nativeSample.accuracy <= 1 : false;
  const interference =
    fieldUt !== null && (fieldUt < 20 || fieldUt > 78 || lowAccuracy);

  function handleDragDelta(deltaDeg: number) {
    if (liveSensor) setLiveSensor(false);
    setMagnetic((prev) => Number(normalizeBearing(prev + deltaDeg).toFixed(1)));
  }

  function handleManualHeading(deg: number) {
    setLiveSensor(false);
    setMagnetic(Number(normalizeBearing(deg).toFixed(1)));
  }

  async function doExport() {
    if (reading === null) return;
    const env = exportCompassReading(
      reading,
      {
        containsPersonalData: false,
        fields: {
          magneticBearing: magnetic,
          latitude: location.lat,
          longitude: location.lon,
          observedAtUtcMs: observedAt,
        },
      },
      Date.now(),
    );
    const v = validateExport(env);
    if (!v.ok) {
      onToast('导出校验失败：' + v.errors.join('；'));
      return;
    }
    const mode = await exportJsonSmart('luopan-compass-' + observedAt + '.json', canonicalJson(env));
    onToast(mode === 'native' ? '已调起系统分享/保存 JSON 测量记录' : '已导出结构化 JSON');
  }

  return (
    <>
      {/* 顶部位置与磁场环境状态栏 */}
      <div className="card" style={{ padding: '10px 12px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <button type="button" className="pill ghost" onClick={onOpenCityPicker}>
            <span>📍 {location.cityName}</span>
            <span className="tabular" style={{ color: 'var(--gold)', fontWeight: 700 }}>
              磁偏角 {fmtSignedDeg(declination, 2)}°
            </span>
          </button>

          {nativeSample ? (
            <button
              type="button"
              className={`badge ${interference ? 'badge-warn' : 'badge-ok'}`}
              style={{ border: 'none', cursor: 'pointer' }}
              onClick={() => setShowCalibTip((v) => !v)}
            >
              <span>{interference ? '⚠ 磁干扰 · 建议 8 字校准' : '● 地磁稳定'}</span>
              <span className="tabular">{nativeSample.fieldUt.toFixed(0)}µT</span>
            </button>
          ) : (
            <button
              type="button"
              className="badge badge-gold"
              style={{ border: 'none', cursor: 'pointer' }}
              onClick={() => setShowCalibTip((v) => !v)}
            >
              {nativeSensorAvailable ? '传感已暂停 · 可手拨' : '手动拨盘 / WMM2025'}
            </button>
          )}
        </div>

        {showCalibTip ? (
          <div className="card-subtle" style={{ marginTop: 10, fontSize: '0.8rem' }}>
            <strong>8 字校准与防干扰提示：</strong>
            手持手机在空中画「∞」字绕转 2～3 圈，尽量远离金属防盗门、磁吸手机壳、音响或强电箱。若室内钢筋干扰大，可在阳台或室外测得朝向后点击「🔒 锁定读数」。
          </div>
        ) : null}
      </div>

      {/* 视图切换：表盘 / 地图 / AR */}
      <div className="pill-row" style={{ justifyContent: 'center' }}>
        <button type="button" className={`pill${view === 'dial' ? ' active' : ''}`} onClick={() => setView('dial')}>
          ◎ 表盘
        </button>
        <button type="button" className={`pill${view === 'map' ? ' active' : ''}`} onClick={() => setView('map')}>
          ▦ 地图
        </button>
        <button type="button" className={`pill${view === 'ar' ? ' active' : ''}`} onClick={() => setView('ar')}>
          ▷ AR
        </button>
      </div>

      {view === 'dial' ? (
        <>
      {/* 主角：高清三层罗盘表盘 */}
      <div className="card dial-stage">
        <LuopanDial
          trueBearing={trueBearing}
          magneticBearing={magnetic}
          declination={declination}
          mountain={mountain}
          palace={palace}
          locked={locked}
          onManualDragDelta={handleDragDelta}
        />

        <div className="pill-row" style={{ justifyContent: 'center' }}>
          <button
            type="button"
            className={`pill${liveSensor && !locked ? ' active' : ''}`}
            onClick={triggerWebSensor}
          >
            {nativeSensorAvailable
              ? liveSensor && !locked
                ? '● 实时传感中'
                : '▶ 恢复实时传感'
              : '🧭 读取方向传感器'}
          </button>

          <button
            type="button"
            className={`pill gold${locked ? ' active' : ''}`}
            onClick={() => setLocked((v) => !v)}
          >
            {locked ? '🔒 已锁定度数' : '🔓 锁定读数'}
          </button>

          <button
            type="button"
            className="pill"
            onClick={() => onSyncToSunlight(Number(trueBearing.toFixed(1)))}
          >
            ☀ 同步算日照
          </button>
        </div>

        {webSensorNote ? <p className="note-text" style={{ textAlign: 'center' }}>{webSensorNote}</p> : null}
        {!locked ? (
          <p className="note-text" style={{ textAlign: 'center' }}>
            提示：单指按住盘面可顺逆拨盘微调，红尖指针即真实磁北与真北偏角对照
          </p>
        ) : null}
      </div>

      {error ? <div className="error-box">无法计算：{error}</div> : null}

      {/* 真北核心三联读数卡 */}
      <div className="card">
        <div className="reading-hero">
          <div>
            <div className="section-label">真北校正方位（True North）</div>
            <div className="reading-deg tabular">{deg(trueBearing, 2)}°</div>
          </div>
          <div style={{ textAlign: 'right' }}>
            <div className="section-label">几何坐向参考</div>
            <div className="reading-facing font-serif">
              坐{sitMountain.name}向{mountain.name}
            </div>
          </div>
        </div>

        <div
          className="pill-row"
          style={{
            marginTop: 10,
            paddingTop: 10,
            borderTop: '1px solid var(--border)',
            fontSize: '0.82rem',
            color: 'var(--ink-muted)',
            justifyContent: 'space-between',
          }}
        >
          <span className="tabular">磁北读数：{deg(magnetic, 1)}°</span>
          <span className="tabular">校正量（真−磁）：{fmtSignedDeg(declination, 2)}°</span>
        </div>

        <div className="sub-metrics" style={{ marginTop: 10 }}>
          <div className="metric-box">
            <div className="label">二十四山（每山 15°）</div>
            <div className="value font-serif" style={{ color: 'var(--vermilion)' }}>
              {mountain.name}山
            </div>
            <div className="sub tabular">
              中心 {mountain.center}° · 偏移 {fmtSignedDeg(mountain.offsetFromCenter, 2)}°
            </div>
          </div>
          <div className="metric-box">
            <div className="label">后天八卦宫（每宫 45°）</div>
            <div className="value font-serif" style={{ color: 'var(--gold)' }}>
              {palace.name}宫
            </div>
            <div className="sub tabular" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 4 }}>
              <span>中心 {palace.center}°</span>
              <button
                type="button"
                onClick={() => onOpenYijingByPalace(palace.name)}
                style={{
                  border: 'none',
                  background: 'transparent',
                  color: 'var(--vermilion)',
                  fontSize: '0.74rem',
                  fontWeight: 600,
                  padding: 0,
                  cursor: 'pointer',
                }}
              >
                查本宫卦象 ▸
              </button>
            </div>
          </div>
        </div>

        {reading !== null && reading.inBlackoutZone ? (
          <div className="error-box" style={{ marginTop: 10 }}>
            该地水平磁场强度低于 2000 nT，处于地磁盲区（Blackout），罗盘读数不可靠。
          </div>
        ) : null}
        {reading !== null && reading.inCautionZone ? (
          <div className="warn-box" style={{ marginTop: 10 }}>
            该地水平磁场强度低于 6000 nT，处于弱磁场警戒区，精度可能下降。
          </div>
        ) : null}
      </div>
        </>
      ) : null}

      {view === 'map' ? (
        <CompassMapView
          reading={reading}
          trueBearing={trueBearing}
          declination={declination}
          latitude={location.lat}
          longitude={location.lon}
        />
      ) : null}

      {view === 'ar' ? (
        <CompassArView
          reading={reading}
          magnetic={magnetic}
          trueBearing={trueBearing}
          declination={declination}
          onManualHeading={handleManualHeading}
        />
      ) : null}

      {/* 专业参数与导出抽屉 */}
      <div className="accordion">
        <button type="button" className="accordion-trigger" onClick={() => setShowPro((v) => !v)}>
          <span>⚙ 精确微调、WMM2025 核验与结构化导出</span>
          <span>{showPro ? '收起 ▴' : '展开 ▾'}</span>
        </button>

        {showPro ? (
          <div className="accordion-body">
            <div className="form-grid">
              <label className="field">
                磁北读数（0°–359.9°）
                <input
                  type="number"
                  step="0.1"
                  value={magnetic}
                  onChange={(e) => {
                    setLiveSensor(false);
                    setMagnetic(normalizeBearing(Number(e.target.value) || 0));
                  }}
                />
              </label>
              <label className="field">
                观测时刻（北京时间）
                <div style={{ display: 'flex', gap: 6 }}>
                  <input type="text" readOnly value={fmtBj(observedAt, true)} />
                  <button
                    type="button"
                    className="btn btn-sm btn-subtle"
                    onClick={() => setObservedAt(Date.now())}
                    style={{ whiteSpace: 'nowrap' }}
                  >
                    刷新
                  </button>
                </div>
              </label>
            </div>

            <label className="checkbox-row">
              <input
                type="checkbox"
                checked={manualDeclMode}
                onChange={(e) => setManualDeclMode(e.target.checked)}
              />
              <span>手动覆盖磁偏角（不使用 WMM2025 自动计算）</span>
            </label>

            {manualDeclMode ? (
              <label className="field">
                手动磁偏角（东偏为正，度）
                <input
                  type="number"
                  step="0.01"
                  value={manualDecl}
                  onChange={(e) => setManualDecl(Number(e.target.value) || 0)}
                />
              </label>
            ) : null}

            {reading !== null ? (
              <table className="kv-table">
                <tbody>
                  <tr>
                    <th>观测坐标</th>
                    <td className="tabular">
                      北纬 {location.lat.toFixed(4)}°，东经 {location.lon.toFixed(4)}°
                    </td>
                  </tr>
                  <tr>
                    <th>水平磁场强度</th>
                    <td className="tabular">{deg(reading.horizontalIntensityNt, 1)} nT</td>
                  </tr>
                  <tr>
                    <th>WMM2025 有效期</th>
                    <td className="tabular">
                      {reading.modelValidRange.start} ~ {reading.modelValidRange.end}（
                      {reading.withinModelLifespan ? '有效期内' : '已外推'}）
                    </td>
                  </tr>
                </tbody>
              </table>
            ) : null}

            <div className="source-box">
              {manualDeclMode ? '当前为手动输入磁偏角，未使用 WMM2025。' : DECLINATION_SOURCE}
            </div>

            {manualDeclMode ? (
              <p className="note-text">
                手动磁偏角模式下不提供结构化导出：引擎导出规范要求磁偏角源自 WMM2025 并随结果携带来源标注。
              </p>
            ) : (
              <button
                type="button"
                className="btn btn-primary"
                onClick={doExport}
                disabled={reading === null}
              >
                📤 导出结构化 JSON（含口径与来源核验）
              </button>
            )}
          </div>
        ) : null}
      </div>
    </>
  );
}
