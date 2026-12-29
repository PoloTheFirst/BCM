// SPDX-License-Identifier: GPL-3.0-or-later

package com.bookcovermatcher.camera

import android.content.Context
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnAttach
import androidx.core.view.doOnLayout
import androidx.lifecycle.LifecycleOwner
import com.bookcovermatcher.core.autoscan.AutoScanEngine
import com.bookcovermatcher.core.autoscan.Boundary
import com.bookcovermatcher.core.autoscan.Corner
import com.bookcovermatcher.core.autoscan.CoverAppearance
import com.bookcovermatcher.core.autoscan.CoverDetector
import com.bookcovermatcher.core.autoscan.Luma
import com.bookcovermatcher.core.autoscan.ScanTick
import com.bookcovermatcher.core.vision.PixelImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout

/** Return false when the active screen cannot consume this sample. */
fun interface AutoScanSink {
    fun onTick(tick: ScanTick, image: PixelImage?): Boolean
}

/**
 * A single CameraX viewport feeds both preview and detection. The color image is decoded only
 * when the shutter fires, from the same buffer whose corners were just measured.
 */
class CameraController(context: Context) {
    private val appContext = context.applicationContext
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val pending = AtomicReference<CompletableDeferred<PixelImage>?>(null)
    private val outline = MutableStateFlow<Boundary?>(null)
    internal val edges = outline.asStateFlow()
    @Volatile var autoSink: AutoScanSink? = null
    @Volatile var fullFrame: Boolean = false
    @Volatile private var session = 0L

    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var previewView: PreviewView? = null

    // Accessed exclusively by analysisExecutor. Keep the most recent print across rebinds.
    private val shutter = AutoScanEngine()
    private var lastAnalysis = 0L
    private var prior: Boundary? = null

    fun start(owner: LifecycleOwner, view: PreviewView, onLive: () -> Unit, onError: (String) -> Unit) {
        stop()
        val current = session
        previewView = view
        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener({
            if (current != session) return@addListener
            view.doOnAttach {
                view.doOnLayout {
                    if (current != session) return@doOnLayout
                    try {
                        val p = future.get()
                        provider = p
                        val front = !p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        check(p.hasCamera(selector)) { "No camera found on this device." }
                        val resolution = ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(ResolutionStrategy(
                                Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            ))
                            .build()
                        val rotation = view.display.rotation
                        val live = Preview.Builder().setResolutionSelector(resolution).setTargetRotation(rotation).build()
                        live.setSurfaceProvider(view.surfaceProvider)
                        val frames = ImageAnalysis.Builder()
                            .setTargetRotation(rotation)
                            .setResolutionSelector(resolution)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        frames.setAnalyzer(analysisExecutor) { image ->
                            try {
                                if (current == session) handleFrame(image, current, front)
                            } catch (e: Exception) {
                                if (current == session) {
                                    pending.get()?.completeExceptionally(e)
                                    outline.value = null
                                    shutter.interrupt()
                                }
                            } finally {
                                image.close()
                            }
                        }
                        val group = UseCaseGroup.Builder()
                            .setViewPort(checkNotNull(view.viewPort) { NOT_READY })
                            .addUseCase(live).addUseCase(frames).build()
                        preview = live
                        analysis = frames
                        camera = p.bindToLifecycle(owner, selector, group)
                        onLive()
                    } catch (e: Exception) {
                        stop()
                        onError(e.message ?: e.javaClass.simpleName)
                    }
                }
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun stop() {
        session++
        pending.getAndSet(null)?.cancel()
        analysis?.clearAnalyzer()
        provider?.unbind(*listOfNotNull(preview, analysis).toTypedArray())
        preview = null
        analysis = null
        camera = null
        previewView = null
        outline.value = null
        if (!analysisExecutor.isShutdown) analysisExecutor.execute {
            shutter.interrupt()
            prior = null
        }
    }

    fun shutdown() {
        stop()
        analysisExecutor.shutdown()
    }

    fun focusAt(x: Float, y: Float) {
        val view = previewView ?: return
        val cam = camera ?: return
        try {
            val point = view.meteringPointFactory.createPoint(x, y)
            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
        } catch (_: Exception) {
            // Devices without touch focus can still use the shutter.
        }
    }

    suspend fun captureCover(timeoutMs: Long = 2500L): PixelImage {
        check(camera != null) { NOT_READY }
        val request = CompletableDeferred<PixelImage>()
        check(pending.compareAndSet(null, request)) { "Finishing the previous cover." }
        try {
            return withTimeout(timeoutMs) { request.await() }
        } catch (_: TimeoutCancellationException) {
            throw IllegalStateException(NOT_READY)
        } finally {
            request.cancel()
            pending.compareAndSet(request, null)
        }
    }

    private fun handleFrame(image: ImageProxy, current: Long, front: Boolean) {
        val manual = pending.get()?.takeIf { it.isActive }
        val now = SystemClock.elapsedRealtime()
        if (manual == null && now - lastAnalysis < 140) return
        lastAnalysis = now
        val crop = image.cropRect
        val rotation = image.imageInfo.rotationDegrees
        val y = image.planes.first()
        val luma = Luma.camera(y.buffer, y.rowStride, y.pixelStride,
            crop.left, crop.top, crop.width(), crop.height(), rotation)
        val raw = CoverDetector(luma).detect()
        val print = raw?.let { CoverAppearance.read(luma, it) }
        if (current != session) return
        // Two successive detections must agree before drawing a guide. A stale overlay never crops.
        val confirmed = raw?.takeIf { (prior?.movement(it) ?: 1f) < .055f }
        prior = raw
        outline.value = if (front) confirmed?.let { b ->
            Boundary(b.points.map { Corner(1 - it.x, it.y) })
        } else confirmed

        fun capture(boundary: Boundary): PixelImage {
            val bitmap = image.toBitmap()
            return try {
                bitmap.straighten(crop, rotation, boundary)
            } finally {
                bitmap.recycle()
            }
        }
        if (manual != null) {
            val boundary = if (fullFrame) Boundary.FULL else confirmed ?: Boundary.FULL
            val result = capture(boundary)
            if (current == session && manual.complete(result)) shutter.captured(now, print)
            return
        }

        val sink = autoSink
        if (sink == null || SystemClock.elapsedRealtime() - now > 300) {
            shutter.interrupt()
            return
        }
        val tick = shutter.step(now, raw, print, luma.mean)
        val result = if (tick.capture) capture(checkNotNull(raw)) else null
        if (current != session || autoSink !== sink || pending.get() != null || !sink.onTick(tick, result)) {
            shutter.interrupt()
        } else if (result != null) {
            shutter.captured(SystemClock.elapsedRealtime(), print)
        }
    }

    companion object {
        const val NOT_READY = "Camera stream is not ready yet."
    }
}
