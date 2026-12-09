import { useEffect, useMemo, useState } from 'react';
import {
  HEXAGRAMS,
  HOUTIAN_PALACE_ORDER,
  TRIGRAMS,
  YIJING_SOURCE_NOTE,
  bianGuaBits,
  buildYijingExportJson,
  cuoGuaBits,
  dailyStudyHexagram,
  hexagramByBits,
  hexagramByTrigrams,
  hexagramsInPalace,
  huGuaBits,
  jingfangPalaceOf,
  trigramByBits,
  zongGuaBits,
} from '../lib/yijing.ts';
import { HexagramInteractive, MiniHexagramSvg } from '../components/HexagramSvg.tsx';
import { loadFavoriteHexagrams, saveFavoriteHexagrams } from '../lib/appStore.ts';
import { exportJsonSmart } from '../lib/nativeBridge.ts';

type SubView = 'study' | 'table' | 'bagua';
type TableGroup = 'kingwen' | 'palace' | 'favorites';

interface YijingProps {
  readonly externalBits: number | null;
  readonly profileVersion: number;
  readonly onToast: (msg: string) => void;
}

export default function Yijing({ externalBits, profileVersion, onToast }: YijingProps) {
  const [subView, setSubView] = useState<SubView>('study');
  const [bits, setBits] = useState<number>(() => externalBits ?? dailyStudyHexagram().bits);
  const [movingMask, setMovingMask] = useState(0);
  const [search, setSearch] = useState('');
  const [tableGroup, setTableGroup] = useState<TableGroup>('kingwen');
  const [favorites, setFavorites] = useState<number[]>(() => loadFavoriteHexagrams());

  // 外部（如罗盘页「查本宫卦象」）传入指定卦位时同步切换
  useEffect(() => {
    if (externalBits !== null) {
      setBits(externalBits & 0b111111);
      setMovingMask(0);
      setSubView('study');
    }
  }, [externalBits]);

  // 外部清空本地数据时同步刷新收藏
  useEffect(() => {
    setFavorites(loadFavoriteHexagrams());
  }, [profileVersion]);

  const hex = hexagramByBits(bits);
  const upperT = trigramByBits(hex.upper);
  const lowerT = trigramByBits(hex.lower);
  const jingfang = jingfangPalaceOf(hex.bits);
  const isFav = favorites.includes(hex.bits);

  const cuoHex = hexagramByBits(cuoGuaBits(hex.bits));
  const zongHex = hexagramByBits(zongGuaBits(hex.bits));
  const huHex = hexagramByBits(huGuaBits(hex.bits));
  const zhiHex = movingMask !== 0 ? hexagramByBits(bianGuaBits(hex.bits, movingMask)) : null;

  function selectHex(nextBits: number) {
    setBits(nextBits & 0b111111);
    setMovingMask(0);
    setSubView('study');
  }

  function toggleLine(index: number) {
    setBits((prev) => prev ^ (1 << index));
  }

  function toggleMoving(index: number) {
    setMovingMask((prev) => prev ^ (1 << index));
  }

  function toggleFavorite() {
    const next = isFav ? favorites.filter((x) => x !== hex.bits) : [hex.bits, ...favorites];
    setFavorites(next);
    saveFavoriteHexagrams(next);
    onToast(isFav ? `已取消收藏「${hex.fullName}」` : `已收藏「${hex.fullName}」至本机`);
  }

  async function doExport() {
    const text = buildYijingExportJson(hex, movingMask);
    const mode = await exportJsonSmart(`luopan-yijing-${hex.number}-${hex.name}.json`, text);
    onToast(mode === 'native' ? `已调起分享/保存「${hex.fullName}」JSON` : `已导出「${hex.fullName}」JSON`);
  }

  const filteredHexagrams = useMemo(() => {
    const q = search.trim();
    const base =
      tableGroup === 'favorites'
        ? HEXAGRAMS.filter((h) => favorites.includes(h.bits))
        : HEXAGRAMS;
    if (!q) return base;
    return base.filter((h) => {
      const u = trigramByBits(h.upper);
      const l = trigramByBits(h.lower);
      return (
        h.name.includes(q) ||
        h.fullName.includes(q) ||
        String(h.number) === q ||
        u.nature.includes(q) ||
        l.nature.includes(q) ||
        h.judgement.includes(q) ||
        h.image.includes(q)
      );
    });
  }, [search, tableGroup, favorites]);

  const dailyHex = dailyStudyHexagram();

  return (
    <>
      {/* 顶部合规与功能导航条 */}
      <div className="card" style={{ padding: '10px 12px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8, flexWrap: 'wrap' }}>
          <span className="badge badge-gold">📖 通行本《周易》原典与卦象结构</span>
          <button
            type="button"
            className="btn btn-sm btn-subtle"
            onClick={() => {
              selectHex(dailyHex.bits);
              onToast(`今日品读：第 ${dailyHex.number} 卦「${dailyHex.fullName}」`);
            }}
          >
            今日一卦 · {dailyHex.name}
          </button>
        </div>

        <div className="pill-row" style={{ marginTop: 10 }}>
          <button
            type="button"
            className={`pill${subView === 'study' ? ' active' : ''}`}
            onClick={() => setSubView('study')}
          >
            演卦结构
          </button>
          <button
            type="button"
            className={`pill${subView === 'table' ? ' active' : ''}`}
            onClick={() => setSubView('table')}
          >
            六十四卦表
          </button>
          <button
            type="button"
            className={`pill${subView === 'bagua' ? ' active' : ''}`}
            onClick={() => setSubView('bagua')}
          >
            八卦方位
          </button>
        </div>
      </div>

      {/* 子视图 A：演卦结构与原典研读 */}
      {subView === 'study' ? (
        <>
          {/* 上下卦速选 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">上下卦组合</h3>
              <span className="section-label">
                上{upperT.name}（{upperT.nature}）· 下{lowerT.name}（{lowerT.nature}）
              </span>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
              <div>
                <div className="section-label" style={{ marginBottom: 4 }}>上卦（外卦）</div>
                <div className="trigram-grid">
                  {TRIGRAMS.map((t) => (
                    <button
                      key={`u-${t.bits}`}
                      type="button"
                      className={`trigram-btn${hex.upper === t.bits ? ' active' : ''}`}
                      onClick={() => selectHex(hexagramByTrigrams(t.bits, hex.lower).bits)}
                    >
                      <span className="trigram-sym">{t.symbol}</span>
                      <span className="font-serif">{t.name}·{t.nature}</span>
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <div className="section-label" style={{ marginBottom: 4 }}>下卦（内卦）</div>
                <div className="trigram-grid">
                  {TRIGRAMS.map((t) => (
                    <button
                      key={`l-${t.bits}`}
                      type="button"
                      className={`trigram-btn${hex.lower === t.bits ? ' active' : ''}`}
                      onClick={() => selectHex(hexagramByTrigrams(hex.upper, t.bits).bits)}
                    >
                      <span className="trigram-sym">{t.symbol}</span>
                      <span className="font-serif">{t.name}·{t.nature}</span>
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </div>

          {/* 交互六爻仪 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">
                第 {hex.number} 卦 · <span className="font-serif">{hex.fullName}</span>
              </h3>
              <span className="badge badge-ok">
                {jingfang.palaceName}宫 · {jingfang.rankLabel}
              </span>
            </div>

            <div className={zhiHex ? 'hex-compare-grid' : undefined}>
              <div>
                {zhiHex ? <div className="section-label" style={{ marginBottom: 6 }}>本卦：{hex.fullName}</div> : null}
                <HexagramInteractive
                  bits={hex.bits}
                  movingMask={movingMask}
                  onToggleLine={toggleLine}
                  onToggleMoving={toggleMoving}
                />
              </div>

              {zhiHex ? (
                <div className="card-subtle" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}>
                  <div>
                    <div className="section-label" style={{ marginBottom: 6 }}>
                      之卦（动爻推演）：
                    </div>
                    <div className="font-serif" style={{ fontSize: '1.15rem', fontWeight: 700, color: 'var(--vermilion)' }}>
                      {zhiHex.fullName}
                    </div>
                    <div className="note-text" style={{ marginTop: 2 }}>第 {zhiHex.number} 卦</div>
                  </div>
                  <div style={{ margin: '10px 0' }}>
                    <MiniHexagramSvg bits={zhiHex.bits} size={56} />
                  </div>
                  <button
                    type="button"
                    className="btn btn-sm btn-primary"
                    onClick={() => selectHex(zhiHex.bits)}
                  >
                    切入研读之卦 ▸
                  </button>
                </div>
              ) : null}
            </div>

            <p className="note-text" style={{ marginTop: 8 }}>
              点击爻条可切换阴阳；点击右侧圆点（· / ○ / ×）可标定动爻推演「之卦」。
            </p>

            <div className="pill-row" style={{ marginTop: 10 }}>
              {movingMask !== 0 ? (
                <button type="button" className="pill ghost" onClick={() => setMovingMask(0)}>
                  清空动爻
                </button>
              ) : null}
              <button
                type="button"
                className={`pill gold${isFav ? ' active' : ''}`}
                onClick={toggleFavorite}
              >
                {isFav ? '★ 已收藏' : '☆ 收藏本卦'}
              </button>
              <button type="button" className="pill" onClick={doExport}>
                📤 导出原典 JSON
              </button>
            </div>
          </div>

          {/* 《周易》通行本原典 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">《周易》古籍原文</h3>
              <span className="section-label">
                上{upperT.nature}（{upperT.houtianDir}）下{lowerT.nature}（{lowerT.houtianDir}）
              </span>
            </div>

            <div className="classics-block">
              <div className="classics-tag">卦辞</div>
              <p className="classics-text font-serif">{hex.judgement}</p>
            </div>

            <div className="classics-block" style={{ marginTop: 10 }}>
              <div className="classics-tag">大象传</div>
              <p className="classics-text font-serif">{hex.image}</p>
            </div>

            <div className="source-box" style={{ marginTop: 12 }}>
              {YIJING_SOURCE_NOTE}
            </div>
          </div>

          {/* 错综互变关联卦 */}
          <div className="card">
            <div className="card-title-row">
              <h3 className="card-title">卦象结构变换</h3>
              <span className="section-label">点击卡片切换研读</span>
            </div>

            <div className="relation-grid">
              {[
                { label: '错卦（阴阳全反）', target: cuoHex },
                { label: '综卦（180°倒置）', target: zongHex },
                { label: '互卦（二三四/三四五）', target: huHex },
              ].map((rel) => (
                <button
                  key={rel.label}
                  type="button"
                  className="relation-card"
                  onClick={() => selectHex(rel.target.bits)}
                >
                  <MiniHexagramSvg bits={rel.target.bits} size={32} />
                  <div style={{ textAlign: 'left', minWidth: 0 }}>
                    <div className="section-label">{rel.label}</div>
                    <div className="font-serif" style={{ fontWeight: 700, fontSize: '0.98rem' }}>
                      第{rel.target.number}卦 · {rel.target.fullName}
                    </div>
                  </div>
                </button>
              ))}
            </div>
          </div>
        </>
      ) : null}

      {/* 子视图 B：六十四卦表 */}
      {subView === 'table' ? (
        <>
          <div className="card">
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="搜索卦名、序号或自然象（如：既济、雷、天行健）"
              style={{
                width: '100%',
                padding: '9px 12px',
                borderRadius: 10,
                border: '1px solid var(--border-strong)',
                background: 'var(--surface-2)',
                color: 'var(--ink)',
                fontSize: '0.9rem',
              }}
            />

            <div className="pill-row" style={{ marginTop: 10 }}>
              <button
                type="button"
                className={`pill${tableGroup === 'kingwen' ? ' active' : ''}`}
                onClick={() => setTableGroup('kingwen')}
              >
                周易序（64）
              </button>
              <button
                type="button"
                className={`pill${tableGroup === 'palace' ? ' active' : ''}`}
                onClick={() => setTableGroup('palace')}
              >
                京房八宫
              </button>
              <button
                type="button"
                className={`pill${tableGroup === 'favorites' ? ' active' : ''}`}
                onClick={() => setTableGroup('favorites')}
              >
                本机收藏（{favorites.length}）
              </button>
            </div>
          </div>

          {tableGroup === 'palace' && !search.trim() ? (
            HOUTIAN_PALACE_ORDER.map((pName) => {
              const list = hexagramsInPalace(pName);
              const t = TRIGRAMS.find((x) => x.name === pName);
              return (
                <div key={pName} className="card">
                  <div className="card-title-row">
                    <h3 className="card-title font-serif">
                      {t?.symbol} {pName}宫八卦（五行{t?.element} · 后天{t?.houtianDir}）
                    </h3>
                  </div>
                  <div className="hex-grid-2">
                    {list.map((h) => {
                      const jf = jingfangPalaceOf(h.bits);
                      return (
                        <button
                          key={h.bits}
                          type="button"
                          className={`hex-grid-item${h.bits === bits ? ' active' : ''}`}
                          onClick={() => selectHex(h.bits)}
                        >
                          <MiniHexagramSvg bits={h.bits} size={28} />
                          <div style={{ textAlign: 'left', minWidth: 0 }}>
                            <div className="font-serif" style={{ fontWeight: 700, fontSize: '0.92rem' }}>
                              {h.fullName}
                            </div>
                            <div className="note-text">
                              第{h.number}卦 · {jf.rankLabel}
                            </div>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                </div>
              );
            })
          ) : (
            <div className="card">
              {filteredHexagrams.length === 0 ? (
                <p className="note-text">
                  {tableGroup === 'favorites'
                    ? '暂无收藏卦象，可在「演卦结构」页点击“收藏本卦”。'
                    : '未检索到匹配卦象。'}
                </p>
              ) : (
                <div className="hex-grid-2">
                  {filteredHexagrams.map((h) => {
                    const u = trigramByBits(h.upper);
                    const l = trigramByBits(h.lower);
                    return (
                      <button
                        key={h.bits}
                        type="button"
                        className={`hex-grid-item${h.bits === bits ? ' active' : ''}`}
                        onClick={() => selectHex(h.bits)}
                      >
                        <MiniHexagramSvg bits={h.bits} size={28} />
                        <div style={{ textAlign: 'left', minWidth: 0 }}>
                          <div className="font-serif" style={{ fontWeight: 700, fontSize: '0.92rem' }}>
                            {h.number}. {h.fullName}
                          </div>
                          <div className="note-text">
                            {u.name}上{l.name}下 · {u.nature}{l.nature}
                          </div>
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          )}
        </>
      ) : null}

      {/* 子视图 C：先天 / 后天八卦方位对照 */}
      {subView === 'bagua' ? (
        <div className="card">
          <div className="card-title-row">
            <h3 className="card-title">先天与后天八卦方位对照</h3>
            <span className="section-label">点击直达本宫纯卦</span>
          </div>
          <p className="note-text" style={{ marginBottom: 10 }}>
            罗盘测量采用「后天八卦宫」（坎正北、离正南、震正东、兑正西）；下表对照先天八卦体位与自然物象。
          </p>
          <div className="hex-grid-2">
            {TRIGRAMS.map((t) => {
              const pure = hexagramByTrigrams(t.bits, t.bits);
              return (
                <button
                  key={t.bits}
                  type="button"
                  className="hex-grid-item"
                  onClick={() => selectHex(pure.bits)}
                >
                  <span style={{ fontSize: '1.55rem', lineHeight: 1, color: 'var(--vermilion)' }}>{t.symbol}</span>
                  <div style={{ textAlign: 'left' }}>
                    <div className="font-serif" style={{ fontWeight: 700 }}>
                      {t.name}（{t.nature} · {t.element}）
                    </div>
                    <div className="note-text">
                      后天{t.houtianDir} · 先天{t.xiantianDir}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </div>
      ) : null}
    </>
  );
}
