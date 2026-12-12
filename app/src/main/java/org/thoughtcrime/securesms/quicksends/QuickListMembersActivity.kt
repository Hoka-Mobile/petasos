/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.profiles.AvatarHelper
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.PetasosMotion
import androidx.compose.ui.platform.LocalView

/**
 * The group chats and direct chats that a quick list sends to.
 */
class QuickListMembersActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val listId = intent.getLongExtra(EXTRA_LIST_ID, -1L)
    setContent {
      SignalTheme {
        MembersScreen(listId = listId, onBack = { finish() })
      }
    }
  }

  companion object {
    private const val EXTRA_LIST_ID = "quick_list_id"

    fun intent(context: Context, listId: Long): Intent {
      return Intent(context, QuickListMembersActivity::class.java).putExtra(EXTRA_LIST_ID, listId)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MembersScreen(listId: Long, onBack: () -> Unit) {
  val context = LocalContext.current
  val view = LocalView.current
  val scope = rememberCoroutineScope()
  var generation by remember { mutableIntStateOf(0) }
  val name = remember(listId) { SignalDatabase.quickSends.lists().firstOrNull { it.id == listId }?.name.orEmpty() }
  val listRecipientId = remember(listId, generation) {
    SignalDatabase.quickSends.chatRecipient(listId) ?: SignalDatabase.quickSends.ensureChat(listId, name)
  }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    val app = context.applicationContext
    scope.launch(Dispatchers.IO) {
      val recipientId = SignalDatabase.quickSends.chatRecipient(listId) ?: return@launch
      app.contentResolver.openInputStream(uri)?.use { input ->
        AvatarHelper.setAvatar(app, recipientId, input)
      }
      val recipient = Recipient.resolved(recipientId)
      if (recipient.isGroup) {
        SignalDatabase.groups.onAvatarUpdated(recipient.requireGroupId(), true)
      }
      withContext(Dispatchers.Main) { generation += 1 }
    }
  }
  val chats = remember(listId) {
    SignalDatabase.quickSends.members(listId)
      .map { Recipient.resolved(it) }
      .filter { QuickSendSender.isListChat(it) }
  }
  val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(text = name, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(
              text = stringResource(R.string.QuickSend__chats_on_list),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        }
      )
    }
  ) { padding ->
    Column(modifier = Modifier.fillMaxSize().padding(padding)) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        AvatarImage(
          recipientId = listRecipientId,
          modifier = Modifier.size(96.dp),
          contentDescription = stringResource(R.string.QuickSend__change_photo)
        )
        TextButton(onClick = {
          PetasosMotion.haptic(view)
          picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) {
          Text(stringResource(R.string.QuickSend__change_photo))
        }
      }
      if (chats.isEmpty()) {
      Text(
        text = stringResource(R.string.QuickSend__no_chats_on_list),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(24.dp)
      )
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(chats, key = { it.id.toLong() }) { recipient ->
          ListItem(
            headlineContent = { Text(recipient.getDisplayName(context), color = MaterialTheme.colorScheme.onSurface) },
            supportingContent = {
              Text(
                text = if (recipient.isPushGroup) stringResource(R.string.QuickSend__group) else stringResource(R.string.QuickSend__direct),
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            },
            leadingContent = {
              AvatarImage(recipient = recipient, modifier = Modifier.size(40.dp), contentDescription = null)
            },
            colors = colors
          )
        }
      }
    }
    }
  }
}
