import { DECLINATION_SOURCE, ENGINE_MANIFEST } from '@luopan/core';
import type { ThemeMode } from '../lib/appStore.ts';

interface SettingsSheetProps {
  readonly open: boolean;
  readonly theme: ThemeMode;
  readonly onThemeChange: (t: ThemeMode) => void;
  readonly onClearAllData: () => void;
  readonly onClose: () => void;
}

export default function SettingsSheet({
  open,
  theme,
  onThemeChange,
  onClearAllData,
  onClose,
}: SettingsSheetProps) {
  if (!open) return null;

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet" onClick={(e) => e.stopPropagation()}>
        <div className="sheet-handle" />
        <div className="sheet-header">
          <h3>设置与口径说明</h3>
          <button type="button" className="btn btn-sm btn-subtle" onClick={onClose}>
            关闭
          </button>
        </div>

        <div className="sheet-scroll">
          <div className="card-subtle">
            <div style={{ fontSize: '0.88rem', fontWeight: 600, marginBottom: 8 }}>界面主题</div>
            <div className="pill-row">
              <button
                type="button"
                className={`pill${theme === 'paper' ? ' active' : ''}`}
                onClick={() => onThemeChange('paper')}
              >
                宣纸朱砂（日间高对比）
              </button>
              <button
                type="button"
                className={`pill${theme === 'ink' ? ' active' : ''}`}
                onClick={() => onThemeChange('ink')}
              >
                墨玉鎏金（暗夜沉浸）
              </button>
            </div>
            <p className="note-text" style={{ marginTop: 8 }}>
              日间主题专为户外、阳台强光看盘优化；暗夜主题适合室内低光环境。
            </p>
          </div>

          <div className="card-subtle">
            <div style={{ fontSize: '0.88rem', fontWeight: 600, marginBottom: 6 }}>隐私与本机数据</div>
            <p className="note-text" style={{ marginBottom: 10 }}>
              本应用无账号登录、无广告弹窗、无任何统计埋点。您保存的生辰档案与偏好城市仅存储在当前设备本地。
            </p>
            <button
              type="button"
              className="btn btn-sm btn-subtle"
              onClick={() => {
                onClearAllData();
                onClose();
              }}
            >
              清空本机保存的生辰与城市记录
            </button>
          </div>

          <div className="card-subtle">
            <div style={{ fontSize: '0.88rem', fontWeight: 600, marginBottom: 6 }}>
              计算引擎（{ENGINE_MANIFEST.engine} · Schema {ENGINE_MANIFEST.schemaVersion}）
            </div>
            <ul style={{ margin: 0, paddingLeft: 18, fontSize: '0.8rem', color: 'var(--ink-muted)' }}>
              {ENGINE_MANIFEST.paths.map((p) => (
                <li key={p.id} style={{ margin: '3px 0' }}>
                  {p.title}（已验证门禁：{p.gates.length} 项）
                </li>
              ))}
            </ul>
          </div>

          <div className="source-box">
            <strong>地磁模型来源：</strong>{DECLINATION_SOURCE}
          </div>

          <div className="card-subtle" style={{ fontSize: '0.78rem', color: 'var(--ink-muted)' }}>
            <div style={{ fontWeight: 600, color: 'var(--ink)', marginBottom: 4 }}>合规与使用声明</div>
            <p style={{ margin: '3px 0' }}>1. 本工具只做天文与历法计算，不含吉凶断言、预测或改运建议。</p>
            <p style={{ margin: '3px 0' }}>2. 文化内容仅供传统文化参考；若接入辅助解释，只做计算与口径解释，不做人生决策。</p>
            <p style={{ margin: '3px 0' }}>3. 磁偏角数据来源为 NOAA WMM2025，本产品与 NOAA 无关联，未获其背书。</p>
            <p style={{ margin: '3px 0' }}>4. 所有排盘口径均显式可切换，结果可导出结构化 JSON 供独立核对。</p>
          </div>
        </div>
      </div>
    </div>
  );
}
