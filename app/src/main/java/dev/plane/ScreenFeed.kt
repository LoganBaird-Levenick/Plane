package dev.plane

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Explicit, revocable projection. The acquisition thread samples at most once per voice unit. */
internal class ScreenFeed(context: Context, grant: Intent, revoked: () -> Unit) : AutoCloseable {
    private val projection = checkNotNull(checkNotNull(context.getSystemService(MediaProjectionManager::class.java))
        .getMediaProjection(Activity.RESULT_OK,grant))
    private val metrics = context.resources.displayMetrics
    private val reader = ImageReader.newInstance(576,1024,PixelFormat.RGBA_8888,2)
    @Volatile private var visible = true
    private val callback = object: MediaProjection.Callback() {
        override fun onStop() { revoked() }
        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) { visible = isVisible }
    }
    init { projection.registerCallback(callback,Handler(Looper.getMainLooper())) }
    private val display = checkNotNull(projection.createVirtualDisplay("Plane",576,1024,metrics.densityDpi,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.surface,null,null))

    fun jpeg(): String? {
        if (!visible) return null
        val img = reader.acquireLatestImage() ?: return null
        return img.use {
            val plane = it.planes.first()
            val padded = Bitmap.createBitmap(plane.rowStride / plane.pixelStride,it.height,Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            val bitmap = Bitmap.createBitmap(padded,0,0,it.width,it.height)
            val data = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG,68,data)
            bitmap.recycle()
            if (padded !== bitmap) padded.recycle()
            if (visible) Base64.encodeToString(data.toByteArray(),Base64.NO_WRAP) else null
        }
    }
    override fun close() {
        visible = false
        projection.unregisterCallback(callback)
        display.release()
        reader.close()
        projection.stop()
    }
}
