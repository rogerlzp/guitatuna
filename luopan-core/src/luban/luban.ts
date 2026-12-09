/**
 * 鲁班尺 / 丁兰尺：分段刻度尺的长度→刻度换算。
 *
 * 尺制与出处（公开通行准则，均为公有领域古籍说法与民间通行整理本）：
 *   鲁班尺（门公尺 / 门光尺 / 文公尺）：八格为一个循环，每格又分四小格（共 32 小格）
 *     八格     财、病、离、义、官、劫、害、本
 *     小格     财=财德/宝库/六合/迎福  病=退财/公事/牢执/孤寡  离=长库/劫财/官鬼/失脱
 *              义=添丁/益利/贵子/大吉  官=顺科/横财/进益/富贵  劫=死别/退口/离乡/财失
 *              害=灾至/死绝/病临/口舌  本=财至/登科/进宝/兴旺
 *   丁兰尺（阴尺）：十格为一个循环，每格又分四小格（共 40 小格）
 *     十格     丁、害、旺、苦、义、官、死、兴、失、财
 *     小格     丁=福星/及第/财旺/登科  害=口舌/病临/死绝/灾至  旺=天德/喜事/进宝/纳福
 *              苦=失脱/官鬼/劫财/无嗣  义=大吉/财旺/益利/天库  官=富贵/进宝/横财/顺科
 *              死=离乡/死别/退丁/失财  兴=登科/贵子/添丁/兴旺  失=孤寡/牢执/公事/退财
 *              财=迎福/六合/进宝/财德
 *
 * 尺长门派（尺长即一个循环的长度，显式可切换并回显）：
 *   鲁班尺  明清营造尺口径 460.8mm（古籍「一尺四寸四分」× 营造尺 32cm）
 *           现代通行口径 429mm（约 42.9cm，市面最常见）
 *           现代通行口径 504mm（约 50.4cm）
 *   丁兰尺  台尺口径 387.8mm（古籍「一尺二寸八分」× 台尺约 30.3cm）
 *           通行口径 390mm（约 39cm）
 *
 * **绝不做吉凶断言**：本模块只做「长度 → 所落格 / 小格」的刻度换算。
 * 「财 / 病 / 离…」等是鲁班尺、丁兰尺的传统**刻度名**（尺制事实），不是本引擎的吉凶判断；
 * 本模块不出「此尺寸吉 / 凶」、不给择吉建议、不把刻度名解释为吉凶（见 docs/luopan/20261208-01 第 6 节红线）。
 *
 * 未包含「立极尺」：立极尺是放线立极用的极坐标定位工具，不含分段刻度名，
 * 不属于「分段刻度尺段」范畴，本模块不涉及。
 *
 * 运行时零依赖：纯算术，不 import 任何模块。
 */

// --------------------------------------------------------------------------
// 尺制定义
// --------------------------------------------------------------------------

/** 尺制标识 */
export type RulerSystemId = 'luban' | 'dinglan';

/** 尺长门派（门派口径 = 一个循环的长度） */
export interface RulerSchool {
  readonly id: string;
  readonly name: string;
  /** 尺长（毫米），即一个循环的长度 */
  readonly lengthMm: number;
  /** 该尺长口径的依据 */
  readonly basis: string;
}

/** 一个大格（外格）及其四个小格 */
export interface RulerSegmentDef {
  readonly mark: string;
  readonly subMarks: readonly string[];
}

/** 一种尺制：门派尺长 + 大格/小格刻度定义 */
export interface RulerDefinition {
  readonly id: RulerSystemId;
  readonly name: string;
  readonly schools: readonly RulerSchool[];
  readonly defaultSchool: string;
  readonly segments: readonly RulerSegmentDef[];
}

