import { lineTitle } from '../lib/yijing.ts';

interface HexagramSvgProps {
  readonly bits: number;
  readonly movingMask?: number;
  readonly interactive?: boolean;
  readonly onToggleLine?: (index: number) => void;
  readonly onToggleMoving?: (index: number) => void;
}

/** 交互式六爻仪（自下而上：初爻在底，上爻在顶） */
export function HexagramInteractive({
  bits,
  movingMask = 0,
  interactive = true,
  onToggleLine,
  onToggleMoving,
}: HexagramSvgProps) {
  // 渲染顺序：自顶向下（index 5 -> 0）
  const indices = [5, 4, 3, 2, 1, 0];

  return (
    <div className="hex-stack" role="group" aria-label="六爻交互盘">
      {indices.map((idx) => {
        const isYang = ((bits >> idx) & 1) === 1;
        const isMoving = ((movingMask >> idx) & 1) === 1;
        const isUpperDivider = idx === 3;
        return (
          <div
            key={idx}
            className={`hex-line-row${isUpperDivider ? ' hex-trigram-split' : ''}`}
          >
            <span className="hex-line-label font-serif">{lineTitle(idx, isYang)}</span>

            <button
              type="button"
              className={`hex-bar-btn${isYang ? ' yang' : ' yin'}${isMoving ? ' moving' : ''}`}
              disabled={!interactive}
              onClick={() => onToggleLine?.(idx)}
              aria-label={`${lineTitle(idx, isYang)}，点击切换阴阳`}
            >
              {isYang ? (
                <span className="hex-bar-solid" />
              ) : (
                <>
                  <span className="hex-bar-half" />
                  <span className="hex-bar-gap" />
                  <span className="hex-bar-half" />
                </>
              )}
            </button>

            {interactive ? (
              <button
                type="button"
                className={`hex-move-btn${isMoving ? ' active' : ''}`}
                onClick={() => onToggleMoving?.(idx)}
                title={isMoving ? '取消动爻' : '设为动爻'}
                aria-label={`${lineTitle(idx, isYang)}动爻切换`}
              >
                {isMoving ? (isYang ? '○' : '×') : '·'}
              </button>
            ) : (
              <span className="hex-move-readonly">{isMoving ? (isYang ? '○' : '×') : ''}</span>
            )}
          </div>
        );
      })}
    </div>
  );
}

interface MiniHexagramSvgProps {
  readonly bits: number;
  readonly movingMask?: number;
  readonly size?: number;
}

/** 迷你矢量六爻图标（用于 64 卦网格与错综互变卡片） */
export function MiniHexagramSvg({ bits, movingMask = 0, size = 34 }: MiniHexagramSvgProps) {
  const w = size;
  const h = Math.round(size * 1.05);
  const padX = 3;
  const barW = w - padX * 2;
  const gap = 3.5;

  return (
    <svg width={w} height={h} viewBox={`0 0 ${w} ${h}`} aria-hidden="true" style={{ flexShrink: 0 }}>
      {[5, 4, 3, 2, 1, 0].map((lineIdx, rowIdx) => {
        const isYang = ((bits >> lineIdx) & 1) === 1;
        const isMoving = ((movingMask >> lineIdx) & 1) === 1;
        const y = 3 + rowIdx * ((h - 6) / 5.4);
        const stroke = isMoving ? 'var(--vermilion)' : isYang ? 'var(--ink)' : 'var(--ink-muted)';
        return isYang ? (
          <line
            key={lineIdx}
            x1={padX}
            y1={y}
            x2={padX + barW}
            y2={y}
            stroke={stroke}
            strokeWidth="2.4"
            strokeLinecap="round"
          />
        ) : (
          <g key={lineIdx}>
            <line
              x1={padX}
              y1={y}
              x2={padX + barW / 2 - gap / 2}
              y2={y}
              stroke={stroke}
              strokeWidth="2.4"
              strokeLinecap="round"
            />
            <line
              x1={padX + barW / 2 + gap / 2}
              y1={y}
              x2={padX + barW}
              y2={y}
              stroke={stroke}
              strokeWidth="2.4"
              strokeLinecap="round"
            />
          </g>
        );
      })}
    </svg>
  );
}
