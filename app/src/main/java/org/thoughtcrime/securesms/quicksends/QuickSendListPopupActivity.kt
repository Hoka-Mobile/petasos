/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.contacts.paged.ContactSearchKey
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.safety.SafetyNumberBottomSheet

/**
 * Compact popup for choosing quick-send lists. The text and images of the message go out as one send.
 */
class QuickSendListPopupActivity : PassphraseRequiredActivity(), SafetyNumberBottomSheet.Callbacks {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    setContent {
      SignalTheme {
        ListPopup(
          onDismiss = { finish() },
          onSend = { chatIds -> confirmAndSend(chatIds) }
        )
      }
    }
  }

  private fun confirmAndSend(chatIds: Collection<RecipientId>) {
    val appContext = applicationContext
    lifecycleScope.launch {
      val payload = withContext(Dispatchers.IO) { loadPayload() }
      if (payload == null || !payload.hasAnything()) {
        Toast.makeText(this@QuickSendListPopupActivity, R.string.QuickSend__nothing_to_send, Toast.LENGTH_SHORT).show()
        return@launch
      }
      deliver(appContext, payload, chatIds)
    }
  }

  private suspend fun deliver(appContext: Context, payload: QuickSendSender.Payload, chatIds: Collection<RecipientId>) {
    if (!QuickSendSafetyCheck.confirm(this, chatIds)) return
    val sent = withContext(Dispatchers.IO) {
      QuickSendSender.send(appContext, payload, chatIds, skipSafetyNumberPrompt = true)
    }
    Toast.makeText(this, getString(R.string.QuickSend__sent_to_count, sent), Toast.LENGTH_SHORT).show()
    finish()
  }

  private fun loadPayload(): QuickSendSender.Payload? {
    val messageId = intent.getLongExtra(QuickSendPickerActivity.EXTRA_MESSAGE_ID, -1L)
    if (messageId > 0) {
      val record = SignalDatabase.messages.getMessageRecordOrNull(messageId) ?: return null
      if (!record.isOutgoing) {
        return null
      }
      return QuickSendSender.payloadFromMessage(this, record)
    }
    val templateId = intent.getLongExtra(QuickSendPickerActivity.EXTRA_TEMPLATE_ID, -1L)
    val template = SignalDatabase.quickSends.template(templateId) ?: return null
    return QuickSendSender.payloadFromTemplate(template.body, template.bodyRanges, template.media)
  }

  override fun sendAnywayAfterSafetyNumberChangedInBottomSheet(destinations: List<ContactSearchKey.RecipientSearchKey>) = Unit

  override fun onMessageResentAfterSafetyNumberChangeInBottomSheet() = Unit

  override fun onCanceled() = Unit
}

@Composable
private fun ListPopup(onDismiss: () -> Unit, onSend: (Set<RecipientId>) -> Unit) {
  val lists = remember { SignalDatabase.quickSends.lists() }
  var selected by remember { mutableStateOf(setOf<Long>()) }
  var confirm by remember { mutableStateOf(false) }
  val chatIds = remember(selected) { SignalDatabase.quickSends.recipientIdsForLists(selected) }

  Surface(color = MaterialTheme.colorScheme.surface) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
      Text(
        text = stringResource(R.string.QuickSend__send_to_list),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
      )
      if (lists.isEmpty()) {
        Text(
          text = stringResource(R.string.QuickSend__lists_empty),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )
      } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
          items(lists, key = { it.id }) { list ->
            val checked = list.id in selected
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { selected = if (checked) selected - list.id else selected + list.id }
                .padding(horizontal = 12.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Checkbox(checked = checked, onCheckedChange = null)
              Column(modifier = Modifier.padding(start = 4.dp)) {
                Text(text = list.name, color = MaterialTheme.colorScheme.onSurface)
                Text(
                  text = stringResource(R.string.QuickSend__chat_count, list.chatCount),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  style = MaterialTheme.typography.bodyMedium
                )
              }
            }
          }
        }
      }
      Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.QuickSend__cancel))
        }
        TextButton(
          onClick = { confirm = true },
          enabled = chatIds.isNotEmpty(),
          modifier = Modifier.weight(1f)
        ) {
          Text(stringResource(R.string.QuickSend__send))
        }
      }
    }
  }

  if (confirm) {
    AlertDialog(
      onDismissRequest = { confirm = false },
      title = { Text(stringResource(R.string.QuickSend__confirm_title), color = MaterialTheme.colorScheme.onSurface) },
      text = {
        Text(
          text = stringResource(R.string.QuickSend__confirm_body, chatIds.size),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      },
      confirmButton = {
        TextButton(onClick = {
          confirm = false
          onSend(chatIds)
        }) { Text(stringResource(R.string.QuickSend__send)) }
      },
      dismissButton = {
        TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }
}
