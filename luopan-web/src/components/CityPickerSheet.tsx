import { useMemo, useState } from 'react';
import { CITIES, findNearestCity } from '../lib/cities.ts';
import type { LocationState } from '../lib/appStore.ts';
import { requestNativeLocation } from '../lib/nativeBridge.ts';

interface CityPickerSheetProps {
  readonly open: boolean;
  readonly current: LocationState;
  readonly onSelect: (loc: LocationState) => void;
  readonly onClose: () => void;
}

export default function CityPickerSheet({ open, current, onSelect, onClose }: CityPickerSheetProps) {
  const [query, setQuery] = useState('');
  const [locating, setLocating] = useState(false);
  const [locMsg, setLocMsg] = useState('');
  const [customLat, setCustomLat] = useState(String(current.lat));
  const [customLon, setCustomLon] = useState(String(current.lon));
  const [customZone, setCustomZone] = useState(String(current.zone));

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return CITIES;
    return CITIES.filter(
      (c) => c.name.toLowerCase().includes(q) || c.region.toLowerCase().includes(q),
    );
  }, [query]);

  if (!open) return null;

  async function handleGps() {
    setLocating(true);
    setLocMsg('');
    const res = await requestNativeLocation();
    setLocating(false);
    if (!res.ok) {
      setLocMsg(res.reason);
      return;
    }
    const nearest = findNearestCity(res.lat, res.lon);
    const loc: LocationState = {
      cityName: nearest ? `${nearest.name}附近` : '当前定位',
      lat: Number(res.lat.toFixed(4)),
      lon: Number(res.lon.toFixed(4)),
      zone: nearest ? nearest.zone : Math.round(res.lon / 15),
    };
    onSelect(loc);
    onClose();
  }

  function applyCustom() {
    const lat = Number(customLat);
    const lon = Number(customLon);
    const zone = Number(customZone);
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) {
      setLocMsg('纬度需在 -90° ~ 90° 之间。');
      return;
    }
    if (!Number.isFinite(lon) || lon < -180 || lon > 180) {
      setLocMsg('经度需在 -180° ~ 180° 之间。');
      return;
    }
    if (!Number.isFinite(zone) || zone < -12 || zone > 14) {
      setLocMsg('时区偏移需在 -12 ~ +14 小时之间。');
      return;
    }
    const nearest = findNearestCity(lat, lon);
    onSelect({
      cityName: nearest && Math.hypot(nearest.lat - lat, nearest.lon - lon) < 0.08 ? nearest.name : '自定义坐标',
      lat: Number(lat.toFixed(4)),
      lon: Number(lon.toFixed(4)),
      zone,
    });
    onClose();
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet" onClick={(e) => e.stopPropagation()}>
        <div className="sheet-handle" />
        <div className="sheet-header">
          <h3>选择观测城市 / 经纬度</h3>
          <button type="button" className="btn btn-sm btn-subtle" onClick={onClose}>
            关闭
          </button>
        </div>

        <div className="sheet-scroll">
          <div style={{ display: 'flex', gap: 8 }}>
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="搜索城市或省份（如：北京、成都、东京）"
              style={{
                flex: 1,
                padding: '9px 12px',
                borderRadius: 10,
                border: '1px solid var(--border-strong)',
                background: 'var(--surface-2)',
                color: 'var(--ink)',
                fontSize: '0.9rem',
              }}
            />
            <button type="button" className="btn btn-sm btn-jade" onClick={handleGps} disabled={locating}>
              {locating ? '定位中…' : '获取当前位置'}
            </button>
          </div>

          {locMsg ? <div className="warn-box">{locMsg}</div> : null}

          <div className="note-text">
            当前生效：<strong>{current.cityName}</strong>（北纬 {current.lat.toFixed(2)}°，东经 {current.lon.toFixed(2)}°，UTC{current.zone >= 0 ? `+${current.zone}` : current.zone}）
          </div>

          <div className="pill-row">
            {filtered.map((c) => {
              const active = c.name === current.cityName && Math.abs(c.lat - current.lat) < 0.05;
              return (
                <button
                  key={`${c.name}-${c.region}`}
                  type="button"
                  className={`pill${active ? ' active' : ''}`}
                  onClick={() => {
                    onSelect({
                      cityName: c.name,
                      lat: c.lat,
                      lon: c.lon,
                      zone: c.zone,
                    });
                    onClose();
                  }}
                >
                  <span>{c.name}</span>
                  <span style={{ fontSize: '0.72rem', opacity: active ? 0.85 : 0.6 }}>{c.region}</span>
                </button>
              );
            })}
            {filtered.length === 0 ? <span className="note-text">未匹配到内置城市，请在下方手动输入经纬度。</span> : null}
          </div>

          <div className="card-subtle">
            <div style={{ fontSize: '0.85rem', fontWeight: 600, marginBottom: 8 }}>自定义经纬度</div>
            <div className="form-grid">
              <label className="field">
                纬度（北纬为正）
                <input type="number" step="0.0001" value={customLat} onChange={(e) => setCustomLat(e.target.value)} />
              </label>
              <label className="field">
                经度（东经为正）
                <input type="number" step="0.0001" value={customLon} onChange={(e) => setCustomLon(e.target.value)} />
              </label>
              <label className="field">
                时区（小时）
                <input type="number" step="0.5" value={customZone} onChange={(e) => setCustomZone(e.target.value)} />
              </label>
            </div>
            <div style={{ marginTop: 10, display: 'flex', justifyContent: 'flex-end' }}>
              <button type="button" className="btn btn-sm btn-primary" onClick={applyCustom}>
                应用自定义坐标
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
