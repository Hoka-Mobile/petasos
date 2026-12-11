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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Puts one group or direct chat on the quick-send lists the user checks.
 */
class AddToQuickSendListActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val recipientId = RecipientId.from(intent.getLongExtra(EXTRA_RECIPIENT_ID, -1L))
    setContent {
      SignalTheme {
        AddToListScreen(
          recipientId = recipientId,
          onBack = { finish() },
          onCreateLists = { startActivity(QuickSendListsActivity.intent(this)) },
          onSaved = {
            Toast.makeText(this, R.string.QuickSend__saved_list, Toast.LENGTH_SHORT).show()
            finish()
          }
        )
      }
    }
  }

  companion object {
    private const val EXTRA_RECIPIENT_ID = "quick_send_recipient_id"

    fun intent(context: Context, recipientId: RecipientId): Intent {
      return Intent(context, AddToQuickSendListActivity::class.java)
        .putExtra(EXTRA_RECIPIENT_ID, recipientId.toLong())
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToListScreen(
  recipientId: RecipientId,
  onBack: () -> Unit,
  onCreateLists: () -> Unit,
  onSaved: () -> Unit
) {
  val context = LocalContext.current
  var generation by remember { mutableIntStateOf(0) }
  var query by remember { mutableStateOf("") }
  val recipient = remember(recipientId) { Recipient.resolved(recipientId) }
  val lists = remember(generation) { SignalDatabase.quickSends.lists() }
  val membership = remember(generation) { SignalDatabase.quickSends.listsContaining(recipientId) }
  var chosen by remember(membership) { mutableStateOf(membership) }
  val visible = lists.filter { it.name.contains(query, ignoreCase = true) }
  val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.QuickSend__add_to_list),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.QuickSend__back))
          }
        },
        actions = {
          TextButton(onClick = {
            lists.forEach { list ->
              val want = list.id in chosen
              val had = list.id in membership
              if (want != had) {
                SignalDatabase.quickSends.setMember(list.id, recipientId, include = want)
              }
            }
            onSaved()
          }) { Text(stringResource(R.string.QuickSend__save)) }
        }
      )
    }
  ) { padding ->
    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
      item {
        Text(
          text = recipient.getDisplayName(context),
          color = MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
        )
        Text(
          text = stringResource(R.string.QuickSend__add_to_list_help),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )
      }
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
          TextButton(onClick = onCreateLists, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.QuickSend__new_list))
          }
        }
      }
      items(visible, key = { it.id }) { list ->
        val checked = list.id in chosen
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
          modifier = Modifier.clickable {
            chosen = if (checked) chosen - list.id else chosen + list.id
          }
        )
      }
    }
  }
}
