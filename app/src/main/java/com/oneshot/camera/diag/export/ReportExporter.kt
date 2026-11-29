package com.oneshot.camera.diag.export

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.oneshot.camera.diag.model.FullDiagnosticReport
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class ReportExporter(private val context: Context) {

    fun export(report: FullDiagnosticReport): Pair<String, String> {
        val stamp = System.currentTimeMillis()
        val txtName = "OneShot_Diag_${report.deviceInfo.model.replace(" ", "_")}_$stamp.txt"
        val jsonName = "OneShot_Diag_${report.deviceInfo.model.replace(" ", "_")}_$stamp.json"

        val txtContent = buildTextReport(report)
        val jsonContent = buildJsonReport(report).toString(2)

        val txtPath = saveFile(txtName, "text/plain", txtContent)
        val jsonPath = saveFile(jsonName, "application/json", jsonContent)
        return txtPath to jsonPath
    }

    private fun saveFile(fileName: String, mimeType: String, content: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/OneShotCamera")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Failed to create MediaStore entry")
            context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
            "Downloads/OneShotCamera/$fileName"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            val file = File(dir, fileName)
            FileOutputStream(file).use { it.write(content.toByteArray()) }
            file.absolutePath
        }
    }

    private fun buildTextReport(r: FullDiagnosticReport): String = buildString {
        appendLine("====================================================")
        appendLine("ONESHOT CAMERA - PHASE 1 HARDWARE DIAGNOSTIC REPORT")
        appendLine("Generated: ${r.generatedAtIso}")
        appendLine("====================================================")
        appendLine("DEVICE: ${r.deviceInfo.manufacturer} ${r.deviceInfo.model} (${r.deviceInfo.device})")
        appendLine("SoC: ${r.deviceInfo.socModel} | Hardware: ${r.deviceInfo.hardware}")
        appendLine("Android: ${r.deviceInfo.androidVersion} (API ${r.deviceInfo.sdkInt}) | Build: ${r.deviceInfo.buildDisplay}")
        appendLine("Enumerated Camera IDs: ${r.deviceInfo.totalCameraIds}")
        appendLine()

        r.cameras.forEach { c ->
            appendLine("----------------------------------------------------")
            appendLine("CAMERA ID: ${c.cameraId} [${c.lensFacing}] | Level: ${c.hardwareLevel}")
            appendLine("----------------------------------------------------")
            appendLine("Logical Multi-Camera : ${c.isLogicalMultiCamera.label} | Physical IDs: ${c.physicalCameraIds.ifEmpty { listOf("None") }}")
            appendLine("RAW_SENSOR Support   : ${c.rawSensorSupport.label}")
            appendLine("Manual Sensor        : ${c.manualSensorSupport.label}")
            appendLine("Manual Post-Process  : ${c.manualPostProcessingSupport.label}")
            appendLine("OIS Support          : ${c.oisSupport.label} (Modes: ${c.oisModes})")
            appendLine("Video Stabilization  : ${c.videoStabilizationModes}")
            appendLine("Flash Available      : ${c.flashAvailable.label}")
            appendLine("Max JPEG / YUV / RAW : ${c.maxJpegSize} | ${c.maxYuvSize} | ${c.maxRawSize}")
            appendLine("ISO Range            : ${c.isoRange}")
            appendLine("Exposure Time Range  : ${c.exposureTimeRange}")
            appendLine("AE Compensation      : ${c.aeCompensationRange}")
            appendLine("AF Modes             : ${c.afModes}")
            appendLine("Focus Distance       : Min=${c.minFocusDistance}, Hyperfocal=${c.hyperfocalDistance} (${c.focusCalibration})")
            appendLine("AWB Modes            : ${c.awbModes}")
            appendLine("FPS Ranges           : ${c.fpsRanges}")
            appendLine("Zoom                 : Digital=${c.maxDigitalZoom} | Ratio=${c.zoomRatioRange}")
            appendLine("Optics               : FocalLengths=${c.focalLengthsMm} | Apertures=${c.apertures}")
            appendLine("Sensor Physical Size : ${c.sensorPhysicalSizeMm}")
            appendLine("Pixel / Active Array : ${c.pixelArraySize} / ${c.activeArraySize}")
            appendLine("Noise Reduction      : ${c.noiseReductionModes}")
            appendLine("Edge Enhancement     : ${c.edgeModes}")
            appendLine("Distortion Corr.     : ${c.distortionCorrectionModes}")
            appendLine("Aberration Corr.     : ${c.aberrationCorrectionModes}")
            appendLine("JPEG Sizes (${c.jpegSizes.size}): ${c.jpegSizes}")
            appendLine("YUV Sizes  (${c.yuvSizes.size}): ${c.yuvSizes}")
            appendLine("RAW Sizes  (${c.rawSizes.size}): ${c.rawSizes}")
            appendLine()
        }

        appendLine("====================================================")
        appendLine("TEST RESULTS (${r.testResults.size})")
        appendLine("====================================================")
        if (r.testResults.isEmpty()) appendLine("No runtime tests executed yet.")
        r.testResults.forEach { t ->
            appendLine("[${t.status.label}] Cam ${t.cameraId} - ${t.testName}: ${t.detail}")
        }
        appendLine()
        appendLine("CAPTURE METADATA LOGS (${r.metadataLogs.size})")
        r.metadataLogs.forEach { appendLine("  $it") }
    }

    private fun buildJsonReport(r: FullDiagnosticReport): JSONObject = JSONObject().apply {
        put("generatedAt", r.generatedAtIso)
        put("device", JSONObject().apply {
            put("manufacturer", r.deviceInfo.manufacturer)
            put("model", r.deviceInfo.model)
            put("device", r.deviceInfo.device)
            put("soc", r.deviceInfo.socModel)
            put("androidVersion", r.deviceInfo.androidVersion)
            put("sdkInt", r.deviceInfo.sdkInt)
            put("buildDisplay", r.deviceInfo.buildDisplay)
            put("totalCameraIds", r.deviceInfo.totalCameraIds)
        })
        put("cameras", JSONArray().apply {
            r.cameras.forEach { c ->
                put(JSONObject().apply {
                    put("cameraId", c.cameraId)
                    put("lensFacing", c.lensFacing)
                    put("hardwareLevel", c.hardwareLevel)
                    put("isLogicalMultiCamera", c.isLogicalMultiCamera.label)
                    put("physicalCameraIds", JSONArray(c.physicalCameraIds))
                    put("rawSensorSupport", c.rawSensorSupport.label)
                    put("manualSensorSupport", c.manualSensorSupport.label)
                    put("manualPostProcessingSupport", c.manualPostProcessingSupport.label)
                    put("oisSupport", c.oisSupport.label)
                    put("flashAvailable", c.flashAvailable.label)
                    put("maxJpegSize", c.maxJpegSize)
                    put("maxYuvSize", c.maxYuvSize)
                    put("maxRawSize", c.maxRawSize)
                    put("isoRange", c.isoRange)
                    put("exposureTimeRange", c.exposureTimeRange)
                    put("aeCompensationRange", c.aeCompensationRange)
                    put("minFocusDistance", c.minFocusDistance)
                    put("zoomRatioRange", c.zoomRatioRange)
                    put("maxDigitalZoom", c.maxDigitalZoom)
                    put("sensorPhysicalSizeMm", c.sensorPhysicalSizeMm)
                    put("pixelArraySize", c.pixelArraySize)
                    put("jpegSizes", JSONArray(c.jpegSizes))
                    put("yuvSizes", JSONArray(c.yuvSizes))
                    put("rawSizes", JSONArray(c.rawSizes))
                    put("afModes", JSONArray(c.afModes))
                    put("awbModes", JSONArray(c.awbModes))
                    put("fpsRanges", JSONArray(c.fpsRanges))
                    put("noiseReductionModes", JSONArray(c.noiseReductionModes))
                    put("edgeModes", JSONArray(c.edgeModes))
                    put("distortionCorrectionModes", JSONArray(c.distortionCorrectionModes))
                    put("aberrationCorrectionModes", JSONArray(c.aberrationCorrectionModes))
                })
            }
        })
        put("tests", JSONArray().apply {
            r.testResults.forEach { t ->
                put(JSONObject().apply {
                    put("testName", t.testName)
                    put("cameraId", t.cameraId)
                    put("status", t.status.label)
                    put("detail", t.detail)
                })
            }
        })
        put("metadataLogs", JSONArray(r.metadataLogs))
    }
}
