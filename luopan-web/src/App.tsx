import { useEffect, useState } from 'react';
import Compass from './features/Compass.tsx';
import Almanac from './features/Almanac.tsx';
import Yijing from './features/Yijing.tsx';
import Bazi from './features/Bazi.tsx';
import Sunlight from './features/Sunlight.tsx';
import More from './features/More.tsx';
import SplashOverlay from './components/SplashOverlay.tsx';
import CityPickerSheet from './components/CityPickerSheet.tsx';
import SettingsSheet from './components/SettingsSheet.tsx';
import {
  clearAllLocalData,
  DEFAULT_LOCATION,
  loadLocation,
  loadTheme,
  saveLocation,
  saveTheme,
  type LocationState,
  type ThemeMode,
} from './lib/appStore.ts';
import { syncSystemBarTheme } from './lib/nativeBridge.ts';
import { hexagramByPalaceName } from './lib/yijing.ts';

type Tab = 'compass' | 'almanac' | 'yijing' | 'bazi' | 'sunlight' | 'more';

function CompassIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <circle cx="12" cy="12" r="9" />
      <polygon points="15.5 8.5 13.4 13.4 8.5 15.5 10.6 10.6 15.5 8.5" fill="currentColor" stroke="none" />
    </svg>
  );
}

function AlmanacIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <rect x="4" y="5" width="16" height="15" rx="2" />
      <line x1="4" y1="10" x2="20" y2="10" />
      <line x1="8" y1="3" x2="8" y2="6" />
      <line x1="16" y1="3" x2="16" y2="6" />
      <circle cx="12" cy="15" r="2.2" />
    </svg>
  );
}

function YijingIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
      <line x1="5" y1="6.5" x2="19" y2="6.5" />
      <line x1="5" y1="12" x2="10.2" y2="12" />
      <line x1="13.8" y1="12" x2="19" y2="12" />
      <line x1="5" y1="17.5" x2="19" y2="17.5" />
    </svg>
  );
}

function BaziIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <rect x="4" y="4" width="6.5" height="16" rx="1.5" />
      <rect x="13.5" y="4" width="6.5" height="16" rx="1.5" />
      <line x1="4" y1="12" x2="10.5" y2="12" />
      <line x1="13.5" y1="12" x2="20" y2="12" />
    </svg>
  );
}

function MoreIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <rect x="4" y="4" width="7" height="7" rx="1.6" />
      <rect x="13" y="4" width="7" height="7" rx="1.6" />
      <rect x="4" y="13" width="7" height="7" rx="1.6" />
      <rect x="13" y="13" width="7" height="7" rx="1.6" />
    </svg>
  );
}

function SunlightIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <circle cx="12" cy="12" r="4" />
      <line x1="12" y1="3" x2="12" y2="5" />
      <line x1="12" y1="19" x2="12" y2="21" />
      <line x1="3" y1="12" x2="5" y2="12" />
      <line x1="19" y1="12" x2="21" y2="12" />
      <line x1="5.6" y1="5.6" x2="7.1" y2="7.1" />
      <line x1="16.9" y1="16.9" x2="18.4" y2="18.4" />
      <line x1="5.6" y1="18.4" x2="7.1" y2="16.9" />
      <line x1="16.9" y1="7.1" x2="18.4" y2="5.6" />
    </svg>
  );
}

const TABS: ReadonlyArray<{ id: Tab; label: string; icon: () => React.JSX.Element }> = [
  { id: 'compass', label: '罗盘', icon: CompassIcon },
  { id: 'almanac', label: '节气', icon: AlmanacIcon },
  { id: 'yijing', label: '易经', icon: YijingIcon },
  { id: 'bazi', label: '排盘', icon: BaziIcon },
  { id: 'sunlight', label: '日照', icon: SunlightIcon },
  { id: 'more', label: '工具', icon: MoreIcon },
];

