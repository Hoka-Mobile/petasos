/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.DELETE_APPLIED
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.DELETE_PENDING
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.DELETE_REJECTED
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.EDIT_APPLIED
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.EDIT_PENDING
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.EDIT_REJECTED
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.REACTION_INVALID
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.REACTION_MISSING_TARGET
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.REACTION_OTHER
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.REACTION_PENDING
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.REACTION_REMOVE
import org.thoughtcrime.securesms.util.CarelessWhisperProbeKind.SELF_REACTION
import org.thoughtcrime.securesms.util.CarelessWhisperTargetOutcome.APPLIED
import org.thoughtcrime.securesms.util.CarelessWhisperTargetOutcome.INVALID
import org.thoughtcrime.securesms.util.CarelessWhisperTargetOutcome.MISSING
import org.thoughtcrime.securesms.util.CarelessWhisperTargetOutcome.REJECTED

class CarelessWhisperDetectorTest {

  private class FakeStore : CarelessWhisperProbeStore {
    val rows = mutableListOf<Pair<Long, CarelessWhisperProbeEvent>>()
    val alerts = mutableMapOf<Long, CarelessWhisperAlert>()
    private var nextId = 1L

    override fun insert(event: CarelessWhisperProbeEvent): Long {
      val id = nextId++
      rows += id to event
      return id
    }

    override fun hasEventWithEnvelopeId(senderId: Long, envelopeId: String): Boolean =
      rows.any { it.second.senderId == senderId && it.second.envelopeId == envelopeId }

    override fun sumWeightSince(senderId: Long, sinceMs: Long): Int =
      rows.filter { it.second.senderId == senderId && it.second.timestamp >= sinceMs }.sumOf { it.second.weight }

    override fun countStealthySince(senderId: Long, sinceMs: Long): Int =
      rows.count { it.second.senderId == senderId && it.second.timestamp >= sinceMs && it.second.kind.isStealthy && it.second.weight > 0 }

    override fun lastAlertAt(senderId: Long, alert: CarelessWhisperAlert): Long? =
      rows.filter { it.second.senderId == senderId && alerts[it.first] == alert }.maxOfOrNull { it.second.timestamp }

    override fun markAlert(rowId: Long, alert: CarelessWhisperAlert) {
      alerts[rowId] = alert
    }

    override fun deleteOlderThan(cutoffMs: Long) {
      val removed = rows.filter { it.second.timestamp < cutoffMs }.map { it.first }.toSet()
      rows.removeAll { it.first in removed }
      removed.forEach { alerts.remove(it) }
    }
  }

  private lateinit var store: FakeStore
  private var now = 1_000_000_000L
  private lateinit var detector: CarelessWhisperDetector
  private var sent = 1L
  private var envelope = 1L

  private val alice = 10L
  private val bob = 11L

  @Before
  fun setUp() {
    store = FakeStore()
    now = 1_000_000_000L
    sent = 1L
    envelope = 1L
    detector = CarelessWhisperDetector(store) { now }
  }

  private fun record(
    sender: Long,
    kind: CarelessWhisperProbeKind,
    isGroup: Boolean = false,
    sentTimestamp: Long? = sent++,
    receiptSent: Boolean = false,
    envelopeId: String? = "envelope-${envelope++}"
  ): CarelessWhisperAlert {
    return detector.record(sender, threadId = null, isGroup = isGroup, kind = kind, receiptSent = receiptSent, sentTimestamp = sentTimestamp, envelopeId = envelopeId)
  }

  // ---- Classifier (pure) ----

  private val day = 24 * 60 * 60 * 1000L
  private val window = 2 * day

