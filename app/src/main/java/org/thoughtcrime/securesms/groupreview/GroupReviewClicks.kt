/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.content.ContextWrapper
import android.text.Spannable
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import androidx.fragment.app.FragmentActivity
import org.signal.core.models.ServiceId.ACI
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.ui.bottomsheet.RecipientBottomSheetDialogFragment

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

  private fun android.content.Context.findFragmentActivity(): FragmentActivity? {
    var current = this
    while (current is ContextWrapper) {
      if (current is FragmentActivity) return current
      current = current.baseContext
    }
    return null
  }

  private class NameSpan(private val aci: String) : ClickableSpan() {
    override fun onClick(widget: View) {
      val parsed = ACI.parseOrNull(aci) ?: return
      val activity = widget.context.findFragmentActivity() ?: return
      val recipient = Recipient.externalPush(parsed)
      RecipientBottomSheetDialogFragment.show(activity.supportFragmentManager, recipient.id, null)
    }

    override fun updateDrawState(ds: TextPaint) {
      ds.isUnderlineText = true
    }
  }
}
