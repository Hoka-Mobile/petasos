/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.Toast
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.scribbles.ImageEditorFragment

/**
 * Hosts the same image editor a chat uses, and returns the rendered image.
 */
class MyMessageImageEditorActivity : PassphraseRequiredActivity(), ImageEditorFragment.Controller {

  private var frameId: Int = 0

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val uri = intent.data
    if (uri == null) {
      finish()
      return
    }
    val frame = FrameLayout(this)
    frameId = android.view.View.generateViewId()
    frame.id = frameId
    setContentView(frame)
    if (savedInstanceState == null) {
      supportFragmentManager.beginTransaction()
        .replace(frameId, ImageEditorFragment.newInstance(uri))
        .commit()
    }
  }

  override fun onTouchEventsNeeded(needed: Boolean) = Unit

  override fun onRequestFullScreen(fullScreen: Boolean, hideKeyboard: Boolean) = Unit

  override fun onDoneEditing() {
    val editor = supportFragmentManager.findFragmentById(frameId) as? ImageEditorFragment
    if (editor == null) {
      finish()
      return
    }
    try {
      val rendered = editor.renderToSingleUseBlob()
      setResult(RESULT_OK, Intent().setData(rendered))
    } catch (e: Exception) {
      Toast.makeText(this, R.string.QuickSend__image_failed, Toast.LENGTH_SHORT).show()
      setResult(RESULT_CANCELED)
    }
    finish()
  }

  override fun onCancelEditing() {
    setResult(RESULT_CANCELED)
    finish()
  }

  override fun onMainImageLoaded() = Unit

  override fun onMainImageFailedToLoad() {
    Toast.makeText(this, R.string.QuickSend__image_failed, Toast.LENGTH_SHORT).show()
    finish()
  }

  override fun restoreState() = Unit

  companion object {
    fun intent(context: Context, uri: Uri): Intent {
      return Intent(context, MyMessageImageEditorActivity::class.java)
        .setData(uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }
}
