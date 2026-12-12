package com.example.security

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat

/**
 * 100% offline AccessibilityService that monitors lock-screen biometric failure and lockout
 * messages across AOSP, OxygenOS (com.oplus.systemui), and ColorOS (com.coloros.systemui).
 * Active strictly while KeyguardManager.isKeyguardLocked is true.
 */
class FingerprintAccessibilityService : AccessibilityService() {

    // Only updated when a biometric failure or lockout keyword actually matches.
    private var lastMatchedElapsedMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return
        if (!keyguard.isKeyguardLocked) return

        val pkg = event.packageName?.toString().orEmpty().ifBlank { "unknown" }
        val eventTypeName = AccessibilityEvent.eventTypeToString(event.eventType)

        val collected = LinkedHashSet<String>()

        // Source 1: event.text and event.contentDescription
        event.text?.forEach { charSeq ->
            val trimmed = charSeq?.toString()?.trim().orEmpty()
            if (trimmed.isNotEmpty()) collected.add(trimmed)
        }
        event.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
            collected.add(it)
        }

        // Source 2: event.source node tree (walk children up to depth 6)
        runCatching {
            val sourceNode = event.source
            if (sourceNode != null) {
                collectNodeText(sourceNode, depth = 0, out = collected)
            }
        }

        // Source 3: rootInActiveWindow and interactive windows when event.text is empty
        val eventTextEmpty = event.text.isNullOrEmpty() ||
            event.text.all { it.isNullOrBlank() }
        if (eventTextEmpty) {
            runCatching {
                rootInActiveWindow?.let { root ->
                    collectNodeText(root, depth = 0, out = collected)
                }
            }
            runCatching {
                windows?.forEach { window ->
                    window?.root?.let { windowRoot ->
                        collectNodeText(windowRoot, depth = 0, out = collected)
                    }
                }
            }
        }

        val extractedText = collected.joinToString(separator = " | ")

        // Persist last 15 lock-screen accessibility events for on-device diagnostics
        if (extractedText.isNotEmpty() ||
            event.eventType == AccessibilityEvent.TYPE_ANNOUNCEMENT ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            BiometricDebugLogStore.appendEvent(
                context = this,
                packageName = pkg,
                eventType = eventTypeName,
                extractedText = extractedText
            )
        }

        if (extractedText.isEmpty()) return

        val lowerText = extractedText.lowercase()

        // Evaluate immediate lockout phrases first so "try again in 30s" bypasses attempt counter
        val matchedLockoutPhrase = LOCKOUT_PHRASES.firstOrNull { lowerText.contains(it) }
        val matchedFailedPhrase = if (matchedLockoutPhrase == null) {
            FAILED_SCAN_PHRASES.firstOrNull { lowerText.contains(it) }
        } else {
            null
        }

        if (matchedLockoutPhrase == null && matchedFailedPhrase == null) {
            // Unrelated lock-screen event: do NOT touch debounce timestamp
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (lastMatchedElapsedMs != 0L && nowElapsed - lastMatchedElapsedMs < MATCH_DEBOUNCE_MS) {
            return
        }
        lastMatchedElapsedMs = nowElapsed

        val action = if (matchedLockoutPhrase != null) {
            SecurityGuardService.ACTION_FINGERPRINT_LOCKOUT
        } else {
            SecurityGuardService.ACTION_FINGERPRINT_FAILED
        }
        val phrase = matchedLockoutPhrase ?: matchedFailedPhrase.orEmpty()

        Log.i(TAG, "Lock-screen biometric match [$action] phrase='$phrase' pkg=$pkg")

        val serviceIntent = Intent(this, SecurityGuardService::class.java).apply {
            this.action = action
            putExtra(SecurityGuardService.EXTRA_FAILURE_SOURCE, "Lock screen ($pkg)")
            putExtra(SecurityGuardService.EXTRA_MATCHED_PHRASE, phrase)
        }

        runCatching {
            ContextCompat.startForegroundService(this, serviceIntent)
        }.onFailure { err ->
            Log.e(TAG, "Failed to dispatch $action to SecurityGuardService", err)
        }
    }

    private fun collectNodeText(
        node: AccessibilityNodeInfo,
        depth: Int,
        out: MutableSet<String>
    ) {
        if (depth > MAX_TRAVERSAL_DEPTH || out.size >= MAX_TEXT_FRAGMENTS) return

        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }

        if (depth == MAX_TRAVERSAL_DEPTH) return

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (out.size >= MAX_TEXT_FRAGMENTS) break
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            collectNodeText(child, depth + 1, out)
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val TAG = "FingerprintAccService"
        private const val MATCH_DEBOUNCE_MS = 1_200L
        private const val MAX_TRAVERSAL_DEPTH = 6
        private const val MAX_TEXT_FRAGMENTS = 40

        // Immediate lockout phrases: bypass attempt threshold and trigger front capture immediately
        private val LOCKOUT_PHRASES = listOf(
            "too many",
            "try again in",
            "disabled",
            "locked out",
            "enter pin",
            "enter password",
            "draw pattern",
            "use pin",
            "use password",
            "biometric locked"
        )

        // Normal failed scan phrases: increment failedFingerprintCount and capture at threshold
        private val FAILED_SCAN_PHRASES = listOf(
            "not recognized",
            "try again",
            "didn't match",
            "doesn't match",
            "fingerprint not",
            "couldn't verify",
            "too fast",
            "move finger",
            "clean sensor",
            "partial",
            "no match",
            "failed",
            "not matched",
            "verify again",
            "hold longer",
            "press firmer"
        )
    }
}
