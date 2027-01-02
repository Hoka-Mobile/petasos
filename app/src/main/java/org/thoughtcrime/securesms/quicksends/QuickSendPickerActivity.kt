/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.contacts.paged.ContactSearchKey
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.safety.SafetyNumberBottomSheet

/**
 * Pick one or more quick-send lists, or pick chats by hand.
 * A confirmed list send skips the safety-number sheet. A hand-picked send keeps it.
 */
class QuickSendPickerActivity : PassphraseRequiredActivity(), SafetyNumberBottomSheet.Callbacks {

  private var pendingChatIds: List<RecipientId> = emptyList()
  private var pendingPayload: QuickSendSender.Payload? = null

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val handPicked = intent.getBooleanExtra(EXTRA_HAND_PICKED, false)
    setContent {
      SignalTheme {
        if (handPicked) {
          HandPickScreen(onBack = { finish() }, onSend = { chatIds -> confirmAndSend(chatIds, skipSafetyNumberPrompt = false) })
        } else {
          ListPickScreen(onBack = { finish() }, onSend = { chatIds -> confirmAndSend(chatIds, skipSafetyNumberPrompt = true) })
        }
      }
    }
  }

  private fun confirmAndSend(chatIds: Collection<RecipientId>, skipSafetyNumberPrompt: Boolean) {
    val appContext = applicationContext
    lifecycleScope.launch {
      val payload = withContext(Dispatchers.IO) { loadPayload() }
      if (payload == null || !payload.hasAnything()) {
        Toast.makeText(this@QuickSendPickerActivity, R.string.QuickSend__nothing_to_send, Toast.LENGTH_SHORT).show()
        return@launch
      }
      if (!skipSafetyNumberPrompt) {
        val untrusted = withContext(Dispatchers.IO) { QuickSendSafetyCheck.changedPeople(chatIds) }
        if (untrusted.isNotEmpty()) {
          pendingChatIds = chatIds.toList()
          pendingPayload = payload
          SafetyNumberBottomSheet.forRecipientIdsAndDestinations(
            untrusted,
            chatIds.map { ContactSearchKey.RecipientSearchKey(it, false) }
          ).show(supportFragmentManager)
          return@launch
        }
      }
      deliver(appContext, payload, chatIds, skipSafetyNumberPrompt)
    }
  }

  private suspend fun deliver(
    appContext: Context,
    payload: QuickSendSender.Payload,
    chatIds: Collection<RecipientId>,
    skipSafetyNumberPrompt: Boolean
  ) {
    if (skipSafetyNumberPrompt && !QuickSendSafetyCheck.confirm(this, chatIds)) return
    val sent = withContext(Dispatchers.IO) {
      QuickSendSender.send(appContext, payload, chatIds, skipSafetyNumberPrompt)
    }
    Toast.makeText(this, getString(R.string.QuickSend__sent_to_count, sent), Toast.LENGTH_SHORT).show()
    finish()
  }

  private fun loadPayload(): QuickSendSender.Payload? {
    val messageId = intent.getLongExtra(EXTRA_MESSAGE_ID, -1L)
    if (messageId > 0) {
      val record = SignalDatabase.messages.getMessageRecordOrNull(messageId) ?: return null
      if (!record.isOutgoing) {
        return null
      }
      return QuickSendSender.payloadFromMessage(this, record)
    }
    val templateId = intent.getLongExtra(EXTRA_TEMPLATE_ID, -1L)
    val template = SignalDatabase.quickSends.template(templateId) ?: return null
    return QuickSendSender.payloadFromTemplate(template.body, template.bodyRanges, template.media)
  }

  override fun sendAnywayAfterSafetyNumberChangedInBottomSheet(destinations: List<ContactSearchKey.RecipientSearchKey>) {
    val payload = pendingPayload ?: return
    val chatIds = pendingChatIds
    pendingPayload = null
    pendingChatIds = emptyList()
    lifecycleScope.launch {
      deliver(applicationContext, payload, chatIds, skipSafetyNumberPrompt = false)
    }
  }

  override fun onMessageResentAfterSafetyNumberChangeInBottomSheet() = Unit

  override fun onCanceled() {
    pendingPayload = null
    pendingChatIds = emptyList()
  }

  companion object {
    internal const val EXTRA_MESSAGE_ID = "quick_send_message_id"
    internal const val EXTRA_TEMPLATE_ID = "quick_send_template_id"
    private const val EXTRA_HAND_PICKED = "quick_send_hand_picked"

    fun forMessage(context: Context, messageId: Long): Intent {
      return Intent(context, QuickSendListPopupActivity::class.java)
        .putExtra(EXTRA_MESSAGE_ID, messageId)
    }

    fun forTemplateLists(context: Context, templateId: Long): Intent {
      return Intent(context, QuickSendListPopupActivity::class.java)
        .putExtra(EXTRA_TEMPLATE_ID, templateId)
    }

    fun forTemplateChats(context: Context, templateId: Long): Intent {
      return Intent(context, QuickSendPickerActivity::class.java)
        .putExtra(EXTRA_TEMPLATE_ID, templateId)
        .putExtra(EXTRA_HAND_PICKED, true)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListPickScreen(onBack: () -> Unit, onSend: (Set<RecipientId>) -> Unit) {
  val lists = remember { SignalDatabase.quickSends.lists() }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableStateOf(setOf<Long>()) }
  var confirm by remember { mutableStateOf(false) }
  val visible = lists.filter { it.name.contains(query, ignoreCase = true) }
  val chatIds = remember(selected) { SignalDatabase.quickSends.recipientIdsForLists(selected) }
  val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.QuickSend__send_to_list), color = MaterialTheme.colorScheme.onSurface) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        }
      )
    },
    bottomBar = {
      Button(
        onClick = { confirm = true },
        enabled = chatIds.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().padding(16.dp)
      ) { Text(stringResource(R.string.QuickSend__send)) }
    }
  ) { padding ->
    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
      item {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
          singleLine = true,
          shape = RoundedCornerShape(28.dp),
          placeholder = { Text(stringResource(R.string.QuickSend__search_lists)) }
        )
      }
      if (lists.isEmpty()) {
        item {
          Text(
            text = stringResource(R.string.QuickSend__lists_empty),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
          )
        }
      }
      items(visible, key = { it.id }) { list ->
        val checked = list.id in selected
        ListItem(
          headlineContent = { Text(list.name, color = MaterialTheme.colorScheme.onSurface) },
          supportingContent = {
            Text(
              stringResource(R.string.QuickSend__chat_count, list.chatCount),
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          },
          trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
          colors = colors,
          modifier = Modifier.clickable { selected = if (checked) selected - list.id else selected + list.id }
        )
      }
    }
  }

  if (confirm) {
    ConfirmSendDialog(
      count = chatIds.size,
      onDismiss = { confirm = false },
      onConfirm = {
        confirm = false
        onSend(chatIds)
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HandPickScreen(onBack: () -> Unit, onSend: (Set<RecipientId>) -> Unit) {
  val context = LocalContext.current
  val chats = remember {
    SignalDatabase.quickSends.conversationChats()
      .map { Recipient.resolved(it) }
      .filter { QuickSendSender.isListChat(it) }
  }
  var query by remember { mutableStateOf("") }
  var selected by remember { mutableStateOf(setOf<RecipientId>()) }
  var confirm by remember { mutableStateOf(false) }
  val visible = chats.filter { it.getDisplayName(context).contains(query, ignoreCase = true) }
  val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.QuickSend__pick_chats), color = MaterialTheme.colorScheme.onSurface) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        }
      )
    },
    bottomBar = {
      Button(
        onClick = { confirm = true },
        enabled = selected.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().padding(16.dp)
      ) { Text(stringResource(R.string.QuickSend__send)) }
    }
  ) { padding ->
    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
      item {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
          singleLine = true,
          shape = RoundedCornerShape(28.dp),
          placeholder = { Text(stringResource(R.string.QuickSend__search_chats)) }
        )
      }
      items(visible, key = { it.id.toLong() }) { recipient ->
        val checked = recipient.id in selected
        ListItem(
          headlineContent = { Text(recipient.getDisplayName(context), color = MaterialTheme.colorScheme.onSurface) },
          supportingContent = {
            Text(
              if (recipient.isPushGroup) stringResource(R.string.QuickSend__group) else stringResource(R.string.QuickSend__direct),
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          },
          leadingContent = {
            AvatarImage(recipient = recipient, modifier = Modifier.size(40.dp), contentDescription = null)
          },
          trailingContent = { Checkbox(checked = checked, onCheckedChange = null) },
          colors = colors,
          modifier = Modifier.clickable { selected = if (checked) selected - recipient.id else selected + recipient.id }
        )
      }
    }
  }

  if (confirm) {
    ConfirmSendDialog(
      count = selected.size,
      onDismiss = { confirm = false },
      onConfirm = {
        confirm = false
        onSend(selected)
      }
    )
  }
}

@Composable
private fun ConfirmSendDialog(count: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.QuickSend__confirm_title), color = MaterialTheme.colorScheme.onSurface) },
    text = {
      Text(
        text = stringResource(R.string.QuickSend__confirm_body, count),
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    },
    confirmButton = {
      TextButton(onClick = onConfirm) { Text(stringResource(R.string.QuickSend__send)) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.QuickSend__cancel)) }
    }
  )
}
