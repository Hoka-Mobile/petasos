/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.QuickSendTable
import org.thoughtcrime.securesms.database.SignalDatabase

/**
 * Saved messages on the notes tab. Each template stays until the user edits or deletes it.
 */
class MyMessagesActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    setContent {
      SignalTheme {
        MyMessagesScreen(
          onBack = { finish() },
          onCreate = { startActivity(MyMessageEditorActivity.createIntent(this)) },
          onEdit = { id -> startActivity(MyMessageEditorActivity.editIntent(this, id)) },
          onSendToList = { id -> startActivity(QuickSendPickerActivity.forTemplateLists(this, id)) },
          onSendToChats = { id -> startActivity(QuickSendPickerActivity.forTemplateChats(this, id)) }
        )
      }
    }
  }

  companion object {
    fun intent(context: Context): Intent = Intent(context, MyMessagesActivity::class.java)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MyMessagesScreen(
  onBack: () -> Unit,
  onCreate: () -> Unit,
  onEdit: (Long) -> Unit,
  onSendToList: (Long) -> Unit,
  onSendToChats: (Long) -> Unit
) {
  var generation by remember { mutableIntStateOf(0) }
  var pendingDelete by remember { mutableStateOf<Long?>(null) }
  val templates = remember(generation) { SignalDatabase.quickSends.templates() }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    generation += 1
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.QuickSend__my_messages), color = MaterialTheme.colorScheme.onSurface) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        }
      )
    },
    floatingActionButton = {
      FloatingActionButton(onClick = onCreate) {
        Icon(imageVector = SignalIcons.Plus.imageVector, contentDescription = stringResource(R.string.QuickSend__new_message))
      }
    }
  ) { padding ->
    if (templates.isEmpty()) {
      Text(
        text = stringResource(R.string.QuickSend__my_messages_empty),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(padding).padding(24.dp)
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        items(templates, key = { it.id }) { template ->
          TemplateRow(
            template = template,
            onEdit = { onEdit(template.id) },
            onDelete = { pendingDelete = template.id },
            onSendToList = { onSendToList(template.id) },
            onSendToChats = { onSendToChats(template.id) }
          )
        }
      }
    }
  }

  val deleteId = pendingDelete
  if (deleteId != null) {
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text(stringResource(R.string.QuickSend__delete_message_question), color = MaterialTheme.colorScheme.onSurface) },
      confirmButton = {
        TextButton(onClick = {
          SignalDatabase.quickSends.deleteTemplate(deleteId)
          pendingDelete = null
          generation += 1
        }) { Text(stringResource(R.string.QuickSend__delete), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }
}

@Composable
private fun TemplateRow(
  template: QuickSendTable.TemplateSummary,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onSendToList: () -> Unit,
  onSendToChats: () -> Unit
) {
  Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
    val preview = template.body.ifBlank { stringResource(R.string.QuickSend__image) }
    Text(
      text = preview,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis
    )
    if (template.hasImage && template.body.isNotBlank()) {
      Text(
        text = stringResource(R.string.QuickSend__includes_image),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium
      )
    }
    Row {
      TextButton(onClick = onEdit) { Text(stringResource(R.string.QuickSend__edit)) }
      TextButton(onClick = onSendToList) { Text(stringResource(R.string.QuickSend__send_to_list)) }
      TextButton(onClick = onSendToChats) { Text(stringResource(R.string.QuickSend__pick_chats)) }
      TextButton(onClick = onDelete) { Text(stringResource(R.string.QuickSend__delete), color = MaterialTheme.colorScheme.error) }
    }
  }
}
