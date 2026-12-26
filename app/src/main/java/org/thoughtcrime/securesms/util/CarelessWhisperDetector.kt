/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * PETASOS: Inbound events that can carry a silent delivery receipt in the Careless Whisper
 * attack (Gegenhuber et al., arXiv:2411.11194). [id] is persisted: never reorder or reuse.
 *
 * [burstWeight] is how much one event counts toward the 5-in-20s burst rule (unchanged from the
 * original detector, except that applied edits no longer count, so typo fixes cannot alert).
 *
 * [isStealthy] marks the vectors the paper identifies as invisible to the victim. Only these
 * count toward the slower-window rule. Normal reactions, applied deletes and applied edits are
 * recorded for history but never drive the slow rule.
 *
 * Typing indicators are not part of this attack and are never recorded.
 */
enum class CarelessWhisperProbeKind(val id: Int, val burstWeight: Int, val isStealthy: Boolean) {
  /** Reaction (add or remove) targeting the sender's own message: the paper's classic probe. */
  SELF_REACTION(1, 2, true),

  /** Reaction to someone else's existing message. Normal in busy groups; history + burst only. */
  REACTION_OTHER(2, 1, false),

  /** Reaction removal on someone else's existing message (the paper's ideal covert vector). */
  REACTION_REMOVE(3, 1, true),

  /**
   * Reaction that could not be applied and cannot be ordinary out-of-order delivery: the target
   * exists but the reaction was rejected (target already deleted, sender not in the thread), or
   * the target is missing and [CarelessWhisperClassifier.isMissingTargetStealthy] holds.
   */
  REACTION_MISSING_TARGET(4, 1, true),

  /** Remote delete that removed a visible message. History + burst only. */
  DELETE_APPLIED(5, 1, false),

  /**
   * Remote delete that did nothing visible and is not out-of-order delivery: repeat delete,
   * out of window / wrong author, or a missing target that meets the stealthy condition.
   */
  DELETE_REJECTED(6, 1, true),

  /** Edit that was applied (visible text change, e.g. a typo fix). Recorded, never alerts. */
  EDIT_APPLIED(7, 0, false),

  /** Edit we rejected (out of window, wrong author/thread/target), or a missing target meeting the stealthy condition. */
  EDIT_REJECTED(8, 1, true),

  /** Malformed reaction (unknown target author ACI, or not an emoji). Recorded for history only: burst weight 0, never stealthy. */
  REACTION_INVALID(9, 0, false),

  /**
   * Reaction whose target is not in the database yet and may simply arrive later (ordinary
   * out-of-order delivery). Recorded for history only: burst weight 0, not stealthy. If the target later arrives, the early-cache
   * replay of the same envelope is a zero-weight duplicate and this row is not upgraded.
   */
  REACTION_PENDING(10, 0, false),

  /** Remote delete whose target is not in the database yet (see [REACTION_PENDING]). */
  DELETE_PENDING(11, 0, false),

  /** Edit whose target is not in the database yet (see [REACTION_PENDING]). */
  EDIT_PENDING(12, 0, false);

  companion object {
    @JvmStatic
    fun fromId(id: Int): CarelessWhisperProbeKind? = entries.firstOrNull { it.id == id }

    @JvmStatic
    val STEALTHY_IDS: List<Int> = entries.filter { it.isStealthy }.map { it.id }
  }
}

/** Which rule (if any) fired for an event. [id] is persisted. */
enum class CarelessWhisperAlert(val id: Int) {
  NONE(0),
  BURST(1),
  SLOW(2);

  companion object {
    @JvmStatic
    fun fromId(id: Int): CarelessWhisperAlert = entries.firstOrNull { it.id == id } ?: NONE
  }
}

/** What happened to a reaction, decided without changing how it was handled or whether a receipt is sent. */
enum class CarelessWhisperTargetOutcome {
  /** Applied to an existing local message. */
  APPLIED,

  /** Target exists locally but the event was rejected (deleted target, out of window, wrong author/thread). */
  REJECTED,

  /** Target is not in the local database. Pending unless [CarelessWhisperClassifier.isMissingTargetStealthy]. */
  MISSING,