/** 鲁班尺（门公尺 / 文公尺） */
export const LUBAN_RULER: RulerDefinition = {
  id: 'luban',
  name: '鲁班尺（门公尺 / 门光尺 / 文公尺）',
  defaultSchool: 'modern-429',
  schools: [
    {
      id: 'zheng-ying-460.8',
      name: '明清营造尺口径 460.8mm',
      lengthMm: 460.8,
      basis: '古籍「鲁班尺乃有曲尺一尺四寸四分」；明清营造尺 32cm × 1.44 = 46.08cm',
    },
    {
      id: 'modern-429',
      name: '现代通行口径 429mm',
      lengthMm: 429,
      basis: '市面最常见的现代鲁班尺，约 42.9cm',
    },
    {
      id: 'modern-504',
      name: '现代通行口径 504mm',
      lengthMm: 504,
      basis: '部分市面的现代鲁班尺，约 50.4cm',
    },
  ],
  segments: [
    { mark: '财', subMarks: ['财德', '宝库', '六合', '迎福'] },
    { mark: '病', subMarks: ['退财', '公事', '牢执', '孤寡'] },
    { mark: '离', subMarks: ['长库', '劫财', '官鬼', '失脱'] },
    { mark: '义', subMarks: ['添丁', '益利', '贵子', '大吉'] },
    { mark: '官', subMarks: ['顺科', '横财', '进益', '富贵'] },
    { mark: '劫', subMarks: ['死别', '退口', '离乡', '财失'] },
    { mark: '害', subMarks: ['灾至', '死绝', '病临', '口舌'] },
    { mark: '本', subMarks: ['财至', '登科', '进宝', '兴旺'] },
  ],
};

/** 丁兰尺（阴尺） */
export const DINGLAN_RULER: RulerDefinition = {
  id: 'dinglan',
  name: '丁兰尺（阴尺）',
  defaultSchool: 'common-390',
  schools: [
    {
      id: 'tai-chi-387.8',
      name: '台尺口径 387.8mm',
      lengthMm: 387.8,
      basis: '古籍「长一尺二寸八分」；台尺约 30.3cm × 1.28 ≈ 38.78cm',
    },
    {
      id: 'common-390',
      name: '通行口径 390mm',
      lengthMm: 390,
      basis: '民间通行说法「长 39 厘米」，约 39cm',
    },
  ],
  segments: [
    { mark: '丁', subMarks: ['福星', '及第', '财旺', '登科'] },
    { mark: '害', subMarks: ['口舌', '病临', '死绝', '灾至'] },
    { mark: '旺', subMarks: ['天德', '喜事', '进宝', '纳福'] },
    { mark: '苦', subMarks: ['失脱', '官鬼', '劫财', '无嗣'] },
    { mark: '义', subMarks: ['大吉', '财旺', '益利', '天库'] },
    { mark: '官', subMarks: ['富贵', '进宝', '横财', '顺科'] },
    { mark: '死', subMarks: ['离乡', '死别', '退丁', '失财'] },
    { mark: '兴', subMarks: ['登科', '贵子', '添丁', '兴旺'] },
    { mark: '失', subMarks: ['孤寡', '牢执', '公事', '退财'] },
    { mark: '财', subMarks: ['迎福', '六合', '进宝', '财德'] },
  ],
};

/** 全部尺制 */
export const RULERS: readonly RulerDefinition[] = [LUBAN_RULER, DINGLAN_RULER];

const RULER_BY_ID: Record<RulerSystemId, RulerDefinition> = {
  luban: LUBAN_RULER,
  dinglan: DINGLAN_RULER,
};

/** 默认尺制 */
export const DEFAULT_RULER: RulerSystemId = 'luban';

/** 落格边界容差：恰好落在小格边界上的长度归入右邻小格（区间左闭右开）。 */
const BOUNDARY_EPS = 1e-9;

/** 按 id 取尺制；id 不存在时抛错。 */
export function rulerDefinition(id: RulerSystemId): RulerDefinition {
  const r = RULER_BY_ID[id];
  if (r === undefined) throw new Error('未知的尺制 id：' + String(id) + '；可选 luban / dinglan');
  return r;
}

/** 在尺制内按 id 取门派；id 不存在时抛错。 */
export function rulerSchool(def: RulerDefinition, schoolId: string): RulerSchool {
  const s = def.schools.find((x) => x.id === schoolId);
  if (s === undefined) {
    throw new Error('尺制 ' + def.id + ' 无此门派：' + schoolId + '；可选 ' + def.schools.map((x) => x.id).join(' / '));
  }
  return s;
}

// --------------------------------------------------------------------------
// 刻度展开：把尺制 × 门派展开成逐小格的起止毫米
// --------------------------------------------------------------------------

