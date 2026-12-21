package com.framely.android.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class DisplayTelemetry(
    val physicalHz: Float = 0f,
    val renderFps: Int = 0,
    val width: Int = 1272,
    val height: Int = 2768,
    val modeId: Int = -1,
    val supportedModesSummary: List<String> = emptyList(),
)

/**
 * Monitors live physical refresh rate from DisplayManager and UI frame cadence via Choreographer.
 */
class LiveRefreshMonitor(context: Context) {
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _telemetry = MutableStateFlow(snapshotDisplay())
    val telemetry: StateFlow<DisplayTelemetry> = _telemetry.asStateFlow()

    private var started = false
    private var frameCount = 0
    private var windowStartNs = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshSnapshot()
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) refreshSnapshot()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            refreshSnapshot()
            mainHandler.postDelayed(this, 600L)
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!started) return
            if (windowStartNs == 0L) {
                windowStartNs = frameTimeNanos
            }
            frameCount++
            val elapsedNs = frameTimeNanos - windowStartNs
            if (elapsedNs >= 500_000_000L) {
                val fps = (frameCount * 1_000_000_000.0 / elapsedNs).roundToInt()
                frameCount = 0
                windowStartNs = frameTimeNanos
                val snap = snapshotDisplay(renderFps = fps)
                _telemetry.value = snap
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    fun start() {
        if (started) return
        started = true
        frameCount = 0
        windowStartNs = 0L
        displayManager.registerDisplayListener(displayListener, mainHandler)
        refreshSnapshot()
        mainHandler.postDelayed(pollRunnable, 600L)
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stop() {
        if (!started) return
        started = false
        displayManager.unregisterDisplayListener(displayListener)
        mainHandler.removeCallbacks(pollRunnable)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    fun refreshSnapshot() {
        _telemetry.value = snapshotDisplay(renderFps = _telemetry.value.renderFps)
    }

    private fun snapshotDisplay(renderFps: Int = 0): DisplayTelemetry {
        val display = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return DisplayTelemetry(renderFps = renderFps)
        val mode = display.mode
        val modes = display.supportedModes
            .sortedWith(compareByDescending<Display.Mode> { it.physicalWidth }.thenByDescending { it.refreshRate })
            .map { "${it.physicalWidth}×${it.physicalHeight} @ ${it.refreshRate.roundToInt()}Hz (id=${it.modeId})" }
        return DisplayTelemetry(
            physicalHz = display.refreshRate,
            renderFps = renderFps,
            width = mode.physicalWidth,
            height = mode.physicalHeight,
            modeId = mode.modeId,
            supportedModesSummary = modes,
        )
    }
}
