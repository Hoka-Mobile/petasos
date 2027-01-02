/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.FileProviderUtil
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Renders a capture to a cache-only PNG or JPEG and hands it to the system share sheet.
 * Does not write to the gallery. The capture itself stays as structured rows, not an image file.
 */
object ChatCaptureShare {

  private val TAG = Log.tag(ChatCaptureShare::class.java)

  suspend fun share(
    activity: ComponentActivity,
    capture: ChatCapture,
    format: ChatCaptureRules.ShareFormat
  ) {
    val file = ChatCaptureRules.shareFile(activity.cacheDir, capture.id, format)
    try {
      val images = withContext(Dispatchers.IO) {
        capture.messages
          .flatMap { it.images }
          .map { it.filePath }
          .distinct()
          .associateWith { path -> decodeCaptureImage(activity, path) }
      }
      val bitmap = withContext(Dispatchers.IO) { PetasosCaptureSnapshot.load(activity, capture.id) } ?: try {
        render(activity, capture, images)
      } finally {
        images.values.forEach { it?.bitmap?.recycle() }
      }
      withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        file.parentFile?.listFiles()?.forEach { existing ->
          if (existing != file) {
            existing.delete()
          }
        }
        FileOutputStream(file).use { output ->
          val compress = if (format == ChatCaptureRules.ShareFormat.PNG) {
            Bitmap.CompressFormat.PNG
          } else {
            Bitmap.CompressFormat.JPEG
          }
          val quality = if (format == ChatCaptureRules.ShareFormat.PNG) 100 else ChatCaptureRules.JPEG_QUALITY
          if (!bitmap.compress(compress, quality, output)) {
            throw IllegalStateException("compress failed")
          }
        }
        bitmap.recycle()
      }
      if (ChatCaptureRules.isGalleryPath(file.absolutePath)) {
        file.delete()
        throw IllegalStateException("refusing gallery path")
      }
      val uri = FileProviderUtil.getUriFor(activity, file)
      val send = Intent(Intent.ACTION_SEND).apply {
        type = format.mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      activity.startActivity(Intent.createChooser(send, activity.getString(R.string.ChatCapture__share)))
    } catch (t: Throwable) {
      Log.w(TAG, "Share failed for capture id=${capture.id}")
      file.delete()
      Toast.makeText(activity, R.string.ChatCapture__share_failed, Toast.LENGTH_SHORT).show()
    }
  }

  private suspend fun render(
    activity: ComponentActivity,
    capture: ChatCapture,
    preloadedImages: Map<String, CaptureImageBitmap?>
  ): Bitmap {
    val width = minOf(activity.resources.displayMetrics.widthPixels, ChatCaptureRules.MAX_SHARE_WIDTH_PX)
      .coerceAtLeast(1)
    return suspendCancellableCoroutine { continuation ->
      val composeView = ComposeView(activity).apply {
        setViewTreeLifecycleOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setContent {
          SignalTheme {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
              ChatCaptureShareDocument(capture = capture, preloadedImages = preloadedImages)
            }
          }
        }
      }
      val host = FrameLayout(activity).apply {
        visibility = View.INVISIBLE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(composeView, ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))
      }
      val content = activity.findViewById<ViewGroup>(android.R.id.content)
      content.addView(host, ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))
      fun cleanup() {
        content.removeView(host)
      }
      continuation.invokeOnCancellation { cleanup() }
      composeView.post {
        try {
          measureAndLayout(composeView, width)
          composeView.post {
            try {
              measureAndLayout(composeView, width)
              val drawn = composeView.width.coerceAtLeast(1)
              val tall = composeView.height.coerceAtLeast(1)
              val full = Bitmap.createBitmap(drawn, tall, Bitmap.Config.ARGB_8888)
              val fill = TypedValue()
              val filled = activity.theme.resolveAttribute(com.google.android.material.R.attr.colorSurface, fill, true)
              full.eraseColor(if (filled) fill.data else android.graphics.Color.WHITE)
              composeView.draw(Canvas(full))
              cleanup()
              val maxHeight = ChatCaptureRules.MAX_SHARE_HEIGHT_PX
              val result = if (tall > maxHeight) {
                val scaledWidth = (drawn * (maxHeight.toFloat() / tall)).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(full, scaledWidth, maxHeight, true)
                full.recycle()
                scaled
              } else {
                full
              }
              if (continuation.isActive) {
                continuation.resume(result)
              } else {
                result.recycle()
              }
            } catch (t: Throwable) {
              cleanup()
              if (continuation.isActive) {
                continuation.resumeWithException(t)
              }
            }
          }
        } catch (t: Throwable) {
          cleanup()
          if (continuation.isActive) {
            continuation.resumeWithException(t)
          }
        }
      }
    }
  }

  private fun measureAndLayout(view: View, width: Int) {
    view.measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    view.layout(0, 0, view.measuredWidth.coerceAtLeast(1), view.measuredHeight.coerceAtLeast(1))
  }
}
