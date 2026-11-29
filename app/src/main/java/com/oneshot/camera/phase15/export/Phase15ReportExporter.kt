package com.oneshot.camera.phase15.export

import android.content.Context
import com.oneshot.camera.phase15.model.Phase15FullReport
import com.oneshot.camera.phase15.storage.CaptureStorage
import org.json.JSONArray
import org.json.JSONObject

class Phase15ReportExporter(private val context: Context) {

    fun exportAllReports(report: Phase15FullReport): List<String> {
        val ts = System.currentTimeMillis()
        val model = report.device.model.replace(" ", "_")

        val rawTxt = buildRawReportTxt(report)
        val burstTxt = buildBurstReportTxt(report)
        val relTxt = buildReliabilityReportTxt(report)
        val fullTxt = buildString {
            appendLine(rawTxt)
            appendLine(burstTxt)
            appendLine(relTxt)
            appendLine("====================================================")
            appendLine("MANUAL CONTROL VERIFICATION (${report.manualControlChecks.size})")
            appendLine("====================================================")
            report.manualControlChecks.forEach { m ->
                appendLine("[${m.status.label}] Cam ${m.cameraId} | ${m.controlGroup} | ${m.testName}: req=${m.requested} -> actual=${m.actualReadback} (${m.rawMetadataSnippet})")
            }
            appendLine()
            appendLine("CAPTURED ORIGINAL FILES (${report.capturedArtifacts.size})")
            report.capturedArtifacts.forEach { appendLine("  - $it") }
        }
        val fullJson = buildJson(report).toString(2)

        return listOf(
            CaptureStorage.saveReportText(context, "OneShot_P15_Full_${model}_$ts.json", "application/json", fullJson),
            CaptureStorage.saveReportText(context, "OneShot_P15_Full_${model}_$ts.txt", "text/plain", fullTxt),
            CaptureStorage.saveReportText(context, "OneShot_P15_RAW_Validation_${model}_$ts.txt", "text/plain", rawTxt),
            CaptureStorage.saveReportText(context, "OneShot_P15_Burst_Report_${model}_$ts.txt", "text/plain", burstTxt),
            CaptureStorage.saveReportText(context, "OneShot_P15_Reliability_Perf_${model}_$ts.txt", "text/plain", relTxt)
        )
    }

    private fun buildRawReportTxt(r: Phase15FullReport): String = buildString {
        appendLine("====================================================")
        appendLine("ONESHOT CAMERA - PHASE 1.5 RAW VALIDATION REPORT")
        appendLine("Generated: ${r.generatedAtIso} | Device: ${r.device.manufacturer} ${r.device.model} (${r.device.buildDisplay})")
        appendLine("====================================================")
        if (r.rawValidations.isEmpty()) appendLine("No RAW validation tests executed yet.")
        r.rawValidations.forEach { v ->
            appendLine("Camera ID ${v.cameraId} [${v.lensFacing}] -> Status: ${v.status.label}")
            appendLine("  Characteristics RAW Cap : ${v.characteristicsRawCapability} | Sizes: ${v.reportedRawSizes}")
            appendLine("  RAW-only Session        : ${v.rawOnlySessionStatus.label} | RAW+JPEG Simultaneous: ${v.rawPlusJpegSessionStatus.label}")
            appendLine("  CFA Pattern             : ${v.cfaPattern}")
            appendLine("  Black Level (Static/Dyn): ${v.staticBlackLevel} / ${v.dynamicBlackLevel}")
            appendLine("  White Level             : ${v.staticWhiteLevel}")
            appendLine("  Illuminants (1 / 2)     : ${v.referenceIlluminant1} / ${v.referenceIlluminant2}")
            appendLine("  ColorTransform1         : ${v.colorTransform1}")
            appendLine("  CalibrationTransform1   : ${v.calibrationTransform1}")
            appendLine("  ForwardMatrix1          : ${v.forwardMatrix1}")
            appendLine("  NeutralColorPoint       : ${v.neutralColorPoint}")
            appendLine("  NoiseProfile            : ${v.noiseProfile}")
            appendLine("  Timestamp / Exp / ISO   : ${v.sensorTimestampNs}ns | ${v.exposureTimeNs}ns | ISO ${v.isoSensitivity}")
            appendLine("  Bayer Buffer Stats      : ${v.bayerPixelStats}")
            appendLine("  DNG File                : ${v.dngFileName} (${v.dngSizeBytes} bytes, headerValid=${v.dngHeaderValid})")
            appendLine("  Conclusion              : ${v.conclusion}")
            appendLine()
        }
    }

