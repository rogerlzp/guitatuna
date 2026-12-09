/**
 * 结构化导出入口。
 *
 * 见 schema.ts 的设计说明与 export.ts 的实现。
 */

export {
  SCHEMA_VERSION,
  ENGINE_ID,
  EXPORT_KINDS,
  REQUIRED_DISCLAIMERS,
  FORBIDDEN_PAYLOAD_KEYS,
  PROVENANCE,
  provenanceOf,
  provenanceList,
  deltaTNotApplicable,
  deltaTFromEntries,
  type CommercialUse,
  type DeltaTEntry,
  type DeltaTExport,
  type ExportEnvelope,
  type ExportInput,
  type ExportKind,
  type ProvenanceEntry,
} from './schema.ts';

export {
  canonicalJson,
  flattenConventions,
  buildExport,
  exportCompassReading,
  exportWmm,
  exportTrueSolarTime,
  exportSunTimes,
  exportSunHorizontal,
  exportSolarTerms,
  exportLunarDate,
  exportBazi,
  exportMoonPhase,
  exportMansion,
  exportMansionExtents,
  exportFloorPlan,
  exportWallSunlight,
  exportPhenology,
  exportFestivals,
  exportLiuyao,
  exportLuban,
  exportQimen,
  exportSunPath,
  exportFengshuiLayout,
  validateExport,
  redactExport,
  PERSONAL_INPUT_KEYS,
  QUASI_IDENTIFYING_KINDS,
  type FengshuiLayoutParts,
  type BuildParams,
  type RedactOptions,
  type ValidationResult,
} from './export.ts';