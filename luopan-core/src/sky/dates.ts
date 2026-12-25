/**
 * 按本地时区偏移查找节气对应的公历日期。
 */

import { solarTermsForYear } from '../astro/solar-terms.ts';

export interface LocalDate {
  readonly y: number;
  readonly m: number;
  readonly d: number;
}

/**
 * 返回给定公历年、节气名在指定时区偏移（分钟，东区为正）下的本地日期。
 */
export function solarTermLocalDate(
  year: number,
  name: string,
  tzOffsetMinutes: number,
): LocalDate {
  const terms = solarTermsForYear(year);
  const found = terms.find((t) => t.name === name);
  if (!found) {
    throw new RangeError(`未找到节气: ${name}`);
  }
  const localMs = found.utcMs + tzOffsetMinutes * 60000;
  const dt = new Date(localMs);
  return {
    y: dt.getUTCFullYear(),
    m: dt.getUTCMonth() + 1,
    d: dt.getUTCDate(),
  };
}
