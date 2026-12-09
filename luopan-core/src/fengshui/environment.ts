/**
 * 环境-行为解释层：把已测量的建筑环境量与公开机理对应，给出证据分级的权衡提示。
 *
 * 定位：承接「望气可测的那一半」（geo/sun-path.ts）与方位几何（fengshui/sectors.ts），
 * 把「该日日照时长 / 主采光面朝向 / 房间尺度」这类**可测量量**与建筑物理、环境心理学的
 * **公开机理**对应，输出「测量值 → 机理 → 权衡提示」三段式。
 *
 * 硬边界（与合规红线一致）：
 *   1. 只引用证据强 / 中的结论；不引用证据弱、有争议的说法（如颜色、朝向的性格效应）。
 *   2. 提示一律用「可能 / 在…条件下」表述，**不做吉凶判断、不给具体布局指令**。
 *   3. 不构成健康或医疗建议；个体差异较大，只作知情参考。
 *
 * 本模块不做任何吉凶判断。
 */

import type { SunPath } from '../geo/sun-path.ts';

export type EvidenceLevel = '强' | '中';
export type EnvironmentTopic = '采光' | '热工' | '空间';

export interface EnvironmentNote {
  readonly id: string;
  readonly topic: EnvironmentTopic;
  readonly evidenceLevel: EvidenceLevel;
  /** 实测值陈述（全部来自输入的可测量量） */
  readonly finding: string;
  /** 公认机理（建筑物理 / 环境心理学的普遍结论） */
  readonly mechanism: string;
  /** 权衡提示：用「可能 / 在…条件下」表述，不写断言 */
  readonly implication: string;
  /** 来源标签 */
  readonly source: string;
}

export interface EnvironmentInput {
  /** 当日太阳轨迹与昼长（必填，来自 geo/sun-path.ts） */
  readonly sunPath: SunPath;
  /** 主采光面（主要采光窗）的真北方位（度，从真北顺时针） */
  readonly glazingBearingDeg?: number;
  /** 房间平面尺度（米）；与 occupants 同给时用于人均面积 */
  readonly room?: { readonly widthM: number; readonly depthM: number };
  /** 常用人数；与 room 同给时用于人均面积 */
  readonly occupants?: number;
}

export interface EnvironmentReport {
  readonly notes: readonly EnvironmentNote[];
  readonly convention: string;
  readonly boundary: string;
}

export const ENVIRONMENT_CONVENTION =
  '把已测量的量（太阳轨迹与昼长、主采光面朝向、房间尺度）与公开的建筑物理、环境心理机理对应；' +
  '不含云量、周边遮挡、室内表面反射、个人作息等未测量因素；人均面积的稀疏参考阈值为本引擎自选，非强制性标准。';

export const ENVIRONMENT_BOUNDARY =
  '本层只作「测量值 → 机理 → 权衡提示」，提示一律用「可能 / 在…条件下」表述；' +
  '不做吉凶判断，不给具体布局指令，也不构成健康或医疗建议；个体差异较大，请结合自身情况判断。';

/** 人均面积的稀疏参考阈值（㎡/人）：低于此值给出拥挤相关提示。本引擎自选，非强制标准。 */
export const CROWDED_AREA_PER_PERSON_SQM = 8;

type Orientation = 'north' | 'east' | 'south' | 'west';

/** 把真北方位角归入四正朝向（每 90°，起含止不含） */
function orientationOf(bearingDeg: number): Orientation {
  const b = ((bearingDeg % 360) + 360) % 360;
  if (b >= 315 || b < 45) return 'north';
  if (b < 135) return 'east';
  if (b < 225) return 'south';
  return 'west';
}