    private fun buildBurstReportTxt(r: Phase15FullReport): String = buildString {
        appendLine("====================================================")
        appendLine("ONESHOT CAMERA - PHASE 1.5 BURST CAPTURE REPORT")
        appendLine("====================================================")
        if (r.burstReports.isEmpty()) appendLine("No burst tests executed yet.")
        r.burstReports.forEach { b ->
            appendLine("[${b.status.label}] Cam ${b.cameraId} | ${b.streamType} ${b.requestedFrames}-Frame Burst (${b.dimensions})")
            appendLine("  Received / Drops  : ${b.receivedFrames}/${b.requestedFrames} (drops=${b.frameDrops})")
            appendLine("  Intervals (ms)    : min=${"%.2f".format(b.minIntervalMs)}, avg=${"%.2f".format(b.avgIntervalMs)}, max=${"%.2f".format(b.maxIntervalMs)} -> ${"%.1f".format(b.effectiveBurstFps)} fps")
            appendLine("  Exposure/ISO      : ISO=[${b.isoRangeInBurst}], Exp=[${b.exposureRangeInBurst}], consistent=${b.exposureConsistent}")
            appendLine("  Memory Delta      : Java=+${"%.2f".format(b.javaHeapDeltaMb)} MB, Native=+${"%.2f".format(b.nativeHeapDeltaMb)} MB | TotalTime=${b.totalDurationMs} ms")
            appendLine("  Saved Artifacts   : ${b.savedFiles}")
            appendLine("  Notes             : ${b.notes}")
            appendLine()
        }
    }

    private fun buildReliabilityReportTxt(r: Phase15FullReport): String = buildString {
        appendLine("====================================================")
        appendLine("ONESHOT CAMERA - PHASE 1.5 RELIABILITY & PERFORMANCE REPORT")
        appendLine("====================================================")
        if (r.reliabilityReports.isEmpty()) appendLine("No reliability/perf benchmarks executed yet.")
        r.reliabilityReports.forEach { p ->
            appendLine("[${p.status.label}] Cam ${p.cameraId}")
            appendLine("  Open/Close Cycles : ${p.openCloseCyclesPassed}/${p.openCloseCyclesRequested} | Avg Open=${"%.1f".format(p.avgOpenMs)} ms | Avg Close=${"%.1f".format(p.avgCloseMs)} ms")
            appendLine("  Preview FPS       : ${"%.2f".format(p.measuredPreviewFps)} fps (${p.previewFramesCounted} frames)")
            appendLine("  Single Latency    : ${p.singleCaptureLatencyMs} ms")
            appendLine("  20-Cycle Stability: ${p.consecutiveCyclesPassed}/${p.consecutiveCyclesRequested} | Avg=${"%.1f".format(p.consecutiveAvgLatencyMs)} ms | Max=${p.consecutiveMaxLatencyMs} ms")
            appendLine("  Thermal           : Start=${p.startTempC}C -> End=${p.endTempC}C (Delta=${"%.1f".format(p.tempDeltaC)}C) | Status=${p.thermalStatus}")
            appendLine("  Memory            : Baseline=${"%.1f".format(p.baselineMemoryMb)} MB -> Peak=${"%.1f".format(p.peakMemoryMb)} MB")
            appendLine("  Notes             : ${p.notes}")
            appendLine()
        }
    }

