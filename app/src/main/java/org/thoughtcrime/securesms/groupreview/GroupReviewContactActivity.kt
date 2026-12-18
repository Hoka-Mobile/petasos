/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Contacts the sender can tag on a group review, including people who are not in the group.
 */
class GroupReviewContactActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val people = mutableListOf<Recipient>()
    SignalDatabase.recipients.getSignalContacts(RecipientTable.IncludeSelfMode.Exclude).use { cursor ->
      val idColumn = cursor.getColumnIndexOrThrow(RecipientTable.ID)
      while (cursor.moveToNext()) {
        val recipient = Recipient.resolved(RecipientId.from(cursor.getLong(idColumn)))
        if (recipient.aci.isPresent) {
          people += recipient
        }
      }
    }
    setContent {
      SignalTheme(useDynamicColors = true) {
        PickerScreen(
          people = people,
          onBack = { finish() },
          onPick = { recipient ->
            setResult(RESULT_OK, Intent().putExtra(EXTRA_RECIPIENT_ID, recipient.id.toLong()))
            finish()
          }
        )
      }
    }
  }

  companion object {
    const val EXTRA_RECIPIENT_ID = "review_recipient_id"

    fun intent(context: Context): Intent = Intent(context, GroupReviewContactActivity::class.java)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerScreen(
  people: List<Recipient>,
  onBack: () -> Unit,
  onPick: (Recipient) -> Unit
) {
  val context = LocalContext.current
  var query by remember { mutableStateOf("") }
  val shown = remember(query, people) {
    people.filter { it.getDisplayName(context).contains(query, ignoreCase = true) }
  }
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.GroupReview__pick_title), color = MaterialTheme.colorScheme.onSurface) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.GroupReview__back))
          }
        }
      )
    }
  ) { padding ->
    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
      item {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          singleLine = true,
          label = { Text(stringResource(R.string.GroupReview__search)) }
        )
      }
      items(shown, key = { it.id.toLong() }) { recipient ->
        ListItem(
          headlineContent = { Text(recipient.getDisplayName(context), color = MaterialTheme.colorScheme.onSurface) },
          leadingContent = {
            AvatarImage(recipient = recipient, modifier = Modifier.size(40.dp), contentDescription = null)
          },
          modifier = Modifier.clickable { onPick(recipient) }
        )
      }
    }
  }
}