function glazingNote(orientation: Orientation, bearingDeg: number, sun: SunPath): EnvironmentNote {
  const b = Math.round(((bearingDeg % 360) + 360) % 360);
  const noon = sun.noonAltitudeDeg.toFixed(1);
  switch (orientation) {
    case 'north':
      return {
        id: 'glazing-north',
        topic: '采光',
        evidenceLevel: '强',
        finding: '主采光面朝北（真北方位 ' + b + '°）。',
        mechanism:
          '北向窗全年基本不接受直射太阳辐射，以天空漫射光为主；冬季被动得热很少，' +
          '但夏季得热与直射眩光同样较小。',
        implication:
          '在需要冬季被动得热或较高照度的房间，北向主采光可能偏不足，可考虑增大开窗面积或采用高透光玻璃' +
          '（同时可能增加冬季热损失）。',
        source: '建筑物理（采光与热工）/ 建筑采光设计标准 GB 50033 的采光理念。',
      };
    case 'east':
      return {
        id: 'glazing-east',
        topic: '热工',
        evidenceLevel: '强',
        finding: '主采光面朝东（真北方位 ' + b + '°）。',
        mechanism: '东向窗在上午时段接受低角度直射太阳辐射，午后转为以漫射光为主。',
        implication:
          '在清晨时段，东向直射光可能较强，可能有助于唤醒与作息节律；夏季清晨也可能伴随得热与眩光，' +
          '可考虑外遮阳。',
        source: '建筑物理（采光与热工）/ 光照与昼夜节律研究。',
      };
    case 'south':
      return {
        id: 'glazing-south',
        topic: '热工',
        evidenceLevel: '强',
        finding: '主采光面朝南（真北方位 ' + b + '°）；该日正午太阳高度角 ' + noon + '°。',
        mechanism:
          '南向窗冬季太阳高度角低、直射入深，被动得热较多；夏季太阳高度角高，直射入浅。',
        implication:
          '南向通常是采光与冬季得热较好的朝向；在夏季正午，因该日正午高度角 ' + noon +
          '° 较高，可能只需较浅的挑檐即可减少直射入深。',
        source: '建筑物理（采光与热工）/ 建筑热工与被动式设计常识。',
      };
    case 'west':
      return {
        id: 'glazing-west',
        topic: '热工',
        evidenceLevel: '强',
        finding: '主采光面朝西（真北方位 ' + b + '°）。',
        mechanism: '西向窗的直射太阳辐射集中在午后，与室外气温日峰值时段重叠。',
        implication:
          '在夏季午后，西向主采光可能带来较明显的得热与眩光，可考虑外遮阳或可调百叶。',
        source: '建筑物理（采光与热工）。',
      };
  }
}

function daylightNote(sun: SunPath): EnvironmentNote {
  const hours = (sun.daylightMinutes / 60).toFixed(2);
  const state = sun.polarDay ? '（极昼）' : sun.polarNight ? '（极夜）' : '';
  return {
    id: 'daylight',
    topic: '采光',
    evidenceLevel: '强',
    finding: '该日日照时长 ' + hours + ' 小时' + state + '；正午太阳高度角 ' + sun.noonAltitudeDeg.toFixed(1) + '°。',
    mechanism: '日间光照的时长与强度是调节人体昼夜节律的主要外界信号之一。',
    implication:
      '在日照较短的季节，增加日间（尤其晨间）的户外或高照度光照，可能有助于维持作息节律；' +
      '个体差异可能较大。',
    source: '环境心理学 / 光照与昼夜节律研究。',
  };
}

function spaceNote(areaSqm: number, occupants: number, perPerson: number): EnvironmentNote {
  return {
    id: 'space-density',
    topic: '空间',
    evidenceLevel: '中',
    finding:
      '人均面积 ' + perPerson.toFixed(1) + ' ㎡（面积 ' + areaSqm.toFixed(1) + ' ㎡ ÷ ' + occupants +
      ' 人）；稀疏参考阈值 ' + CROWDED_AREA_PER_PERSON_SQM + ' ㎡/人。',
    mechanism: '长期处于较低人均面积的空间，与拥挤感及相应的应激反应相关。',
    implication:
      '若人均面积偏小，通过功能分区与收纳可能改善对空间密度的主观感受；拥挤感受的个体差异可能很大。',
    source: '环境心理学（拥挤与应激）。',
  };
}

/**
 * 由已测量的建筑环境量生成证据分级的权衡提示。
 *
 * @param input sunPath 必填；glazingBearingDeg / room + occupants 可选，缺失则不出对应提示。
 */
export function environmentNotes(input: EnvironmentInput): EnvironmentReport {
  const sun = input.sunPath;
  const notes: EnvironmentNote[] = [];

  if (input.glazingBearingDeg !== undefined) {
    if (!Number.isFinite(input.glazingBearingDeg)) {
      throw new RangeError('environmentNotes: glazingBearingDeg 必须是有限数');
    }
    notes.push(glazingNote(orientationOf(input.glazingBearingDeg), input.glazingBearingDeg, sun));
  }

  notes.push(daylightNote(sun));

  if (input.occupants !== undefined) {
    if (input.room === undefined) {
      throw new RangeError('environmentNotes: 给出 occupants 时必须同时给出 room');
    }
    if (!(input.room.widthM > 0) || !(input.room.depthM > 0)) {
      throw new RangeError('environmentNotes: room 的 widthM 与 depthM 必须为正');
    }
    if (!(input.occupants > 0)) {
      throw new RangeError('environmentNotes: occupants 必须为正');
    }
    const areaSqm = input.room.widthM * input.room.depthM;
    const perPerson = areaSqm / input.occupants;
    if (perPerson < CROWDED_AREA_PER_PERSON_SQM) {
      notes.push(spaceNote(areaSqm, input.occupants, perPerson));
    }
  }

  return { notes, convention: ENVIRONMENT_CONVENTION, boundary: ENVIRONMENT_BOUNDARY };
}
