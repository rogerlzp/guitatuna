/**
 * 文化内容化入口：七十二候（物候）与传统节日。
 *
 * 只出结构化数据，不写文案；候名与节日规则的来源与许可见
 * docs/phenology-festivals-sources.md。
 */

export {
  HOU_ORDER_SYSTEMS,
  HOU_DIVISIONS,
  DEFAULT_HOU_ORDER_SYSTEM,
  DEFAULT_HOU_DIVISION,
  houTable,
  houOfTerm,
  houAt,
  houConventionText,
  houNameSequence,
  type HouOrderSystem,
  type HouDivision,
  type HouOptions,
  type HouBoundary,
  type HouAtResult,
  type Hou,
  type HouTerm,
  type HouVariant,
} from './phenology.ts';

export {
  FESTIVALS,
  LEAP_MONTH_POLICY,
  FESTIVAL_RULE_TEXT,
  festivalDatesForLunarYear,
  festivalsInGregorianYear,
  festivalsOnDay,
  festivalDate,
  type FestivalOptions,
  type FestivalOccurrence,
  type FestivalDatum,
  type FestivalRule,
  type FestivalRuleType,
  type FestivalVariant,
} from './festivals.ts';
