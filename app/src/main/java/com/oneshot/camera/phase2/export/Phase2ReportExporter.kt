package com.oneshot.camera.phase2.export

import android.content.Context
import com.oneshot.camera.phase2.model.Phase2FullDiagnosticReport
import com.oneshot.camera.phase2.storage.Phase2Storage
import org.json.JSONArray
import org.json.JSONObject

class Phase2ReportExporter(private val context: Context) {

    fun exportAll(report: Phase2FullDiagnosticReport): List<String> {
        val ts = System.currentTimeMillis()
        val model = report.device.model.replace(" ", "_")

        val txtReport = buildTxt(report)
        val jsonReport = buildJson(report).toString(2)

        return listOf(
            Phase2Storage.saveReportFile(context, "OneShot_Phase2_Full_${model}_$ts.json", "application/json", jsonReport),
            Phase2Storage.saveReportFile(context, "OneShot_Phase2_Full_${model}_$ts.txt", "text/plain", txtReport)
        )
    }

    private fun buildTxt(r: Phase2FullDiagnosticReport): String = buildString {
        appendLine("====================================================")
        appendLine("ONESHOT CAMERA - PHASE 2 RAW ENGINE & VALIDATION REPORT")
        appendLine("Generated: ${r.generatedAtIso} | Device: ${r.device.manufacturer} ${r.device.model} (${r.device.buildDisplay})")
        appendLine("====================================================")
        appendLine()
        appendLine("--- 1. SINGLE-FRAME RAW DEVELOPMENT (${r.rawDevelopments.size}) ---")
        r.rawDevelopments.forEach { d ->
            appendLine("[${d.status.label}] ${d.sceneId} (Cam ${d.cameraId} ${d.lensFacing}, ${d.dimensions}, CFA=${d.cfaPattern})")
            appendLine("  Black=${d.blackLevel}, White=${d.whiteLevel}, WB=${d.wbGains}, ISO=${d.iso}, Exp=${"%.2f".format(d.exposureTimeMs)}ms")
            appendLine("  ProcTime=${d.processingTimeMs}ms | PeakMem=${"%.1f".format(d.peakMemoryMb)}MB | Luma=${"%.1f".format(d.finalMeanLuma)} | Clip(S/H)=${"%.2f".format(d.finalShadowClipPct)}%/${"%.2f".format(d.finalHighlightClipPct)}% | Acutance=${"%.2f".format(d.finalAcutance)} | NoiseStd=${"%.2f".format(d.finalNoiseStd)}")
            appendLine("  Original DNG : ${d.originalDngPath}")
            appendLine("  Stage 1 (Dem): ${d.stage1DemosaicPath}")
            appendLine("  Stage 2 (Col): ${d.stage2ColorCorrectedPath}")
            appendLine("  Stage 3 (Fin): ${d.stage3FinalPath}")
        }
        appendLine()
        appendLine("--- 2. MULTI-FRAME RAW BURST NR (${r.multiFrameResults.size}) ---")
        r.multiFrameResults.forEach { m ->
            appendLine("[${m.status.label}] ${m.sceneId} (${m.requestedFrames}-frame burst)")
            appendLine("  Frames: Req=${m.requestedFrames}, Recv=${m.receivedFrames}, Proc=${m.processedFrames}, AcceptedAligned=${m.acceptedAlignedFrames}, Closed=${m.closedBuffers}")
            appendLine("  Alignment: RefIdx=${m.referenceFrameIndex}, AcceptedTiles=${"%.1f".format(m.acceptedTilesPct)}%, AvgShift=${"%.2f".format(m.avgGlobalShiftPx)}px")
            appendLine("  Timestamps: Missing=${m.missingTimestamps}, Intervals=${m.intervalsMs.map { "%.1fms".format(it) }}")
            appendLine("  Noise Std: Single=${"%.2f".format(m.singleNoiseStd)} -> Merged=${"%.2f".format(m.mergedNoiseStd)} (Reduction=${"%.1f".format(m.noiseReductionPct)}%)")
            appendLine("  Timing & Mem: Burst=${m.burstCaptureTimeMs}ms, Align+Proc=${m.alignAndProcessTimeMs}ms, PeakMem=${"%.1f".format(m.peakMemoryMb)}MB")
            appendLine("  Files: Single=${m.singleFramePath} | Merged=${m.multiFrameMergedPath}")
        }
        appendLine()
        appendLine("--- 3. PHASE 1.5 FIXES: MANUAL FOCUS (${r.focusValidations.size}) ---")
        r.focusValidations.forEach { f ->
            appendLine("[${f.status.label}] Cam ${f.cameraId}: ${f.note}")
        }
        appendLine()
        appendLine("--- 4. PHASE 1.5 FIXES: OIS METADATA VS PHYSICAL (${r.oisReports.size}) ---")
        r.oisReports.forEach { o ->
            appendLine("[Meta=${o.metadataStatus.label} | Phys=${o.physicalStatus.label}] Cam ${o.cameraId}: ${o.notes}")
        }
        appendLine()
        appendLine("--- 5. PHASE 1.5 FIXES: BURST ACCOUNTING & TIMESTAMPS (${r.burstAccountings.size}) ---")
        r.burstAccountings.forEach { b ->
            appendLine("[${b.status.label}] Cam ${b.cameraId} ${b.streamType} ${b.requestedFrames}x: ${b.notes} | MissingTS=${b.missingTimestamps} | Leak=${b.leakDetected}")
        }
        appendLine()
        appendLine("--- 6. PERFORMANCE, THERMAL & DNG RECOVERY ---")
        r.performanceReport?.let { p ->
            appendLine("[${p.status.label}] Rear12MP=${p.rear12MpProcessTimeMs}ms | Front4MP=${p.front4MpProcessTimeMs}ms | Stability=${p.repeatedStabilityPassed}")
            appendLine("  Temp: ${p.startTempC}C -> ${p.endTempC}C (Delta=${"%.1f".format(p.tempDeltaC)}C, ${p.thermalStatus})")
            appendLine("  Mem : Base=${"%.1f".format(p.baselineMemoryMb)}MB -> Peak=${"%.1f".format(p.peakMemoryMb)}MB -> PostCleanup=${"%.1f".format(p.postCleanupMemoryMb)}MB (Leak=${p.leakDetected})")
            appendLine("  DNG Recovery [${p.corruptedDngRecoveryStatus.label}]: ${p.corruptedDngDetails}")
        }
        appendLine()
        appendLine("--- 7. STOCK CAMERA SIDE-BY-SIDE COMPARISONS (${r.stockComparisons.size}) ---")
        r.stockComparisons.forEach { s ->
            appendLine("OneShot (${s.oneShotPath}) vs Stock (${s.stockCameraPath}):")
            appendLine("  Luma: ${"%.1f".format(s.oneShotMeanLuma)} vs ${"%.1f".format(s.stockMeanLuma)} | HighlightClip: ${"%.2f".format(s.oneShotHighlightClipPct)}% vs ${"%.2f".format(s.stockHighlightClipPct)}% | Acutance: ${"%.2f".format(s.oneShotAcutance)} vs ${"%.2f".format(s.stockAcutance)} | NoiseStd: ${"%.2f".format(s.oneShotNoiseStd)} vs ${"%.2f".format(s.stockNoiseStd)}")
        }
    }

