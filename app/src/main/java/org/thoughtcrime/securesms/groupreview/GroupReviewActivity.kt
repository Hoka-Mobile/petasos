/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.SignalIcons
import org.signal.core.ui.compose.theme.SignalTheme
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.PetasosGroupReviewTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient
import java.util.Locale

/**
 * Reviews this phone has collected for one person, from group chats.
 */
class GroupReviewActivity : PassphraseRequiredActivity() {

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    val aci = intent.getStringExtra(EXTRA_ACI).orEmpty()
    setContent {
      SignalTheme(useDynamicColors = true) {
        ReviewScreen(aci = aci, onBack = { finish() })
      }
    }
  }

  companion object {
    private const val EXTRA_ACI = "target_aci"

    fun intent(context: Context, aci: String): Intent {
      return Intent(context, GroupReviewActivity::class.java).putExtra(EXTRA_ACI, aci)
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewScreen(aci: String, onBack: () -> Unit) {
  val reviews = remember(aci) { SignalDatabase.groupReviews.forTarget(aci) }
  val name = stringResource(R.string.GroupReview__reviews)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(name, color = MaterialTheme.colorScheme.onSurface) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(imageVector = SignalIcons.ArrowStart.imageVector, contentDescription = stringResource(R.string.GroupReview__back))
          }
        }
      )
    }
  ) { padding ->
    if (reviews.isEmpty()) {
      Text(
        text = stringResource(R.string.GroupReview__empty),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(padding).padding(24.dp)
      )
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
        items(reviews, key = { it.sentAt.toString() + it.senderId + it.body.hashCode() }) { review ->
          ReviewRow(review)
        }
      }
    }
  }
}

@Composable
private fun ReviewRow(review: PetasosGroupReviewTable.Review) {
  val context = LocalContext.current
  val sender = remember(review.senderId) { Recipient.resolved(RecipientId.from(review.senderId)).getDisplayName(context) }
  val group = remember(review.groupRecipientId) { Recipient.resolved(RecipientId.from(review.groupRecipientId)).getDisplayName(context) }
  val whenText = remember(review.sentAt) {
    DateUtils.getRelativeTimeSpanString(review.sentAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
  }
  val mark = if (review.polarity > 0) stringResource(R.string.GroupReview__positive) else stringResource(R.string.GroupReview__negative)
  Column {
    ListItem(
      headlineContent = { Text(review.body, color = MaterialTheme.colorScheme.onSurface) },
      supportingContent = {
        Text(
          text = stringResource(R.string.GroupReview__row, mark, sender, group, whenText),
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
    )
  }
}