  /** Malformed: unknown target author ACI or a non-emoji reaction. Never stealthy. */
  INVALID
}

/**
 * Pure classification of an inbound event into a [CarelessWhisperProbeKind]. No Android, no I/O.
 */
object CarelessWhisperClassifier {

  /**
   * Out-of-order delivery is normally seconds to minutes; queued delivery after being offline
   * preserves order. A target older than this (or the protocol receive window, if larger) that we
   * still do not have will not arrive in a way that makes the event visible.
   */
  @JvmField val MISSING_TARGET_MIN_AGE_MS: Long = 48.hours.inWholeMilliseconds

  /** A target timestamp this far ahead of the server time cannot belong to a real earlier message. */
  @JvmField val MISSING_TARGET_FUTURE_SKEW_MS: Long = 24.hours.inWholeMilliseconds

  /**
   * True only when a missing target cannot be ordinary out-of-order delivery:
   *  - [isDirectStranger]: a 1:1 thread with someone who is not self, not a system contact and
   *    not profile-sharing (the paper's stranger probing non-existent ids); or
   *  - the target timestamp is more than [MISSING_TARGET_FUTURE_SKEW_MS] in the future of the
   *    envelope's server timestamp; or
   *  - the target is older than max([MISSING_TARGET_MIN_AGE_MS], [receiveWindowMs]) relative to
   *    the envelope's server timestamp (past the relevant window).
   *
   * With an unknown server timestamp only [isDirectStranger] can make it stealthy.
   */
  @JvmStatic
  fun isMissingTargetStealthy(targetSentTimestamp: Long, serverTimestamp: Long?, receiveWindowMs: Long, isDirectStranger: Boolean): Boolean {
    if (isDirectStranger) {
      return true
    }
    if (serverTimestamp == null || serverTimestamp <= 0) {
      return false
    }
    val window = maxOf(MISSING_TARGET_MIN_AGE_MS, receiveWindowMs)
    return targetSentTimestamp - serverTimestamp > MISSING_TARGET_FUTURE_SKEW_MS ||
      serverTimestamp - targetSentTimestamp > window
  }

  /**
   * @param targetIsSender true when the reaction's target author is the sender (self-reaction).
   * @param missingTargetIsStealthy result of [isMissingTargetStealthy]; only used for [CarelessWhisperTargetOutcome.MISSING].
   */
  @JvmStatic
  fun classifyReaction(isRemove: Boolean, targetIsSender: Boolean, outcome: CarelessWhisperTargetOutcome, missingTargetIsStealthy: Boolean): CarelessWhisperProbeKind {
    return when (outcome) {
      CarelessWhisperTargetOutcome.INVALID -> CarelessWhisperProbeKind.REACTION_INVALID
      CarelessWhisperTargetOutcome.MISSING -> when {
        !missingTargetIsStealthy -> CarelessWhisperProbeKind.REACTION_PENDING
        targetIsSender -> CarelessWhisperProbeKind.SELF_REACTION
        else -> CarelessWhisperProbeKind.REACTION_MISSING_TARGET
      }
      CarelessWhisperTargetOutcome.REJECTED -> if (targetIsSender) CarelessWhisperProbeKind.SELF_REACTION else CarelessWhisperProbeKind.REACTION_MISSING_TARGET
      CarelessWhisperTargetOutcome.APPLIED -> when {
        targetIsSender -> CarelessWhisperProbeKind.SELF_REACTION
        isRemove -> CarelessWhisperProbeKind.REACTION_REMOVE
        else -> CarelessWhisperProbeKind.REACTION_OTHER
      }
    }
  }

  /**
   * @param targetExists whether the target was in the local database before this envelope.
   * @param applied true when handleRemoteDelete marked a message deleted.
   * @param targetWasAlreadyDeleted true when the target was already remotely deleted (repeat delete).
   */
  @JvmStatic
  fun classifyDelete(targetExists: Boolean, applied: Boolean, targetWasAlreadyDeleted: Boolean, missingTargetIsStealthy: Boolean): CarelessWhisperProbeKind {
    return when {
      !targetExists -> if (missingTargetIsStealthy) CarelessWhisperProbeKind.DELETE_REJECTED else CarelessWhisperProbeKind.DELETE_PENDING
      applied && !targetWasAlreadyDeleted -> CarelessWhisperProbeKind.DELETE_APPLIED
      else -> CarelessWhisperProbeKind.DELETE_REJECTED
    }
  }

