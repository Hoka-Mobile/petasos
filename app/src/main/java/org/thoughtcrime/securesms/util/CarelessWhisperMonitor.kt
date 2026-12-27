/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.notifications.CarelessWhisperNotifier
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * Detects Careless Whisper-style (arXiv:2411.11194) silent delivery-receipt probes and notifies
 * the user.
 *
 * Every candidate event is appended to the SQLCipher-only
 * [org.thoughtcrime.securesms.database.CarelessWhisperProbeTable]; the rules live in
 * [CarelessWhisperDetector]. This object is only Android glue.
 *
 * Privacy: never log recipient ids, thread ids or names from here.
 */
object CarelessWhisperMonitor {
  private val TAG = Log.tag(CarelessWhisperMonitor::class.java)

  private val detector: CarelessWhisperDetector by lazy {
    CarelessWhisperDetector(SignalDatabase.carelessWhisperProbes, System::currentTimeMillis)
  }

  /**
   * A reaction arrived (add or remove).
   *
   * @param outcome what happened to it; a [CarelessWhisperTargetOutcome.MISSING] target is only
   * stealthy when [CarelessWhisperClassifier.isMissingTargetStealthy] holds, otherwise it is pending.
   * @param receiptSent whether a client delivery receipt was actually enqueued for this envelope.
   * @param sentTimestamp sender-controlled timestamp retained for event history.
   * @param envelopeId server-assigned envelope id used to collapse true redeliveries.
   */
  @JvmStatic
  fun onReaction(
    sender: Recipient,
    threadRecipient: Recipient,
    isRemove: Boolean,
    targetIsSender: Boolean,
    outcome: CarelessWhisperTargetOutcome,
    targetSentTimestamp: Long,
    serverTimestamp: Long?,
    receiptSent: Boolean,
    sentTimestamp: Long?,
    envelopeId: String? = null
  ) {
    val missingStealthy = outcome == CarelessWhisperTargetOutcome.MISSING && missingTargetIsStealthy(sender, threadRecipient, targetSentTimestamp, serverTimestamp)
    record(sender, threadRecipient, CarelessWhisperClassifier.classifyReaction(isRemove, targetIsSender, outcome, missingStealthy), receiptSent, sentTimestamp, envelopeId)
  }

  /** A remote delete arrived. [applied] is whether a visible message was removed by it. */
  @JvmStatic
  fun onRemoteDelete(
    sender: Recipient,
    threadRecipient: Recipient,
    targetExists: Boolean,
    applied: Boolean,
    targetWasAlreadyDeleted: Boolean,
    targetSentTimestamp: Long,
    serverTimestamp: Long?,
    receiptSent: Boolean,
    sentTimestamp: Long?,
    envelopeId: String? = null
  ) {
    val missingStealthy = !targetExists && missingTargetIsStealthy(sender, threadRecipient, targetSentTimestamp, serverTimestamp)
    record(sender, threadRecipient, CarelessWhisperClassifier.classifyDelete(targetExists, applied, targetWasAlreadyDeleted, missingStealthy), receiptSent, sentTimestamp, envelopeId)
  }

  /**
   * An edit arrived. Applied edits (typo fixes) are recorded but never count toward any alert;
   * rejected edits (out of window, wrong author/thread/target) are silent and do. A missing target
   * is pending unless it meets the stealthy condition. Edits never emit a client delivery receipt
   * in this fork, so receiptSent is always false.
   */
  @JvmStatic
  fun onEdit(
    sender: Recipient,
    threadRecipient: Recipient,
    targetExists: Boolean,
    applied: Boolean,
    targetSentTimestamp: Long,
    serverTimestamp: Long?,
    sentTimestamp: Long?,
    envelopeId: String? = null
  ) {
    val missingStealthy = !targetExists && missingTargetIsStealthy(sender, threadRecipient, targetSentTimestamp, serverTimestamp)
    record(sender, threadRecipient, CarelessWhisperClassifier.classifyEdit(targetExists, applied, missingStealthy), receiptSent = false, sentTimestamp = sentTimestamp, envelopeId = envelopeId)
  }

  private fun missingTargetIsStealthy(sender: Recipient, threadRecipient: Recipient, targetSentTimestamp: Long, serverTimestamp: Long?): Boolean {
    val isDirectStranger = !threadRecipient.isGroup &&
      !sender.isSelf &&
      !sender.isReleaseNotes &&
      !sender.isSystemContact &&
      !sender.isProfileSharing
    return CarelessWhisperClassifier.isMissingTargetStealthy(
      targetSentTimestamp = targetSentTimestamp,
      serverTimestamp = serverTimestamp,
      receiveWindowMs = MessageConstraintsUtil.receiveThresholdMs,
      isDirectStranger = isDirectStranger
    )
  }

  /**
   * Recording and detection always run (except for self / release notes). The
   * "Notify on timing probes" setting only controls the system notification; history and the
   * in-app banner on the Privacy screen are kept either way.
   */
  private fun shouldMonitor(sender: Recipient): Boolean {
    if (!SignalStore.isInitialized) {
      return false
    }
    return !sender.isSelf && !sender.isReleaseNotes
  }

  private fun record(sender: Recipient, threadRecipient: Recipient, kind: CarelessWhisperProbeKind, receiptSent: Boolean, sentTimestamp: Long?, envelopeId: String?) {
    if (!shouldMonitor(sender)) {
      return
    }

    val isGroup = threadRecipient.isGroup
    val alert = try {
      val threadId = SignalDatabase.threads.getThreadIdIfExistsFor(threadRecipient.id).takeIf { it > 0 }
      detector.record(sender.id.toLong(), threadId, isGroup, kind, receiptSent, sentTimestamp, envelopeId)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to record probe event", e)
      return
    }

    if (alert == CarelessWhisperAlert.NONE) {
      return
    }

    // No recipient id, thread id or name in logs.
    Log.w(TAG, "Possible Careless Whisper probing detected (rule: $alert, group: $isGroup)")
    val posted = CarelessWhisperNotifier.notify(AppDependencies.application, sender, alert, isGroup)
    if (!posted) {
      Log.i(TAG, "Probe notifications or system notifications are off; alert is shown on the Privacy screen instead.")
    }
  }
}
