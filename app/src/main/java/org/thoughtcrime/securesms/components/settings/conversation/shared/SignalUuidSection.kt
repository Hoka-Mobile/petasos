/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.conversation.shared

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import org.signal.core.ui.compose.Rows
import org.signal.core.util.orNull
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.settings.conversation.individual.IndividualSettingsEvent
import org.thoughtcrime.securesms.developer.SignalUuidRules
import org.thoughtcrime.securesms.recipients.Recipient
import org.signal.core.ui.R as CoreUiR

fun LazyListScope.signalUuidSection(
  recipient: Recipient,
  onEvent: (IndividualSettingsEvent) -> Unit
) {
  val aci = SignalUuidRules.copyableUuid(recipient.aci.orNull()?.toString())
  val pni = SignalUuidRules.copyableUuid(recipient.pni.orNull()?.toString())

  item {
    Rows.TextRow(
      text = stringResource(R.string.ConversationSettingsFragment__signal_uuid),
      label = aci ?: stringResource(R.string.HelpSettingsFragment__signal_uuid_unavailable),
      icon = painterResource(CoreUiR.drawable.symbol_copy_android_24),
      enabled = aci != null,
      onClick = { onEvent(IndividualSettingsEvent.CopyAciClicked) }
    )
  }

  item {
    Rows.TextRow(
      text = stringResource(R.string.ConversationSettingsFragment__pni),
      label = pni ?: stringResource(R.string.HelpSettingsFragment__signal_uuid_unavailable),
      icon = painterResource(CoreUiR.drawable.symbol_copy_android_24),
      enabled = pni != null,
      onClick = { onEvent(IndividualSettingsEvent.CopyPniClicked) }
    )
  }
}
