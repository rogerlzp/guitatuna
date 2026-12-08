import { useState } from 'react';
import Compass from './features/Compass.tsx';
import Almanac from './features/Almanac.tsx';
import Bazi from './features/Bazi.tsx';
import Sunlight from './features/Sunlight.tsx';

type Tab = 'compass' | 'almanac' | 'bazi' | 'sunlight';
const TABS: ReadonlyArray<{ id: Tab; label: string }> = [
  { id: 'compass', label: '罗盘' },
  { id: 'almanac', label: '每日一节气' },
  { id: 'bazi', label: '八字' },
  { id: 'sunlight', label: '日照' },
];

export default function App() {
  const [tab, setTab] = useState<Tab>('compass');
  return (
    <div className="app">
      <header>
        <h1>罗盘 · 历法工具</h1>
        <nav>
          {TABS.map((t) => (
            <button
              key={t.id}
              type="button"
              className={tab === t.id ? 'tab active' : 'tab'}
              onClick={() => setTab(t.id)}
            >
              {t.label}
            </button>
          ))}
        </nav>
      </header>

      <main>
        {tab === 'compass' ? <Compass /> : null}
        {tab === 'almanac' ? <Almanac /> : null}
        {tab === 'bazi' ? <Bazi /> : null}
        {tab === 'sunlight' ? <Sunlight /> : null}
      </main>

      <footer>
        <p>本工具只做天文与历法计算，不含吉凶断言、预测或改运建议。</p>
        <p>AI 生成，文化参考。AI 只做计算与解释，不做判断，不回答人生决策类问题。</p>
        <p>磁偏角数据来源为 NOAA WMM2025，本产品与 NOAA 无关联，未获其背书。</p>
        <p>生辰只保存在本机浏览器，可导出、可删除；本版本不含任何埋点。</p>
      </footer>
    </div>
  );
}
