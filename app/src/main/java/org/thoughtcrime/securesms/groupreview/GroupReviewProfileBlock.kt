/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.Texts
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.PetasosGroupReviewTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Reviews for one person, shown on their profile above Groups in common.
 */
@Composable
fun GroupReviewProfileBlock(aci: String?) {
  if (aci.isNullOrBlank() || LocalInspectionMode.current) {
    return
  }
  val context = LocalContext.current
  val reviews = remember(aci) {
    try {
      SignalDatabase.groupReviews.forTarget(aci)
    } catch (_: Exception) {
      emptyList()
    }
  }
  if (reviews.isEmpty()) {
    return
  }

  Texts.SectionHeader(text = stringResource(R.string.GroupReview__reviews))
  reviews.forEach { review ->
    ReviewLine(review)
  }
}

@Composable
private fun ReviewLine(review: PetasosGroupReviewTable.Review) {
  val context = LocalContext.current
  val sender = remember(review.senderId) {
    Recipient.resolved(RecipientId.from(review.senderId)).getShortDisplayName(context)
  }
  val group = remember(review.groupRecipientId) {
    Recipient.resolved(RecipientId.from(review.groupRecipientId)).getShortDisplayName(context)
  }
  val whenText = remember(review.sentAt) {
    DateUtils.getRelativeTimeSpanString(
      review.sentAt,
      System.currentTimeMillis(),
      DateUtils.MINUTE_IN_MILLIS,
      DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()
  }
  val mark = if (review.polarity > 0) {
    stringResource(R.string.GroupReview__positive)
  } else {
    stringResource(R.string.GroupReview__negative)
  }
  val tint = if (review.polarity > 0) Color(0x1A2E7D32) else Color(0x1AC62828)
  Text(
    text = stringResource(R.string.GroupReview__profile_line, mark, review.body, sender, group, whenText),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier
      .fillMaxWidth()
      .background(tint)
      .padding(horizontal = 24.dp, vertical = 10.dp)
  )
}
