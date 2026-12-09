interface MoonPhaseSvgProps {
  readonly illuminatedFraction: number;
  readonly elongationDeg: number;
  readonly size?: number;
}

/** 根据照亮比例与日月黄经差绘制高精度矢量月相 */
export default function MoonPhaseSvg({ illuminatedFraction, elongationDeg, size = 74 }: MoonPhaseSvgProps) {
  const f = Math.max(0, Math.min(1, illuminatedFraction));
  const e = ((elongationDeg % 360) + 360) % 360;
  const waxing = e <= 180; // 0~180° 渐盈（右侧亮），180~360° 渐亏（左侧亮）

  const r = 34;
  const cx = 40;
  const cy = 40;
  // 明暗交界椭圆半轴 rx: f=0 -> rx=r(全暗), f=0.5 -> rx=0(半月), f=1 -> rx=r(全亮)
  const rx = Math.abs(1 - 2 * f) * r;
  const sweepTerminator = f >= 0.5 ? (waxing ? 1 : 0) : waxing ? 0 : 1;
  const sweepLimb = waxing ? 1 : 0;

  const litPath =
    f <= 0.01
      ? ''
      : f >= 0.99
        ? `M ${cx} ${cy - r} A ${r} ${r} 0 1 1 ${cx} ${cy + r} A ${r} ${r} 0 1 1 ${cx} ${cy - r} Z`
        : [
            `M ${cx} ${cy - r}`,
            `A ${r} ${r} 0 0 ${sweepLimb} ${cx} ${cy + r}`,
            `A ${rx.toFixed(2)} ${r} 0 0 ${sweepTerminator} ${cx} ${cy - r}`,
            'Z',
          ].join(' ');

  return (
    <svg width={size} height={size} viewBox="0 0 80 80" aria-hidden="true">
      <circle cx={cx} cy={cy} r={r + 2} fill="none" stroke="var(--border-strong)" strokeWidth="1" />
      <circle cx={cx} cy={cy} r={r} fill="var(--surface-3)" />
      {litPath ? <path d={litPath} fill="var(--gold)" opacity="0.92" /> : null}
    </svg>
  );
}