/** 一个小格在尺段内的位置与刻度名 */
export interface RulerSubSegment {
  readonly segmentIndex: number;
  readonly mark: string;
  readonly subIndex: number;
  readonly subMark: string;
  /** 相对尺段起点（0）的起止毫米，[startMm, endMm) */
  readonly startMm: number;
  readonly endMm: number;
}

/** 展开后的刻度（一个循环） */
export interface RulerScale {
  readonly ruler: RulerSystemId;
  readonly rulerName: string;
  readonly school: string;
  readonly schoolName: string;
  readonly lengthMm: number;
  readonly segmentCount: number;
  readonly subSegmentsPerSegment: number;
  readonly subSegmentCount: number;
  /** 每个大格的毫米长度 */
  readonly segmentMm: number;
  /** 每个小格的毫米长度 */
  readonly subSegmentMm: number;
  readonly subSegments: readonly RulerSubSegment[];
}

/**
 * 把一个尺制的某个门派展开成逐小格的起止毫米。
 *
 * 一个循环从 0 起算、连续无缝地铺满 [0, lengthMm)；
 * 大格均分，小格再把大格四等分。全部为算术推导，不含任何吉凶判断。
 */
export function rulerScale(id: RulerSystemId, schoolId?: string): RulerScale {
  const def = rulerDefinition(id);
  const school = rulerSchool(def, schoolId ?? def.defaultSchool);
  const segmentCount = def.segments.length;
  const subSegmentsPerSegment = 4;
  const segmentMm = school.lengthMm / segmentCount;
  const subSegmentMm = segmentMm / subSegmentsPerSegment;
  const subSegments: RulerSubSegment[] = [];
  for (let si = 0; si < segmentCount; si++) {
    for (let bi = 0; bi < subSegmentsPerSegment; bi++) {
      const startMm = si * segmentMm + bi * subSegmentMm;
      subSegments.push({
        segmentIndex: si,
        mark: def.segments[si].mark,
        subIndex: bi,
        subMark: def.segments[si].subMarks[bi],
        startMm,
        endMm: startMm + subSegmentMm,
      });
    }
  }
  return {
    ruler: def.id,
    rulerName: def.name,
    school: school.id,
    schoolName: school.name,
    lengthMm: school.lengthMm,
    segmentCount,
    subSegmentsPerSegment,
    subSegmentCount: segmentCount * subSegmentsPerSegment,
    segmentMm,
    subSegmentMm,
    subSegments,
  };
}

// --------------------------------------------------------------------------
// 长度 → 所落刻度
// --------------------------------------------------------------------------

export interface LubanMeasureOptions {
  /** 尺制，默认鲁班尺 */
  readonly ruler?: RulerSystemId;
  /** 门派尺长；缺省用该尺制的默认门派 */
  readonly school?: string;
}

/** 长度落在哪一小格 */
export interface LubanHit {
  /** 第几个完整循环（0 基准） */
  readonly cycleIndex: number;
  /** 循环内的位置（毫米） */
  readonly positionMm: number;
  readonly segmentIndex: number;
  readonly mark: string;
  readonly subIndex: number;
  readonly subMark: string;
  /** 该大格相对尺段起点的起止毫米 */
  readonly segmentStartMm: number;
  readonly segmentEndMm: number;
  /** 该小格相对尺段起点的起止毫米 */
  readonly subStartMm: number;
  readonly subEndMm: number;
  /** 距大格起点的偏移 */
  readonly offsetInSegmentMm: number;
  /** 距小格起点的偏移 */
  readonly offsetInSubMm: number;
}

export interface LubanMeasureResult {
  readonly ruler: RulerSystemId;
  readonly rulerName: string;
  readonly school: string;
  readonly schoolName: string;
  readonly schoolBasis: string;
  /** 尺长（毫米），即一个循环的长度 */
  readonly lengthMm: number;
  readonly segmentCount: number;
  readonly subSegmentsPerSegment: number;
  readonly subSegmentCount: number;
  readonly segmentMm: number;
  readonly subSegmentMm: number;
  readonly measuredMm: number;
  /** 完整循环数（整除部分） */
  readonly cycles: number;
  /** 落在当前循环内的长度（毫米） */
  readonly remainderMm: number;
  readonly hit: LubanHit;
  readonly conventions: Readonly<Record<string, unknown>>;
  readonly notes: readonly string[];
}

