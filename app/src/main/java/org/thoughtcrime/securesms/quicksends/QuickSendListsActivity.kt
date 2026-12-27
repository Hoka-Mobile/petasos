/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.Rows
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.core.ui.compose.SignalIcons
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Create, rename, and fill quick-send lists from chat settings.
 */
class QuickSendListsActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    setContent {
      SignalTheme {
        QuickSendListsScreen(onBack = { finish() })
      }
    }
  }

  companion object {
    fun intent(context: Context): Intent = Intent(context, QuickSendListsActivity::class.java)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickSendListsScreen(onBack: () -> Unit, initialListId: Long? = null) {
  val context = LocalContext.current
  var generation by remember { mutableIntStateOf(0) }
  var openListId by remember { mutableStateOf(initialListId) }
  var naming by remember { mutableStateOf(false) }
  var draftName by remember { mutableStateOf("") }
  val lists = remember(generation) { SignalDatabase.quickSends.lists() }
  val openId = openListId

  if (openId == null) {
    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text(stringResource(R.string.QuickSend__lists_title), color = MaterialTheme.colorScheme.onSurface) },
          navigationIcon = {
            IconButton(onClick = onBack) {
              Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
            }
          },
          actions = {
            TextButton(onClick = {
              draftName = ""
              naming = true
            }) {
              Icon(
                imageVector = SignalIcons.Plus.imageVector,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
              )
              Text(
                text = stringResource(R.string.QuickSend__new_list),
                modifier = Modifier.padding(start = 4.dp)
              )
            }
          }
        )
      }
    ) { padding ->
      if (lists.isEmpty()) {
        Text(
          text = stringResource(R.string.QuickSend__lists_empty),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(padding).padding(24.dp)
        )
      } else {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
          items(lists, key = { it.id }) { list ->
            Rows.TextRow(
              text = list.name,
              label = stringResource(R.string.QuickSend__chat_count, list.chatCount),
              onClick = { openListId = list.id }
            )
          }
        }
      }
    }
  } else {
    ListMembersScreen(
      listId = openId,
      generation = generation,
      onBack = {
        if (initialListId != null) onBack() else openListId = null
      },
      onChanged = { generation += 1 }
    )
  }

  if (naming) {
    AlertDialog(
      onDismissRequest = { naming = false },
      title = { Text(stringResource(R.string.QuickSend__name_list), color = MaterialTheme.colorScheme.onSurface) },
      text = {
        OutlinedTextField(
          value = draftName,
          onValueChange = { draftName = it },
          singleLine = true,
          label = { Text(stringResource(R.string.QuickSend__list_name)) }
        )
      },
      confirmButton = {
        TextButton(
          enabled = draftName.isNotBlank(),
          onClick = {
            val id = SignalDatabase.quickSends.createList(draftName.trim())
            naming = false
            generation += 1
            openListId = id
          }
        ) { Text(stringResource(R.string.QuickSend__create)) }
      },
      dismissButton = {
        TextButton(onClick = { naming = false }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListMembersScreen(
  listId: Long,
  generation: Int,
  onBack: () -> Unit,
  onChanged: () -> Unit
) {
  val context = LocalContext.current
  val table = SignalDatabase.quickSends
  val summary = remember(listId, generation) { table.lists().firstOrNull { it.id == listId } }
  val savedMembers = remember(listId, generation) { table.members(listId).toSet() }
  var selected by remember(listId, generation) { mutableStateOf(savedMembers) }
  var query by remember { mutableStateOf("") }
  var editing by remember { mutableStateOf(false) }
  var renameOpen by remember { mutableStateOf(false) }
  var deleteOpen by remember { mutableStateOf(false) }
  var discardOpen by remember { mutableStateOf(false) }
  var draftName by remember(summary?.name) { mutableStateOf(summary?.name.orEmpty()) }
  val snackbar = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val chats = remember(listId, generation) {
    val known = (table.members(listId) + table.conversationChats()).distinct()
    known.map { Recipient.resolved(it) }.filter { QuickSendSender.isListChat(it) }
  }
  val shown = if (editing) {
    chats.filter { it.getDisplayName(context).contains(query, ignoreCase = true) }
  } else {
    chats.filter { it.id in savedMembers }
  }
  val dirty = editing && (draftName.trim() != summary?.name.orEmpty() || selected != savedMembers)
  val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

  fun leave() {
    when {
      dirty -> discardOpen = true
      editing -> editing = false
      else -> onBack()
    }
  }

  BackHandler(onBack = { leave() })

  Scaffold(
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (editing) draftName else summary?.name ?: stringResource(R.string.QuickSend__lists_title),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
          )
        },
        navigationIcon = {
          IconButton(onClick = { leave() }) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        },
        actions = {
          if (editing) {
            TextButton(onClick = { renameOpen = true }) { Text(stringResource(R.string.QuickSend__rename)) }
            TextButton(onClick = { deleteOpen = true }) { Text(stringResource(R.string.QuickSend__delete), color = MaterialTheme.colorScheme.error) }
            TextButton(
              enabled = draftName.isNotBlank(),
              onClick = {
                table.renameList(listId, draftName.trim())
                table.setMembers(listId, selected)
                editing = false
                onChanged()
                scope.launch { snackbar.showSnackbar(context.getString(R.string.QuickSend__saved_list)) }
              }
            ) { Text(stringResource(R.string.QuickSend__save)) }
          } else {
            TextButton(onClick = { editing = true }) { Text(stringResource(R.string.QuickSend__edit)) }
          }
        }
      )
    }
  ) { padding ->
    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
      item {
        Text(
          text = stringResource(if (editing) R.string.QuickSend__members_help else R.string.QuickSend__members_view),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
      }
      if (editing) {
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
      }
      if (shown.isEmpty()) {
        item {
          Text(
            text = stringResource(R.string.QuickSend__no_chats_on_list),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp)
          )
        }
      }
      items(shown, key = { it.id.toLong() }) { recipient ->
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
          trailingContent = if (editing) {
            { Checkbox(checked = checked, onCheckedChange = null) }
          } else {
            null
          },
          colors = colors,
          modifier = if (editing) {
            Modifier.clickable {
              selected = if (checked) selected - recipient.id else selected + recipient.id
            }
          } else {
            Modifier
          }
        )
      }
    }
  }

  if (renameOpen) {
    AlertDialog(
      onDismissRequest = { renameOpen = false },
      title = { Text(stringResource(R.string.QuickSend__rename), color = MaterialTheme.colorScheme.onSurface) },
      text = {
        OutlinedTextField(value = draftName, onValueChange = { draftName = it }, singleLine = true)
      },
      confirmButton = {
        TextButton(
          enabled = draftName.isNotBlank(),
          onClick = { renameOpen = false }
        ) { Text(stringResource(R.string.QuickSend__done)) }
      },
      dismissButton = {
        TextButton(onClick = { renameOpen = false }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }

  if (deleteOpen) {
    AlertDialog(
      onDismissRequest = { deleteOpen = false },
      title = { Text(stringResource(R.string.QuickSend__delete_list_question), color = MaterialTheme.colorScheme.onSurface) },
      confirmButton = {
        TextButton(onClick = {
          table.deleteList(listId)
          deleteOpen = false
          onChanged()
          onBack()
        }) { Text(stringResource(R.string.QuickSend__delete), color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = {
        TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }

  if (discardOpen) {
    AlertDialog(
      onDismissRequest = { discardOpen = false },
      title = { Text(stringResource(R.string.QuickSend__discard_changes), color = MaterialTheme.colorScheme.onSurface) },
      confirmButton = {
        TextButton(onClick = {
          discardOpen = false
          editing = false
          onBack()
        }) { Text(stringResource(R.string.QuickSend__discard)) }
      },
      dismissButton = {
        TextButton(onClick = { discardOpen = false }) { Text(stringResource(R.string.QuickSend__cancel)) }
      }
    )
  }
}
