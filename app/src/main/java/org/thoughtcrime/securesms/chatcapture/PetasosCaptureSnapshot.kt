package org.thoughtcrime.securesms.chatcapture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.thoughtcrime.securesms.util.EncryptedStreamUtils

/** An encrypted picture of the chat exactly as it was on screen. */
object PetasosCaptureSnapshot {
  fun file(context: Context, id: Long) = File(context.filesDir, "capture_snapshots/$id.enc")

  suspend fun grab(window: Window): Bitmap? = suspendCancellableCoroutine { continuation ->
    val view = window.decorView
    try {
      val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
      PixelCopy.request(
        window,
        bitmap,
        { result -> continuation.resume(if (result == PixelCopy.SUCCESS) bitmap else null) },
        Handler(Looper.getMainLooper())
      )
    } catch (_: IllegalArgumentException) {
      continuation.resume(null)
    }
  }

  fun store(context: Context, id: Long, bitmap: Bitmap) {
    val target = file(context, id)
    target.parentFile?.mkdirs()
    EncryptedStreamUtils.getOutputStream(context, target).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  fun load(context: Context, id: Long): Bitmap? {
    val source = file(context, id)
    if (!source.exists()) return null
    return runCatching { EncryptedStreamUtils.getInputStream(context, source).use { BitmapFactory.decodeStream(it) } }.getOrNull()
  }
}
