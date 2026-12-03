/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.core.ui.viewModel
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.chatcapture.ChatCaptureActivity

/**
 * PETASOS: private, on-device notes about people and chats.
 *
 * Notes are stored only in the encrypted Signal database on this phone. This screen has no send, share,
 * forward, export, or sync action, and it never passes note text to another app or to a conversation.
 */
class PetasosNotesActivity : PassphraseRequiredActivity() {

  companion object {
    private const val EXTRA_RECIPIENT_ID = "petasos_notes_recipient_id"
    private const val EXTRA_THREAD_ID = "petasos_notes_thread_id"
    private const val NO_ID = -1L

    /** All notes. */
    @JvmStatic
    fun createIntent(context: Context): Intent {
      return Intent(context, PetasosNotesActivity::class.java)
    }

    /** Notes about one chat. New notes start linked to that chat. */
    @JvmStatic
    fun createIntent(context: Context, recipientId: RecipientId, threadId: Long): Intent {
      return Intent(context, PetasosNotesActivity::class.java).apply {
        putExtra(EXTRA_RECIPIENT_ID, recipientId.toLong())
        putExtra(EXTRA_THREAD_ID, threadId)
      }
    }
  }

  private val viewModel by viewModel {
    val recipientId = intent.getLongExtra(EXTRA_RECIPIENT_ID, NO_ID)
    val threadId = intent.getLongExtra(EXTRA_THREAD_ID, NO_ID)
    PetasosNotesViewModel(
      repository = PetasosNotesRepository(applicationContext),
      scopeRecipientId = if (recipientId > 0) RecipientId.from(recipientId) else null,
      scopeThreadId = if (threadId > 0) threadId else null
    )
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    setContent {
      SignalTheme {
        PetasosNotesScreen(
          viewModel = viewModel,
          onNavigateBack = { supportFinishAfterTransition() },
          onOpenChat = ::openChat,
          onViewSavedChats = { startActivity(ChatCaptureActivity.createIntent(this)) }
        )
      }
    }
  }

  override fun onPause() {
    super.onPause()
    // Autosave like a native notes app: if the user leaves mid-edit, keep their work.
    viewModel.onSaveInPlace()
  }

  private fun openChat(reference: PetasosNoteReference) {
    lifecycleScope.launch {
      startActivity(viewModel.createOpenChatIntent(reference))
    }
  }
}