  /** Applied (visible) edits, typo fixes included, are never probes. */
  @JvmStatic
  fun classifyEdit(targetExists: Boolean, applied: Boolean, missingTargetIsStealthy: Boolean): CarelessWhisperProbeKind {
    return when {
      !targetExists -> if (missingTargetIsStealthy) CarelessWhisperProbeKind.EDIT_REJECTED else CarelessWhisperProbeKind.EDIT_PENDING
      applied -> CarelessWhisperProbeKind.EDIT_APPLIED
      else -> CarelessWhisperProbeKind.EDIT_REJECTED
    }
  }
}

/**
 * One append-only probe event. [senderId] is a RecipientId's long value and must never be logged.
 * [sentTimestamp] is the envelope's sender timestamp; it is not used for deduplication because
 * the sender controls it. [envelopeId] is the server-assigned identity used to recognise redelivery.
 */
data class CarelessWhisperProbeEvent(
  val senderId: Long,
  val threadId: Long?,
  val isGroup: Boolean,
  val kind: CarelessWhisperProbeKind,
  val weight: Int,
  val receiptSent: Boolean,
  val sentTimestamp: Long?,
  val envelopeId: String?,
  val timestamp: Long
) {
  override fun toString(): String = "CarelessWhisperProbeEvent(kind=$kind, weight=$weight, isGroup=$isGroup, receiptSent=$receiptSent)"
}

/**
 * Storage the detector needs. Production is the SQLCipher-backed
 * [org.thoughtcrime.securesms.database.CarelessWhisperProbeTable]; tests use an in-memory fake.
 */
interface CarelessWhisperProbeStore {
  /** Appends [event] and returns its row id. */
  fun insert(event: CarelessWhisperProbeEvent): Long

  /** True if an event from [senderId] with this server-assigned envelope id was already recorded. */
  fun hasEventWithEnvelopeId(senderId: Long, envelopeId: String): Boolean

  /** Sum of stored weights for [senderId] with timestamp >= [sinceMs]. */
  fun sumWeightSince(senderId: Long, sinceMs: Long): Int

  /** Number of non-duplicate stealthy events for [senderId] with timestamp >= [sinceMs]. */
  fun countStealthySince(senderId: Long, sinceMs: Long): Int

  /** Most recent time an [alert] was raised for [senderId], or null. Persisted, so cooldowns survive process death. */
  fun lastAlertAt(senderId: Long, alert: CarelessWhisperAlert): Long?

  /** Marks the row [rowId] as having raised [alert]. */
  fun markAlert(rowId: Long, alert: CarelessWhisperAlert)

  /** Deletes events older than [cutoffMs]. */
  fun deleteOlderThan(cutoffMs: Long)
}

/**
 * Careless Whisper probe detector over persisted events.
 *
 * Nothing is cleared after an alert: later probes keep being stored and counted; only the
 * notification is rate-limited (cooldowns are read back from the stored alert rows).
 *
 * 1. Burst (kept from the original detector): sum of [CarelessWhisperProbeKind.burstWeight]
 *    >= 5 within 20 s; self-reactions weigh 2. One burst alert per sender per 30 min.
 *    Catches the paper's 1 Hz / 2 s probing.
 *
 * 2. Slow (new): counts only stealthy kinds (self-reaction, reaction removal, missing-target
 *    reaction, rejected/repeat delete, rejected edit), one per event regardless of burst weight.
 *    Events whose target simply has not arrived yet (pending kinds) and malformed reactions are
 *    recorded but never count here.
 *    Alerts at >= 8 within 10 min or >= 20 within 24 h. One slow alert per sender per 6 h, and
 *    none while that sender's burst alert is cooling down. Catches 20 s / 60 s probing (which the
 *    5-in-20s rule misses) within about 3–8 minutes.
 *
 *    These numbers are ours, not the paper's. They are deliberately high: a person removing a
 *    reaction or deleting a message late does this a handful of times a day at most, and
 *    duplicate deliveries of the same envelope (same sender + server-assigned envelope id) count zero.
 */
