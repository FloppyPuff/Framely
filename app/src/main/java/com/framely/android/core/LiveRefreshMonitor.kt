package com.framely.android.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.FrameMetrics
import android.view.Window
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
 * Monitors live physical refresh rate from DisplayManager and real presented-frame cadence via
 * [Window.OnFrameMetricsAvailableListener].
 *
 * Frame metrics are strictly passive: the listener only reports frames that were actually drawn
 * by this window, so an idle UI never schedules frames or keeps the display busy by itself.
 */
class LiveRefreshMonitor(context: Context, private val window: Window) {
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _telemetry = MutableStateFlow(snapshotDisplay())
    val telemetry: StateFlow<DisplayTelemetry> = _telemetry.asStateFlow()

    private var started = false
    private var frameCount = 0
    private var windowStartNs = 0L
    private var lastFrameNs = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshSnapshot()
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) refreshSnapshot()
        }
    }

    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (!started) return@OnFrameMetricsAvailableListener
        val vsyncNs = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        if (vsyncNs <= 0L) return@OnFrameMetricsAvailableListener
        if (windowStartNs == 0L || vsyncNs - lastFrameNs > FRAME_GAP_RESET_NS) {
            windowStartNs = vsyncNs
            frameCount = 0
        }
        lastFrameNs = vsyncNs
        frameCount++
        val elapsedNs = vsyncNs - windowStartNs
        if (elapsedNs >= FPS_WINDOW_NS) {
            val fps = ((frameCount - 1) * 1_000_000_000.0 / elapsedNs).roundToInt()
            frameCount = 1
            windowStartNs = vsyncNs
            _telemetry.value = snapshotDisplay(renderFps = fps)
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            refreshSnapshot()
            mainHandler.postDelayed(this, 600L)
        }
    }

    fun start() {
        if (started) return
        started = true
        frameCount = 0
        windowStartNs = 0L
        lastFrameNs = 0L
        displayManager.registerDisplayListener(displayListener, mainHandler)
        window.addOnFrameMetricsAvailableListener(frameMetricsListener, mainHandler)
        refreshSnapshot()
        mainHandler.postDelayed(pollRunnable, 600L)
    }

    fun stop() {
        if (!started) return
        started = false
        displayManager.unregisterDisplayListener(displayListener)
        runCatching { window.removeOnFrameMetricsAvailableListener(frameMetricsListener) }
        mainHandler.removeCallbacks(pollRunnable)
    }

    fun refreshSnapshot() {
        val renderFps = if (lastFrameNs > 0L && System.nanoTime() - lastFrameNs <= FRAME_STALE_NS) {
            _telemetry.value.renderFps
        } else {
            0
        }
        if (lastFrameNs > 0L && System.nanoTime() - lastFrameNs > FRAME_STALE_NS) {
            windowStartNs = 0L
            frameCount = 0
        }
        _telemetry.value = snapshotDisplay(renderFps = renderFps)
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

    private companion object {
        const val FPS_WINDOW_NS = 500_000_000L
        const val FRAME_GAP_RESET_NS = 500_000_000L
        const val FRAME_STALE_NS = 1_000_000_000L
    }
}
