/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.core.ui.viewModel
import org.thoughtcrime.securesms.PassphraseRequiredActivity

/**
 * PETASOS: browse and replay locally saved chat captures. Not exported.
 */
class ChatCaptureActivity : PassphraseRequiredActivity() {

  companion object {
    private const val EXTRA_OPEN_ID = "chat_capture_open_id"

    @JvmStatic
    fun createIntent(context: Context, openId: Long = -1L): Intent {
      return Intent(context, ChatCaptureActivity::class.java).apply {
        if (openId > 0L) {
          putExtra(EXTRA_OPEN_ID, openId)
        }
      }
    }
  }

  private val viewModel by viewModel {
    ChatCaptureViewModel(ChatCaptureRepository(applicationContext))
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    val openId = intent.getLongExtra(EXTRA_OPEN_ID, -1L)
    if (openId > 0L) {
      viewModel.open(openId)
    }
    setContent {
      SignalTheme(useDynamicColors = true) {
        ChatCaptureScreen(
          viewModel = viewModel,
          onNavigateBack = { supportFinishAfterTransition() },
          onShare = { capture, format ->
            lifecycleScope.launch {
              ChatCaptureShare.share(this@ChatCaptureActivity, capture, format)
            }
          }
        )
      }
    }
  }
}