  @Test
  fun `self reaction is classic and stealthy when applied or rejected`() {
    assertEquals(SELF_REACTION, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = true, outcome = APPLIED, missingTargetIsStealthy = false))
    assertEquals(SELF_REACTION, CarelessWhisperClassifier.classifyReaction(isRemove = true, targetIsSender = true, outcome = APPLIED, missingTargetIsStealthy = false))
    assertEquals(SELF_REACTION, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = true, outcome = REJECTED, missingTargetIsStealthy = false))
    assertTrue(SELF_REACTION.isStealthy)
    assertEquals(2, SELF_REACTION.burstWeight)
  }

  @Test
  fun `reaction classification distinguishes removal, normal, rejected and invalid`() {
    assertEquals(REACTION_REMOVE, CarelessWhisperClassifier.classifyReaction(isRemove = true, targetIsSender = false, outcome = APPLIED, missingTargetIsStealthy = false))
    assertEquals(REACTION_OTHER, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = APPLIED, missingTargetIsStealthy = false))
    assertEquals(REACTION_MISSING_TARGET, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = REJECTED, missingTargetIsStealthy = false))
    assertFalse(REACTION_OTHER.isStealthy)
  }

  @Test
  fun `non-emoji or unknown-ACI reactions are never stealthy`() {
    assertEquals(REACTION_INVALID, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = INVALID, missingTargetIsStealthy = true))
    assertEquals(REACTION_INVALID, CarelessWhisperClassifier.classifyReaction(isRemove = true, targetIsSender = true, outcome = INVALID, missingTargetIsStealthy = true))
    assertFalse(REACTION_INVALID.isStealthy)
  }

  @Test
  fun `missing target is pending by default and stealthy only under the conservative condition`() {
    assertEquals(REACTION_PENDING, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = MISSING, missingTargetIsStealthy = false))
    assertEquals(REACTION_PENDING, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = true, outcome = MISSING, missingTargetIsStealthy = false))
    assertEquals(REACTION_MISSING_TARGET, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = MISSING, missingTargetIsStealthy = true))
    assertEquals(SELF_REACTION, CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = true, outcome = MISSING, missingTargetIsStealthy = true))
    assertFalse(REACTION_PENDING.isStealthy)
    assertFalse(DELETE_PENDING.isStealthy)
    assertFalse(EDIT_PENDING.isStealthy)
  }

  @Test
  fun `isMissingTargetStealthy conditions`() {
    val server = 100 * day
    // Recent target from a known contact or group: ordinary out-of-order delivery.
    assertFalse(CarelessWhisperClassifier.isMissingTargetStealthy(server - 5_000, server, window, isDirectStranger = false))
    assertFalse(CarelessWhisperClassifier.isMissingTargetStealthy(server - window + 1, server, window, isDirectStranger = false))
    // Past the window.
    assertTrue(CarelessWhisperClassifier.isMissingTargetStealthy(server - window - 1, server, window, isDirectStranger = false))
    // Protocol receive window larger than the floor is respected.
    assertFalse(CarelessWhisperClassifier.isMissingTargetStealthy(server - 3 * day, server, receiveWindowMs = 4 * day, isDirectStranger = false))
    // Far in the future.
    assertTrue(CarelessWhisperClassifier.isMissingTargetStealthy(server + 2 * day, server, window, isDirectStranger = false))
    assertFalse(CarelessWhisperClassifier.isMissingTargetStealthy(server + 60_000, server, window, isDirectStranger = false))
    // 1:1 stranger (not self, not a system contact, not profile-sharing).
    assertTrue(CarelessWhisperClassifier.isMissingTargetStealthy(server - 5_000, server, window, isDirectStranger = true))
    // Unknown server time: only the stranger condition applies.
    assertFalse(CarelessWhisperClassifier.isMissingTargetStealthy(0L, null, window, isDirectStranger = false))
  }

  @Test
  fun `delete classification`() {
    assertEquals(DELETE_APPLIED, CarelessWhisperClassifier.classifyDelete(targetExists = true, applied = true, targetWasAlreadyDeleted = false, missingTargetIsStealthy = false))
    assertEquals(DELETE_REJECTED, CarelessWhisperClassifier.classifyDelete(targetExists = true, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = false))
    assertEquals(DELETE_REJECTED, CarelessWhisperClassifier.classifyDelete(targetExists = true, applied = true, targetWasAlreadyDeleted = true, missingTargetIsStealthy = false))
    assertEquals(DELETE_PENDING, CarelessWhisperClassifier.classifyDelete(targetExists = false, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = false))
    assertEquals(DELETE_REJECTED, CarelessWhisperClassifier.classifyDelete(targetExists = false, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = true))
    assertFalse(DELETE_APPLIED.isStealthy)
    assertTrue(DELETE_REJECTED.isStealthy)
  }

  @Test
  fun `applied typo edits never count, rejected edits are stealthy, missing targets are pending`() {
    assertEquals(EDIT_APPLIED, CarelessWhisperClassifier.classifyEdit(targetExists = true, applied = true, missingTargetIsStealthy = false))
    assertEquals(EDIT_REJECTED, CarelessWhisperClassifier.classifyEdit(targetExists = true, applied = false, missingTargetIsStealthy = false))
    assertEquals(EDIT_PENDING, CarelessWhisperClassifier.classifyEdit(targetExists = false, applied = false, missingTargetIsStealthy = false))
    assertEquals(EDIT_REJECTED, CarelessWhisperClassifier.classifyEdit(targetExists = false, applied = false, missingTargetIsStealthy = true))
    assertEquals(0, EDIT_APPLIED.burstWeight)
    assertFalse(EDIT_APPLIED.isStealthy)
    assertTrue(EDIT_REJECTED.isStealthy)
  }

  // ---- Out-of-order delivery vs true missing ids ----

  @Test
  fun `(a) out-of-order reactions and deletes whose target arrives later never trip the slow rule`() {
    val server = now
    repeat(30) {
      val sentTs = sent++
      val envelopeId = "out-of-order-$it"
      // First pass: target not in the DB yet, recent, known contact -> pending.
      val stealthy = CarelessWhisperClassifier.isMissingTargetStealthy(server - 2_000, server, window, isDirectStranger = false)
      val firstKind = if (it % 2 == 0) {
        CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = MISSING, missingTargetIsStealthy = stealthy)
      } else {
        CarelessWhisperClassifier.classifyDelete(targetExists = false, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = stealthy)
      }
      assertFalse(firstKind.isStealthy)
      assertEquals(CarelessWhisperAlert.NONE, record(alice, firstKind, sentTimestamp = sentTs, envelopeId = envelopeId))

      // Target arrives; replaying the same envelope is a zero-weight duplicate.
      val replayKind = if (it % 2 == 0) REACTION_OTHER else DELETE_APPLIED
      assertEquals(CarelessWhisperAlert.NONE, record(alice, replayKind, sentTimestamp = sentTs, envelopeId = envelopeId))

      now += 60_000
    }

    assertEquals(0, store.countStealthySince(alice, 0))
    // The original pending rows are stored and not upgraded by the replay.
    assertEquals(30, store.rows.count { it.second.kind == REACTION_PENDING || it.second.kind == DELETE_PENDING })
    assertEquals(0, store.sumWeightSince(alice, 0))
    assertTrue(store.alerts.values.none { it == CarelessWhisperAlert.SLOW })
  }

  @Test
  fun `(b) true missing ids that meet the stealthy condition count and trip the slow rule`() {
    var last = CarelessWhisperAlert.NONE
    repeat(CarelessWhisperDetector.SLOW_SHORT_THRESHOLD) {
      // Stranger in a 1:1 reacting to ids that do not exist.
      val stealthy = CarelessWhisperClassifier.isMissingTargetStealthy(now - 1_000, now, window, isDirectStranger = true)
      val kind = CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = MISSING, missingTargetIsStealthy = stealthy)
      assertEquals(REACTION_MISSING_TARGET, kind)
      last = record(bob, kind)
      now += 60_000
    }
    assertEquals(CarelessWhisperDetector.SLOW_SHORT_THRESHOLD, store.countStealthySince(bob, 0))
    assertEquals(CarelessWhisperAlert.SLOW, last)
  }

  @Test
  fun `(b) known contact probing ids past the window counts as stealthy`() {
    val stealthy = CarelessWhisperClassifier.isMissingTargetStealthy(now - 3 * day, now, window, isDirectStranger = false)
    val kind = CarelessWhisperClassifier.classifyDelete(targetExists = false, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = stealthy)
    assertEquals(DELETE_REJECTED, kind)
    record(alice, kind)
    assertEquals(1, store.countStealthySince(alice, 0))
  }

  @Test
  fun `five out-of-order pending events from a known contact within 20s do not burst but are recorded`() {
    val kinds = listOf(REACTION_PENDING, DELETE_PENDING, EDIT_PENDING, REACTION_PENDING, DELETE_PENDING)
    kinds.forEach { expected ->
      val stealthy = CarelessWhisperClassifier.isMissingTargetStealthy(now - 2_000, now, window, isDirectStranger = false)
      assertFalse(stealthy)
      val kind = when (expected) {
        REACTION_PENDING -> CarelessWhisperClassifier.classifyReaction(isRemove = false, targetIsSender = false, outcome = MISSING, missingTargetIsStealthy = stealthy)
        DELETE_PENDING -> CarelessWhisperClassifier.classifyDelete(targetExists = false, applied = false, targetWasAlreadyDeleted = false, missingTargetIsStealthy = stealthy)
        else -> CarelessWhisperClassifier.classifyEdit(targetExists = false, applied = false, missingTargetIsStealthy = stealthy)
      }
      assertEquals(expected, kind)
      assertEquals(CarelessWhisperAlert.NONE, record(alice, kind))
      now += 3_000
    }
    assertEquals(5, store.rows.size)
    assertEquals(kinds, store.rows.map { it.second.kind })
    assertEquals(0, store.sumWeightSince(alice, 0))
    assertTrue(store.alerts.isEmpty())
  }

  @Test
  fun `pending and invalid kinds have zero burst weight`() {
    assertEquals(0, REACTION_INVALID.burstWeight)
    assertEquals(0, REACTION_PENDING.burstWeight)
    assertEquals(0, DELETE_PENDING.burstWeight)
    assertEquals(0, EDIT_PENDING.burstWeight)
  }

  @Test
  fun `thresholds stay conservative`() {
    assertEquals(5, CarelessWhisperDetector.BURST_WEIGHT_THRESHOLD)
    assertEquals(20_000L, CarelessWhisperDetector.BURST_WINDOW_MS)
    assertEquals(8, CarelessWhisperDetector.SLOW_SHORT_THRESHOLD)
    assertEquals(10 * 60_000L, CarelessWhisperDetector.SLOW_SHORT_WINDOW_MS)
    assertEquals(20, CarelessWhisperDetector.SLOW_LONG_THRESHOLD)
    assertEquals(day, CarelessWhisperDetector.SLOW_LONG_WINDOW_MS)
    assertEquals(6 * 60 * 60_000L, CarelessWhisperDetector.SLOW_COOLDOWN_MS)
  }

  @Test
  fun `kind ids are unique and stable`() {
    assertEquals(CarelessWhisperProbeKind.entries.size, CarelessWhisperProbeKind.entries.map { it.id }.toSet().size)
    CarelessWhisperProbeKind.entries.forEach { assertEquals(it, CarelessWhisperProbeKind.fromId(it.id)) }
  }

  // ---- Burst rule ----

  @Test
  fun `three classic self reactions within 20s raise a burst alert`() {
    assertEquals(CarelessWhisperAlert.NONE, record(alice, SELF_REACTION))
    now += 1_000
    assertEquals(CarelessWhisperAlert.NONE, record(alice, SELF_REACTION))
    now += 1_000
    assertEquals(CarelessWhisperAlert.BURST, record(alice, SELF_REACTION))
  }

  @Test
  fun `many applied typo edits never alert`() {
    repeat(50) {
      assertEquals(CarelessWhisperAlert.NONE, record(alice, EDIT_APPLIED))
      now += 500
    }
    assertEquals(50, store.rows.size)
  }

  @Test
  fun `burst cooldown suppresses repeat notifications but later probes are still stored`() {
    repeat(3) { record(alice, SELF_REACTION); now += 1_000 }
    val stored = store.rows.size
    repeat(10) {
      assertEquals(CarelessWhisperAlert.NONE, record(alice, SELF_REACTION))
      now += 1_000
    }
    assertEquals(stored + 10, store.rows.size)

    now += CarelessWhisperDetector.BURST_COOLDOWN_MS
    repeat(2) { record(alice, SELF_REACTION); now += 1_000 }
    assertEquals(CarelessWhisperAlert.BURST, record(alice, SELF_REACTION))
  }

  @Test
  fun `burst is per sender`() {
    record(alice, SELF_REACTION)
    record(bob, SELF_REACTION)
    record(alice, SELF_REACTION)
    assertEquals(CarelessWhisperAlert.NONE, record(bob, REACTION_OTHER))
  }

  // ---- Slow rule ----

  @Test
  fun `one self reaction per minute is missed by burst but caught by the 10 minute slow rule`() {
    val alerts = (1..CarelessWhisperDetector.SLOW_SHORT_THRESHOLD).map {
      val alert = record(alice, SELF_REACTION)
      now += 60_000
      alert
    }
    assertEquals(CarelessWhisperAlert.NONE, alerts.dropLast(1).distinct().single())
    assertEquals(CarelessWhisperAlert.SLOW, alerts.last())
  }

  @Test
  fun `slow 24h rule counts mixed stealthy kinds`() {
    val kinds = listOf(SELF_REACTION, REACTION_REMOVE, REACTION_MISSING_TARGET, DELETE_REJECTED, EDIT_REJECTED)
    var last = CarelessWhisperAlert.NONE
    repeat(CarelessWhisperDetector.SLOW_LONG_THRESHOLD) { i ->
      last = record(alice, kinds[i % kinds.size], isGroup = true)
      now += 30 * 60_000L
    }
    assertEquals(CarelessWhisperAlert.SLOW, last)
  }

  @Test
  fun `normal reactions and applied deletes never trigger the slow rule`() {
    repeat(200) { i ->
      val alert = record(alice, if (i % 2 == 0) REACTION_OTHER else DELETE_APPLIED, isGroup = true)
      assertEquals(CarelessWhisperAlert.NONE, alert)
      now += 60_000
    }
  }

  @Test
  fun `slow alert has a 6h cooldown`() {
    var slowAlerts = 0
    repeat(60) {
      if (record(alice, REACTION_REMOVE) == CarelessWhisperAlert.SLOW) slowAlerts++
      now += 60_000
    }
    assertEquals(1, slowAlerts)
  }

  // ---- Duplicates / linked devices / replays ----

  @Test
  fun `same envelope redelivery is recorded with weight 0 and does not count`() {
    record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "server-envelope")
    record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "server-envelope")
    record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "server-envelope")
    assertEquals(3, store.rows.size)
    assertEquals(2, store.sumWeightSince(alice, 0))
    assertEquals(1, store.countStealthySince(alice, 0))
  }

  @Test
  fun `reused sender timestamp with distinct envelopes still triggers burst alert`() {
    assertEquals(CarelessWhisperAlert.NONE, record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "one"))
    assertEquals(CarelessWhisperAlert.NONE, record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "two"))
    assertEquals(CarelessWhisperAlert.BURST, record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = "three"))
    assertEquals(6, store.sumWeightSince(alice, 0))
  }

  @Test
  fun `missing envelope ids do not deduplicate repeated timestamps`() {
    record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = null)
    record(alice, SELF_REACTION, sentTimestamp = 42L, envelopeId = null)
    assertEquals(4, store.sumWeightSince(alice, 0))
  }

  @Test
  fun `group flag and receipt flag are recorded as seen`() {
    record(alice, REACTION_OTHER, isGroup = true, receiptSent = false)
    record(bob, DELETE_APPLIED, isGroup = false, receiptSent = true)
    assertTrue(store.rows[0].second.isGroup)
    assertFalse(store.rows[0].second.receiptSent)
    assertFalse(store.rows[1].second.isGroup)
    assertTrue(store.rows[1].second.receiptSent)
  }

  @Test
  fun `events older than retention are pruned`() {
    record(alice, SELF_REACTION)
    now += CarelessWhisperDetector.RETENTION_MS + 2 * 60 * 60 * 1000L
    record(alice, SELF_REACTION)
    assertEquals(1, store.rows.size)
  }

  @Test
  fun `event toString does not leak sender or thread`() {
    val event = CarelessWhisperProbeEvent(senderId = 123456L, threadId = 98765L, isGroup = false, kind = SELF_REACTION, weight = 2, receiptSent = false, sentTimestamp = 5L, envelopeId = "hidden", timestamp = 6L)
    assertFalse(event.toString().contains("123456"))
    assertFalse(event.toString().contains("98765"))
    assertFalse(event.toString().contains("hidden"))
  }
}