export default function App() {
  const [tab, setTab] = useState<Tab>('compass');
  const [showSplash, setShowSplash] = useState(true);
  const [theme, setTheme] = useState<ThemeMode>(() => loadTheme());
  const [location, setLocation] = useState<LocationState>(() => loadLocation());
  const [syncedBearing, setSyncedBearing] = useState<number | null>(null);
  const [selectedYijingBits, setSelectedYijingBits] = useState<number | null>(null);
  const [citySheetOpen, setCitySheetOpen] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [profileVersion, setProfileVersion] = useState(0);
  const [toast, setToast] = useState<string | null>(null);

  useEffect(() => {
    syncSystemBarTheme(theme);
    saveTheme(theme);
  }, [theme]);

  useEffect(() => {
    if (!toast) return;
    const t = window.setTimeout(() => setToast(null), 2600);
    return () => window.clearTimeout(t);
  }, [toast]);

  function handleSelectLocation(loc: LocationState) {
    setLocation(loc);
    saveLocation(loc);
    setToast(`观测位置已切换至 ${loc.cityName}`);
  }

  function handleSyncToSunlight(bearingDeg: number) {
    setSyncedBearing(bearingDeg);
    setTab('sunlight');
    setToast(`已将真北方位 ${bearingDeg.toFixed(1)}° 代入日照分析`);
  }

  function handleOpenYijingByPalace(palaceName: string) {
    const pure = hexagramByPalaceName(palaceName);
    if (pure) {
      setSelectedYijingBits(pure.bits);
      setTab('yijing');
      setToast(`已切换至「${pure.fullName}」（${palaceName}宫本卦）`);
    }
  }

  function handleClearAll() {
    clearAllLocalData();
    setLocation(DEFAULT_LOCATION);
    setProfileVersion((v) => v + 1);
    setToast('已清空本机保存的生辰、收藏与位置记录');
  }

  return (
    <div className="app-shell">
      {showSplash ? <SplashOverlay onDone={() => setShowSplash(false)} /> : null}

      {/* 固定顶栏 */}
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand-group">
            <span className="brand-mark" aria-hidden="true">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none">
                <circle cx="12" cy="12" r="9" stroke="currentColor" strokeWidth="1.8" />
                <polygon points="12,4 14.5,12 12,10.5 9.5,12" fill="currentColor" />
                <polygon points="12,20 14.5,12 12,13.5 9.5,12" fill="currentColor" opacity="0.35" />
              </svg>
            </span>
            <h1 className="brand-title font-serif">真北罗盘</h1>
          </div>

          <div className="topbar-actions">
            <button
              type="button"
              className="icon-btn"
              onClick={() => setCitySheetOpen(true)}
              title="切换观测城市"
            >
              <span>{location.cityName}</span>
              <span style={{ opacity: 0.6 }}>▾</span>
            </button>
            <button
              type="button"
              className="icon-btn square"
              onClick={() => setTheme((t) => (t === 'paper' ? 'ink' : 'paper'))}
              aria-label="切换日间/暗夜主题"
              title={theme === 'paper' ? '切换墨玉暗夜' : '切换宣纸日间'}
            >
              {theme === 'paper' ? '☾' : '☀'}
            </button>
            <button
              type="button"
              className="icon-btn square"
              onClick={() => setSettingsOpen(true)}
              aria-label="打开设置与声明"
              title="设置与口径"
            >
              ⚙
            </button>
          </div>
        </div>
      </header>

      {/* 独立滚动主内容区 */}
      <main className="main-scroll">
        <div className="main-container">
          {tab === 'compass' ? (
            <Compass
              location={location}
              onOpenCityPicker={() => setCitySheetOpen(true)}
              onSyncToSunlight={handleSyncToSunlight}
              onOpenYijingByPalace={handleOpenYijingByPalace}
              onToast={setToast}
            />
          ) : null}
          {tab === 'almanac' ? <Almanac onToast={setToast} /> : null}
          {tab === 'yijing' ? (
            <Yijing
              externalBits={selectedYijingBits}
              profileVersion={profileVersion}
              onToast={setToast}
            />
          ) : null}
          {tab === 'bazi' ? (
            <Bazi location={location} profileVersion={profileVersion} onToast={setToast} />
          ) : null}
          {tab === 'sunlight' ? (
            <Sunlight
              location={location}
              syncedBearing={syncedBearing}
              onOpenCityPicker={() => setCitySheetOpen(true)}
            />
          ) : null}
          {tab === 'more' ? (
            <More
              location={location}
              syncedBearing={syncedBearing}
              onOpenCityPicker={() => setCitySheetOpen(true)}
              onToast={setToast}
            />
          ) : null}

          <footer className="app-footer">
            <p>本工具只做天文与历法计算，不含吉凶断言、预测或改运建议。</p>
            <p>AI 生成，文化参考。AI 只做计算与解释，不做判断，不回答人生决策类问题。</p>
            <p>磁偏角数据来源为 NOAA WMM2025，本产品与 NOAA 无关联，未获其背书。</p>
            <p>生辰只保存在本机浏览器，可导出、可删除；本版本不含任何埋点。</p>
          </footer>
        </div>
      </main>

      {/* 固定底部主导航 */}
      <nav className="bottom-nav" aria-label="主导航">
        <div className="bottom-nav-inner">
          {TABS.map((t) => {
            const Icon = t.icon;
            return (
              <button
                key={t.id}
                type="button"
                className={`nav-item${tab === t.id ? ' active' : ''}`}
                onClick={() => setTab(t.id)}
              >
                <Icon />
                <span>{t.label}</span>
              </button>
            );
          })}
        </div>
      </nav>

      <CityPickerSheet
        open={citySheetOpen}
        current={location}
        onSelect={handleSelectLocation}
        onClose={() => setCitySheetOpen(false)}
      />

      <SettingsSheet
        open={settingsOpen}
        theme={theme}
        onThemeChange={setTheme}
        onClearAllData={handleClearAll}
        onClose={() => setSettingsOpen(false)}
      />

      {toast ? <div className="toast">{toast}</div> : null}
    </div>
  );
}
