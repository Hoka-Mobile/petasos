/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.content.Context
import org.signal.core.models.recipients.RecipientId

/**
 * Location links stay ordinary links. In-app maps are not in this release.
 */
object JourneyLinkHandler {

  /**
   * @return true if the URL was handled here. Always false while maps are out of the release.
   */
  @JvmStatic
  @Suppress("UNUSED_PARAMETER")
  fun openIfJourneyLink(
    context: Context,
    url: String,
    recipientId: RecipientId?,
    threadId: Long
  ): Boolean {
    return false
  }
}