/**
 * 把一段长度（毫米）换算成它落在鲁班尺 / 丁兰尺的哪一大格、哪一小格。
 *
 * 只输出刻度事实（门派、尺长、所落格名与小格名、格内偏移），
 * **不对该尺寸作任何吉凶判断**。长度超过一个循环时循环累加，余量落在同一套刻度上。
 */
export function lubanMeasure(measuredMm: number, options: LubanMeasureOptions = {}): LubanMeasureResult {
  if (typeof measuredMm !== 'number' || !Number.isFinite(measuredMm)) {
    throw new Error('待测长度必须是有限数值（毫米）');
  }
  if (measuredMm < 0) throw new Error('待测长度不能为负：' + measuredMm);

  const id = options.ruler ?? DEFAULT_RULER;
  const scale = rulerScale(id, options.school);
  const def = rulerDefinition(id);
  const school = rulerSchool(def, options.school ?? def.defaultSchool);

  const cycles = Math.floor(measuredMm / scale.lengthMm + BOUNDARY_EPS);
  const remainderMm = measuredMm - cycles * scale.lengthMm;

  // 用统一的「小格序号」定位，避免分别除以大格/小格长度带来的浮点漂移；
  // 加 BOUNDARY_EPS 让恰好落在小格边界上的长度归入右邻小格（区间取左闭右开 [start, end)）。
  const subF = Math.floor(remainderMm / scale.subSegmentMm + BOUNDARY_EPS);
  const subInCycle = Math.min(Math.max(subF, 0), scale.subSegmentCount - 1);
  const segmentIndex = Math.floor(subInCycle / scale.subSegmentsPerSegment);
  const subIndex = subInCycle - segmentIndex * scale.subSegmentsPerSegment;
  const segmentStartMm = segmentIndex * scale.segmentMm;
  const subStartMm = segmentStartMm + subIndex * scale.subSegmentMm;
  const offsetInSegmentMm = remainderMm - segmentStartMm;

  const hit: LubanHit = {
    cycleIndex: cycles,
    positionMm: remainderMm,
    segmentIndex,
    mark: def.segments[segmentIndex].mark,
    subIndex,
    subMark: def.segments[segmentIndex].subMarks[subIndex],
    segmentStartMm,
    segmentEndMm: segmentStartMm + scale.segmentMm,
    subStartMm,
    subEndMm: subStartMm + scale.subSegmentMm,
    offsetInSegmentMm,
    offsetInSubMm: remainderMm - subStartMm,
  };

  const notes: string[] = [];
  notes.push(
    '「' + def.segments.map((s) => s.mark).join('、') + '」等为' + def.name +
    '的传统刻度名（尺制事实），本引擎只做长度→刻度换算，不对该尺寸作吉凶判断。',
  );
  if (measuredMm === 0) notes.push('待测长度为 0，落在尺段起点。');

  return {
    ruler: id,
    rulerName: def.name,
    school: school.id,
    schoolName: school.name,
    schoolBasis: school.basis,
    lengthMm: scale.lengthMm,
    segmentCount: scale.segmentCount,
    subSegmentsPerSegment: scale.subSegmentsPerSegment,
    subSegmentCount: scale.subSegmentCount,
    segmentMm: scale.segmentMm,
    subSegmentMm: scale.subSegmentMm,
    measuredMm,
    cycles,
    remainderMm,
    hit,
    conventions: {
      ruler: id,
      rulerName: def.name,
      school: school.id,
      schoolName: school.name,
      schoolBasis: school.basis,
      lengthMm: scale.lengthMm,
      segmentCount: scale.segmentCount,
      subSegmentsPerSegment: scale.subSegmentsPerSegment,
      subSegmentCount: scale.subSegmentCount,
      segmentMm: scale.segmentMm,
      subSegmentMm: scale.subSegmentMm,
      marks: def.segments.map((s) => s.mark),
      units: '长度毫米（mm）',
      scope: '只做尺段刻度换算（长度→所落大格/小格）；不做吉凶断言、不给择吉建议、不解释刻度名吉凶',
    },
    notes,
  };
}