    private fun buildJson(r: Phase2FullDiagnosticReport): JSONObject = JSONObject().apply {
        put("generatedAt", r.generatedAtIso)
        put("device", JSONObject().apply {
            put("manufacturer", r.device.manufacturer)
            put("model", r.device.model)
            put("device", r.device.device)
            put("soc", r.device.socModel)
            put("androidVersion", r.device.androidVersion)
            put("sdkInt", r.device.sdkInt)
            put("buildDisplay", r.device.buildDisplay)
            put("cameraIds", JSONArray(r.device.cameraIds))
        })
        put("rawDevelopments", JSONArray().apply {
            r.rawDevelopments.forEach { d ->
                put(JSONObject().apply {
                    put("sceneId", d.sceneId)
                    put("cameraId", d.cameraId)
                    put("lensFacing", d.lensFacing)
                    put("dimensions", d.dimensions)
                    put("cfaPattern", d.cfaPattern)
                    put("blackLevel", d.blackLevel)
                    put("whiteLevel", d.whiteLevel)
                    put("wbGains", d.wbGains)
                    put("exposureTimeMs", d.exposureTimeMs)
                    put("iso", d.iso)
                    put("originalDngPath", d.originalDngPath)
                    put("stage1DemosaicPath", d.stage1DemosaicPath)
                    put("stage2ColorCorrectedPath", d.stage2ColorCorrectedPath)
                    put("stage3FinalPath", d.stage3FinalPath)
                    put("processingTimeMs", d.processingTimeMs)
                    put("peakMemoryMb", d.peakMemoryMb)
                    put("finalMeanLuma", d.finalMeanLuma)
                    put("finalShadowClipPct", d.finalShadowClipPct)
                    put("finalHighlightClipPct", d.finalHighlightClipPct)
                    put("finalAcutance", d.finalAcutance)
                    put("finalNoiseStd", d.finalNoiseStd)
                    put("status", d.status.label)
                })
            }
        })
        put("multiFrameResults", JSONArray().apply {
            r.multiFrameResults.forEach { m ->
                put(JSONObject().apply {
                    put("sceneId", m.sceneId)
                    put("cameraId", m.cameraId)
                    put("requestedFrames", m.requestedFrames)
                    put("receivedFrames", m.receivedFrames)
                    put("processedFrames", m.processedFrames)
                    put("acceptedAlignedFrames", m.acceptedAlignedFrames)
                    put("closedBuffers", m.closedBuffers)
                    put("acceptedTilesPct", m.acceptedTilesPct)
                    put("avgGlobalShiftPx", m.avgGlobalShiftPx)
                    put("missingTimestamps", m.missingTimestamps)
                    put("intervalsMs", JSONArray(m.intervalsMs))
                    put("singleNoiseStd", m.singleNoiseStd)
                    put("mergedNoiseStd", m.mergedNoiseStd)
                    put("noiseReductionPct", m.noiseReductionPct)
                    put("burstCaptureTimeMs", m.burstCaptureTimeMs)
                    put("alignAndProcessTimeMs", m.alignAndProcessTimeMs)
                    put("peakMemoryMb", m.peakMemoryMb)
                    put("singleFramePath", m.singleFramePath)
                    put("multiFrameMergedPath", m.multiFrameMergedPath)
                    put("status", m.status.label)
                })
            }
        })
        put("focusValidations", JSONArray().apply {
            r.focusValidations.forEach { f ->
                put(JSONObject().apply {
                    put("cameraId", f.cameraId)
                    put("requestedDiopter", f.requestedDiopter)
                    put("actualDiopter", f.actualDiopter)
                    put("lensState", f.lensState)
                    put("settlingTimeMs", f.settlingTimeMs)
                    put("centerSharpnessScore", f.centerSharpnessScore)
                    put("status", f.status.label)
                    put("note", f.note)
                })
            }
        })
        put("oisReports", JSONArray().apply {
            r.oisReports.forEach { o ->
                put(JSONObject().apply {
                    put("cameraId", o.cameraId)
                    put("metadataOffVerified", o.metadataOffVerified)
                    put("metadataOnVerified", o.metadataOnVerified)
                    put("oisOffJitterPx", o.oisOffJitterPx)
                    put("oisOnJitterPx", o.oisOnJitterPx)
                    put("jitterReductionPct", o.jitterReductionPct)
                    put("metadataStatus", o.metadataStatus.label)
                    put("physicalStatus", o.physicalStatus.label)
                    put("notes", o.notes)
                })
            }
        })
        put("burstAccountings", JSONArray().apply {
            r.burstAccountings.forEach { b ->
                put(JSONObject().apply {
                    put("cameraId", b.cameraId)
                    put("streamType", b.streamType)
                    put("requestedFrames", b.requestedFrames)
                    put("receivedFrames", b.receivedFrames)
                    put("processedFrames", b.processedFrames)
                    put("closedBuffers", b.closedBuffers)
                    put("timestampSource", b.timestampSource)
                    put("missingTimestamps", b.missingTimestamps)
                    put("avgIntervalMs", b.avgIntervalMs)
                    put("javaHeapPeakMb", b.javaHeapPeakMb)
                    put("nativeHeapPeakMb", b.nativeHeapPeakMb)
                    put("leakDetected", b.leakDetected)
                    put("status", b.status.label)
                })
            }
        })
        r.performanceReport?.let { p ->
            put("performanceReport", JSONObject().apply {
                put("rear12MpProcessTimeMs", p.rear12MpProcessTimeMs)
                put("front4MpProcessTimeMs", p.front4MpProcessTimeMs)
                put("repeatedStabilityPassed", p.repeatedStabilityPassed)
                put("startTempC", p.startTempC)
                put("endTempC", p.endTempC)
                put("tempDeltaC", p.tempDeltaC)
                put("thermalStatus", p.thermalStatus)
                put("baselineMemoryMb", p.baselineMemoryMb)
                put("peakMemoryMb", p.peakMemoryMb)
                put("postCleanupMemoryMb", p.postCleanupMemoryMb)
                put("leakDetected", p.leakDetected)
                put("corruptedDngRecoveryStatus", p.corruptedDngRecoveryStatus.label)
                put("corruptedDngDetails", p.corruptedDngDetails)
                put("status", p.status.label)
            })
        }
        put("stockComparisons", JSONArray().apply {
            r.stockComparisons.forEach { s ->
                put(JSONObject().apply {
                    put("oneShotPath", s.oneShotPath)
                    put("stockCameraPath", s.stockCameraPath)
                    put("oneShotMeanLuma", s.oneShotMeanLuma)
                    put("stockMeanLuma", s.stockMeanLuma)
                    put("oneShotShadowClipPct", s.oneShotShadowClipPct)
                    put("stockShadowClipPct", s.stockShadowClipPct)
                    put("oneShotHighlightClipPct", s.oneShotHighlightClipPct)
                    put("stockHighlightClipPct", s.stockHighlightClipPct)
                    put("oneShotAcutance", s.oneShotAcutance)
                    put("stockAcutance", s.stockAcutance)
                    put("oneShotNoiseStd", s.oneShotNoiseStd)
                    put("stockNoiseStd", s.stockNoiseStd)
                })
            }
        })
    }
}
