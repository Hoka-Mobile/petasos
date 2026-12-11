/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.GroupTable
import org.thoughtcrime.securesms.database.IdentityTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.identity.IdentityRecordList
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * The same identity acceptance the safety-number sheet performs after "send anyway".
 * Call this only after the user has confirmed a quick-send. Ordinary sends and hand-picked
 * template sends do not call it; those still show the sheet.
 */
internal object QuickSendIdentityApproval {

  fun peopleOnChats(chatIds: Collection<RecipientId>): List<RecipientId> {
    val people = LinkedHashSet<RecipientId>()
    for (chatId in chatIds) {
      val recipient = Recipient.resolved(chatId)
      if (recipient.isPushGroup) {
        val members = SignalDatabase.groups.getGroupMembers(
          recipient.requireGroupId(),
          GroupTable.MemberSet.FULL_MEMBERS_EXCLUDING_SELF
        )
        members.forEach { people += it.id }
      } else if (recipient.isIndividual && !recipient.isSelf) {
        people += chatId
      }
    }
    return people.toList()
  }

  fun untrustedPeople(chatIds: Collection<RecipientId>): List<RecipientId> {
    val identities = AppDependencies.protocolStore.aci().identities()
    val now = System.currentTimeMillis()
    return peopleOnChats(chatIds).filter { personId ->
      val record = identities.getIdentityRecord(personId).orElse(null) ?: return@filter false
      if (record.firstUse) {
        return@filter false
      }
      val recent = !record.nonblockingApproval && now - record.timestamp < IdentityRecordList.DEFAULT_UNTRUSTED_WINDOW
      record.verifiedStatus == IdentityTable.VerifiedStatus.UNVERIFIED || recent
    }
  }

  fun approve(chatIds: Collection<RecipientId>) {
    val identities = AppDependencies.protocolStore.aci().identities()
    for (personId in peopleOnChats(chatIds)) {
      val record = identities.getIdentityRecord(personId).orElse(null) ?: continue
      if (record.verifiedStatus == IdentityTable.VerifiedStatus.UNVERIFIED) {
        identities.setVerified(personId, record.identityKey, IdentityTable.VerifiedStatus.DEFAULT)
      }
      if (!record.nonblockingApproval) {
        identities.setApproval(personId, true)
      }
    }
  }
}
