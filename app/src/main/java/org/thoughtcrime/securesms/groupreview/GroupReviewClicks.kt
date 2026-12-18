/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.text.Spannable
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import org.thoughtcrime.securesms.database.model.MessageRecord

/** Makes the tagged name in a review tappable. The characters stay the display name. */
object GroupReviewClicks {

  @JvmStatic
  fun apply(body: Spannable, record: MessageRecord) {
    val ranges = record.messageRanges?.ranges.orEmpty().filter { !it.petasosReviewAci.isNullOrBlank() }
    if (ranges.size != 1) return
    val range = ranges[0]
    val start = range.start
    val end = start + range.length
    val aci = range.petasosReviewAci ?: return
    if (start < 0 || end > body.length || end <= start) return
    body.setSpan(NameSpan(aci), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
  }

  private class NameSpan(private val aci: String) : ClickableSpan() {
    override fun onClick(widget: View) {
      widget.context.startActivity(GroupReviewActivity.intent(widget.context, aci))
    }

    override fun updateDrawState(ds: TextPaint) {
      ds.isUnderlineText = true
    }
  }
}
