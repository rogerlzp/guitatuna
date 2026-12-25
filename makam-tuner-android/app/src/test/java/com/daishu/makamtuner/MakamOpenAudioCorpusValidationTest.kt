package com.daishu.makamtuner

import com.daishu.makamtuner.core.MakamOfflineDatasetEvaluator
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MakamOpenAudioCorpusValidationTest {

    @Test
    fun evaluateRealWikimediaOpenAudioManifestWhenPresentLocally() {
        val baseDir = listOf(
            File("artifacts/makam_open_audio"),
            File("../artifacts/makam_open_audio"),
            File("../../artifacts/makam_open_audio")
        ).firstOrNull { File(it, "cohort-manifest-open-audio.csv").exists() }
            ?: return // artifacts/ is gitignored in fresh CI checkouts

        val manifestFile = File(baseDir, "cohort-manifest-open-audio.csv")
        val entries = MakamOfflineDatasetEvaluator.parseManifestCsv(manifestFile.readText(Charsets.UTF_8))
        if (entries.isEmpty()) return

        val reports = MakamOfflineDatasetEvaluator.evaluateCohortFromBytes(
            entries = entries,
            wavLoader = { rel -> File(baseDir, rel).readBytes() },
            splitFilter = "holdout",
            minClarity = 0.50,
            toleranceCents = 15.0,
            requirePerformerIsolation = true
        )

        assertTrue("Expected at least one evaluated cohort", reports.isNotEmpty())
        reports.values.forEach { rep ->
            assertTrue("Cohort ${rep.instrumentId} must have >= 1 valid sample", rep.sampleCount >= 1)
            assertTrue("MAE must be finite", rep.meanAbsoluteErrorCents.isFinite())
            assertTrue(
                "Cohort ${rep.instrumentId} within-tol ${rep.withinTolerancePercent}% must be >= 99.0%",
                rep.withinTolerancePercent >= 99.0
            )
            assertTrue(
                "Cohort ${rep.instrumentId} P95 AE ${rep.p95AbsoluteErrorCents}c must be <= 15.0c (zero octave jumps)",
                rep.p95AbsoluteErrorCents <= 15.0
            )
        }

        val reportOut = listOf(
            File("docs/评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md"),
            File("../docs/评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md"),
            File("../../docs/评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md")
        ).firstOrNull { it.parentFile?.exists() == true }
            ?: File("../../docs/评审记录/makam-validation-kit/open-audio-acoustic-evaluation-report.md")

        val md = buildString {
            append(MakamOfflineDatasetEvaluator.formatMarkdownReport(reports))
            appendLine()
            appendLine("## Provenance & Validation Scope")
            appendLine("- Audio source: Wikimedia Commons CC BY-SA / Public Domain recordings (`docs/评审记录/makam-validation-kit/open-audio-provenance.json`).")
            appendLine("- Reference F0 extractor: Independent Python YIN steady-state segment extractor (`tools/fetch_and_validate_makam_corpora.py`).")
            appendLine("- Important: This measures real-instrument acoustic agreement between Kotlin `MicrotonalPitchEngine` (MPM/NSDF) and an independent YIN estimator across open-archive recordings; it does **not** constitute human musician certification of maqam degree targets.")
        }
        reportOut.writeText(md, Charsets.UTF_8)
    }
}