class CarelessWhisperDetector(
  private val store: CarelessWhisperProbeStore,
  private val clock: () -> Long
) {
  companion object {
    @JvmField val BURST_WINDOW_MS: Long = 20.seconds.inWholeMilliseconds
    const val BURST_WEIGHT_THRESHOLD: Int = 5
    @JvmField val BURST_COOLDOWN_MS: Long = 30.minutes.inWholeMilliseconds

    @JvmField val SLOW_SHORT_WINDOW_MS: Long = 10.minutes.inWholeMilliseconds
    const val SLOW_SHORT_THRESHOLD: Int = 8
    @JvmField val SLOW_LONG_WINDOW_MS: Long = 24.hours.inWholeMilliseconds
    const val SLOW_LONG_THRESHOLD: Int = 20
    @JvmField val SLOW_COOLDOWN_MS: Long = 6.hours.inWholeMilliseconds

    @JvmField val RETENTION_MS: Long = 30.days.inWholeMilliseconds
    private val PRUNE_INTERVAL_MS: Long = 1.hours.inWholeMilliseconds
  }

  private var lastPruneAt: Long = 0L

  /** Persists the event and returns the alert to raise, if any. */
  @Synchronized
  fun record(
    senderId: Long,
    threadId: Long?,
    isGroup: Boolean,
    kind: CarelessWhisperProbeKind,
    receiptSent: Boolean,
    sentTimestamp: Long?,
    envelopeId: String? = null
  ): CarelessWhisperAlert {
    val now = clock()
    maybePrune(now)

    // The sender controls sentTimestamp; only the server-assigned envelope id can identify redelivery.
    val duplicate = envelopeId != null && store.hasEventWithEnvelopeId(senderId, envelopeId)
    val weight = if (duplicate) 0 else kind.burstWeight

    // Always persisted first (duplicates, pending, invalid and applied edits included) so history shows what we saw.
    val rowId = store.insert(CarelessWhisperProbeEvent(senderId, threadId, isGroup, kind, weight, receiptSent, sentTimestamp, envelopeId, now))

    if (duplicate || (weight <= 0 && !kind.isStealthy)) {
      return CarelessWhisperAlert.NONE
    }

    val alert = evaluate(senderId, now)
    if (alert != CarelessWhisperAlert.NONE) {
      store.markAlert(rowId, alert)
    }
    return alert
  }

  private fun evaluate(senderId: Long, now: Long): CarelessWhisperAlert {
    val lastBurst = store.lastAlertAt(senderId, CarelessWhisperAlert.BURST)
    val burstCoolingDown = lastBurst != null && now - lastBurst < BURST_COOLDOWN_MS

    if (burstCoolingDown) {
      return CarelessWhisperAlert.NONE
    }

    if (store.sumWeightSince(senderId, now - BURST_WINDOW_MS) >= BURST_WEIGHT_THRESHOLD) {
      return CarelessWhisperAlert.BURST
    }

    val slowShort = store.countStealthySince(senderId, now - SLOW_SHORT_WINDOW_MS)
    val slowLong = if (slowShort >= SLOW_SHORT_THRESHOLD) slowShort else store.countStealthySince(senderId, now - SLOW_LONG_WINDOW_MS)

    if (slowShort >= SLOW_SHORT_THRESHOLD || slowLong >= SLOW_LONG_THRESHOLD) {
      val lastSlow = store.lastAlertAt(senderId, CarelessWhisperAlert.SLOW)
      if (lastSlow == null || now - lastSlow >= SLOW_COOLDOWN_MS) {
        return CarelessWhisperAlert.SLOW
      }
    }

    return CarelessWhisperAlert.NONE
  }

  private fun maybePrune(now: Long) {
    if (now - lastPruneAt >= PRUNE_INTERVAL_MS) {
      lastPruneAt = now
      store.deleteOlderThan(now - RETENTION_MS)
    }
  }
}
