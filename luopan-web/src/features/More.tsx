import { useState } from 'react';
import Qimen from './Qimen.tsx';
import Ziwei from './Ziwei.tsx';
import Liuyao from './Liuyao.tsx';
import Luban from './Luban.tsx';
import Fengshui from './Fengshui.tsx';
import type { LocationState } from '../lib/appStore.ts';

interface MoreProps {
  readonly location: LocationState;
  readonly syncedBearing: number | null;
  readonly onOpenCityPicker: () => void;
  readonly onToast: (msg: string) => void;
}

type ToolId = 'qimen' | 'ziwei' | 'liuyao' | 'luban' | 'fengshui';

interface ToolDef {
  readonly id: ToolId;
  readonly glyph: string;
  readonly name: string;
  readonly desc: string;
}

const TOOLS: readonly ToolDef[] = [
  { id: 'fengshui', glyph: '宅', name: '风水实测', desc: '立极点 · 八宫归属 · 太阳轨迹；八宅/玄空只排盘' },
  { id: 'qimen', glyph: '遁', name: '奇门遁甲', desc: '定局与五层盘：三奇六仪 · 九星 · 八门 · 八神' },
  { id: 'ziwei', glyph: '紫', name: '紫微斗数', desc: '十二宫 · 十四主星 · 四化 · 亮度 · 命身主' },
  { id: 'liuyao', glyph: '爻', name: '六爻起卦', desc: '时间 / 数字 / 摇钱起卦，京房纳甲装卦' },
  { id: 'luban', glyph: '尺', name: '鲁班尺', desc: '长度落格换算（鲁班尺 / 丁兰尺）' },
];

export default function More({ location, syncedBearing, onOpenCityPicker, onToast }: MoreProps) {
  const [active, setActive] = useState<ToolId | null>(null);

  if (active !== null) {
    const def = TOOLS.find((t) => t.id === active) as ToolDef;
    return (
      <>
        <div className="tool-back-row">
          <button type="button" className="tool-back-btn" onClick={() => setActive(null)}>
            ← 返回工具
          </button>
          <span className="section-label font-serif">{def.name}</span>
        </div>
        {active === 'fengshui' ? (
          <Fengshui location={location} syncedBearing={syncedBearing} onOpenCityPicker={onOpenCityPicker} />
        ) : null}
        {active === 'qimen' ? <Qimen onToast={onToast} /> : null}
        {active === 'ziwei' ? <Ziwei onToast={onToast} /> : null}
        {active === 'liuyao' ? <Liuyao onToast={onToast} /> : null}
        {active === 'luban' ? <Luban onToast={onToast} /> : null}
      </>
    );
  }

  return (
    <>
      <div className="card">
        <div className="card-title-row">
          <h3 className="card-title">工具与排盘</h3>
        </div>
        <p className="note-text">以下模块均只做计算与排布，不含吉凶断言、预测或改运建议。</p>
      </div>
      <div className="more-grid">
        {TOOLS.map((t) => (
          <button key={t.id} type="button" className="more-card" onClick={() => setActive(t.id)}>
            <span className="more-glyph font-serif">{t.glyph}</span>
            <span className="more-body">
              <span className="more-name">{t.name}</span>
              <span className="more-desc">{t.desc}</span>
            </span>
            <span className="more-arrow">›</span>
          </button>
        ))}
      </div>
    </>
  );
}