    private fun buildJson(r: Phase15FullReport): JSONObject = JSONObject().apply {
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
        put("rawValidations", JSONArray().apply {
            r.rawValidations.forEach { v ->
                put(JSONObject().apply {
                    put("cameraId", v.cameraId)
                    put("lensFacing", v.lensFacing)
                    put("status", v.status.label)
                    put("characteristicsRawCapability", v.characteristicsRawCapability)
                    put("reportedRawSizes", JSONArray(v.reportedRawSizes))
                    put("rawOnlySessionStatus", v.rawOnlySessionStatus.label)
                    put("rawPlusJpegSessionStatus", v.rawPlusJpegSessionStatus.label)
                    put("cfaPattern", v.cfaPattern)
                    put("staticBlackLevel", v.staticBlackLevel)
                    put("dynamicBlackLevel", v.dynamicBlackLevel)
                    put("staticWhiteLevel", v.staticWhiteLevel)
                    put("colorTransform1", v.colorTransform1)
                    put("calibrationTransform1", v.calibrationTransform1)
                    put("forwardMatrix1", v.forwardMatrix1)
                    put("neutralColorPoint", v.neutralColorPoint)
                    put("sensorTimestampNs", v.sensorTimestampNs)
                    put("exposureTimeNs", v.exposureTimeNs)
                    put("isoSensitivity", v.isoSensitivity)
                    put("bayerPixelStats", v.bayerPixelStats)
                    put("dngSaved", v.dngSaved)
                    put("dngFileName", v.dngFileName)
                    put("dngSizeBytes", v.dngSizeBytes)
                    put("dngHeaderValid", v.dngHeaderValid)
                    put("conclusion", v.conclusion)
                })
            }
        })
        put("manualControls", JSONArray().apply {
            r.manualControlChecks.forEach { m ->
                put(JSONObject().apply {
                    put("cameraId", m.cameraId)
                    put("group", m.controlGroup)
                    put("testName", m.testName)
                    put("requested", m.requested)
                    put("actualReadback", m.actualReadback)
                    put("metadata", m.rawMetadataSnippet)
                    put("status", m.status.label)
                })
            }
        })
        put("burstReports", JSONArray().apply {
            r.burstReports.forEach { b ->
                put(JSONObject().apply {
                    put("cameraId", b.cameraId)
                    put("streamType", b.streamType)
                    put("requestedFrames", b.requestedFrames)
                    put("receivedFrames", b.receivedFrames)
                    put("frameDrops", b.frameDrops)
                    put("dimensions", b.dimensions)
                    put("minIntervalMs", b.minIntervalMs)
                    put("avgIntervalMs", b.avgIntervalMs)
                    put("maxIntervalMs", b.maxIntervalMs)
                    put("effectiveBurstFps", b.effectiveBurstFps)
                    put("isoRangeInBurst", b.isoRangeInBurst)
                    put("exposureRangeInBurst", b.exposureRangeInBurst)
                    put("exposureConsistent", b.exposureConsistent)
                    put("javaHeapDeltaMb", b.javaHeapDeltaMb)
                    put("nativeHeapDeltaMb", b.nativeHeapDeltaMb)
                    put("totalDurationMs", b.totalDurationMs)
                    put("savedFiles", JSONArray(b.savedFiles))
                    put("status", b.status.label)
                    put("notes", b.notes)
                })
            }
        })
        put("reliabilityReports", JSONArray().apply {
            r.reliabilityReports.forEach { p ->
                put(JSONObject().apply {
                    put("cameraId", p.cameraId)
                    put("openClosePassed", "${p.openCloseCyclesPassed}/${p.openCloseCyclesRequested}")
                    put("avgOpenMs", p.avgOpenMs)
                    put("avgCloseMs", p.avgCloseMs)
                    put("measuredPreviewFps", p.measuredPreviewFps)
                    put("singleCaptureLatencyMs", p.singleCaptureLatencyMs)
                    put("consecutivePassed", "${p.consecutiveCyclesPassed}/${p.consecutiveCyclesRequested}")
                    put("consecutiveAvgLatencyMs", p.consecutiveAvgLatencyMs)
                    put("consecutiveMaxLatencyMs", p.consecutiveMaxLatencyMs)
                    put("startTempC", p.startTempC)
                    put("endTempC", p.endTempC)
                    put("tempDeltaC", p.tempDeltaC)
                    put("thermalStatus", p.thermalStatus)
                    put("baselineMemoryMb", p.baselineMemoryMb)
                    put("peakMemoryMb", p.peakMemoryMb)
                    put("status", p.status.label)
                    put("notes", p.notes)
                })
            }
        })
        put("capturedArtifacts", JSONArray(r.capturedArtifacts))
    }
}
