/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.TimeZone

class ChatCaptureRulesTest {

  @Test
  fun `tags are unique sender names in first-seen order`() {
    val tags = ChatCaptureRules.participantTags(listOf("Ada", "You", "Ada", "Bob"))
    assertEquals(listOf("Ada", "You", "Bob"), tags)
  }

  @Test
  fun `blank names are dropped from tags`() {
    val tags = ChatCaptureRules.participantTags(listOf("  ", "Kai", ""))
    assertEquals(listOf("Kai"), tags)
  }

  @Test
  fun `visible range covers every on-screen adapter index including reverse layout`() {
    assertEquals(3..10, ChatCaptureRules.visibleAdapterRange(firstVisible = 10, lastVisible = 3, itemCount = 40))
    assertEquals(0..4, ChatCaptureRules.visibleAdapterRange(firstVisible = 0, lastVisible = 4, itemCount = 5))
  }

  @Test
  fun `visible range is null when the list is empty or unbound`() {
    assertNull(ChatCaptureRules.visibleAdapterRange(firstVisible = 0, lastVisible = 2, itemCount = 0))
    assertNull(ChatCaptureRules.visibleAdapterRange(firstVisible = -1, lastVisible = 4, itemCount = 10))
  }

  @Test
  fun `visible range is clamped to the adapter`() {
    assertEquals(0..9, ChatCaptureRules.visibleAdapterRange(firstVisible = 0, lastVisible = 99, itemCount = 10))
  }

  @Test
  fun `capture image display size stays within standard chat media bounds`() {
    assertEquals(720 to 540, captureImageDisplaySize(width = 4000, height = 3000, maxWidth = 720, maxHeight = 960))
    assertEquals(480 to 960, captureImageDisplaySize(width = 2000, height = 4000, maxWidth = 720, maxHeight = 960))
    assertEquals(240 to 180, captureImageDisplaySize(width = 240, height = 180, maxWidth = 720, maxHeight = 960))
  }

  @Test
  fun `capture image preview uses half display width and four by five crop`() {
    assertEquals(200 to 250, captureImagePreviewSize(screenWidthDp = 400))
  }

  @Test
  fun `messages reconstruct oldest first`() {
    data class Row(override val id: Long, override val sentTimestamp: Long) : ChatCaptureRules.Stamp
    val ordered = ChatCaptureRules.chronological(
      listOf(
        Row(id = 2, sentTimestamp = 200L),
        Row(id = 1, sentTimestamp = 100L),
        Row(id = 3, sentTimestamp = 150L)
      )
    )
    assertEquals(listOf(1L, 3L, 2L), ordered.map { it.id })
  }

  @Test
  fun `a capture is local only`() {
    assertTrue(ChatCaptureRules.LOCAL_ONLY)
  }

  @Test
  fun `formats sent time as twelve hour clock`() {
    val utc = TimeZone.getTimeZone("UTC")
    val thirteenOhFive = 13L * 60 * 60 * 1000 + 5L * 60 * 1000
    assertEquals("1:05 PM", ChatCaptureRules.formatTime12(thirteenOhFive, utc))
    assertTrue(
      ChatCaptureRules.showsMessageTime(
        currentTimestamp = thirteenOhFive,
        nextTimestamp = null,
        sameSenderAsNext = true,
        nextIsUpdate = false,
        hasReactions = false
      )
    )
    assertFalse(
      ChatCaptureRules.showsMessageTime(
        currentTimestamp = thirteenOhFive,
        nextTimestamp = thirteenOhFive + 60_000L,
        sameSenderAsNext = true,
        nextIsUpdate = false,
        hasReactions = false,
        timeZone = utc
      )
    )
    assertTrue(
      ChatCaptureRules.showsMessageTime(
        currentTimestamp = thirteenOhFive,
        nextTimestamp = thirteenOhFive + ChatCaptureRules.CLUSTER_WINDOW_MILLIS + 1L,
        sameSenderAsNext = true,
        nextIsUpdate = false,
        hasReactions = false,
        timeZone = utc
      )
    )
    assertEquals("12:00 AM", ChatCaptureRules.formatTime12(0L, utc))
    assertEquals("12:00 PM", ChatCaptureRules.formatTime12(12L * 60 * 60 * 1000, utc))
  }

  @Test
  fun `cluster boundaries use opposite-side corners for incoming and outgoing messages`() {
    val incomingStart = ChatCaptureRules.bubbleCorners(isOutgoing = false, startsCluster = true, endsCluster = false)
    assertEquals(18, incomingStart.topStart)
    assertEquals(4, incomingStart.bottomStart)
    assertEquals(18, incomingStart.bottomEnd)

    val outgoingMiddle = ChatCaptureRules.bubbleCorners(isOutgoing = true, startsCluster = false, endsCluster = false)
    assertEquals(18, outgoingMiddle.topStart)
    assertEquals(4, outgoingMiddle.topEnd)
    assertEquals(4, outgoingMiddle.bottomEnd)
    assertEquals(18, outgoingMiddle.bottomStart)
  }

  @Test
  fun `cluster boundaries split on sender day update and timeout`() {
    val t = 10L * 60 * 60 * 1000
    assertFalse(ChatCaptureRules.clusterStarts(t + 60_000, 1, false, t, 1, false))
    assertTrue(ChatCaptureRules.clusterStarts(t + 60_000, 2, false, t, 1, false))
    assertTrue(ChatCaptureRules.clusterStarts(t + ChatCaptureRules.CLUSTER_WINDOW_MILLIS + 1, 1, false, t, 1, false))
    assertTrue(ChatCaptureRules.clusterStarts(25L * 60 * 60 * 1000, 1, false, t, 1, false, TimeZone.getTimeZone("UTC")))
  }

  @Test
  fun `same local day ignores time of day`() {
    val utc = TimeZone.getTimeZone("UTC")
    assertTrue(ChatCaptureRules.isSameLocalDay(0L, 23L * 60 * 60 * 1000, utc))
    assertFalse(ChatCaptureRules.isSameLocalDay(0L, 25L * 60 * 60 * 1000, utc))
  }

  @Test
  fun `blank search matches every capture`() {
    assertTrue(ChatCaptureRules.matchesQuery("  ", listOf("Ada", "see you at 18:00")))
    assertTrue(ChatCaptureRules.matchesQuery("", emptyList()))
  }

  @Test
  fun `search finds a capture by person name`() {
    val fields = listOf("Weekend hike", "Ada", "You", "Ada left the group")
    assertTrue(ChatCaptureRules.matchesQuery("ada", fields))
    assertFalse(ChatCaptureRules.matchesQuery("Kai", fields))
  }

  @Test
  fun `search finds a capture by message keyword`() {
    val fields = listOf("Family", "You", "Bob", "the gate code is 4419")
    assertTrue(ChatCaptureRules.matchesQuery("GATE", fields))
    assertTrue(ChatCaptureRules.matchesQuery("bob 4419", fields))
    assertFalse(ChatCaptureRules.matchesQuery("bob missing", fields))
  }

  @Test
  fun `share files live in cache not the gallery`() {
    val png = ChatCaptureRules.shareFile(File("/data/user/0/app/cache"), 12L, ChatCaptureRules.ShareFormat.PNG)
    val jpeg = ChatCaptureRules.shareFile(File("/data/user/0/app/cache"), 12L, ChatCaptureRules.ShareFormat.JPEG)
    assertEquals("chat_capture_share", png.parentFile?.name)
    assertEquals("capture-12.png", png.name)
    assertEquals("capture-12.jpg", jpeg.name)
    assertFalse(ChatCaptureRules.isGalleryPath(png.path))
    assertFalse(ChatCaptureRules.isGalleryPath(jpeg.path))
    assertTrue(ChatCaptureRules.isGalleryPath("/storage/emulated/0/DCIM/Camera/x.jpg"))
    assertTrue(ChatCaptureRules.isGalleryPath("/storage/emulated/0/Pictures/x.png"))
  }

  @Test
  fun `group sender colors are stable and distinct in first-seen order`() {
    val keys = ChatCaptureRules.incomingSenderKeys(
      listOf(10L to true, 2L to false, 3L to false, 2L to false, 4L to false)
    )
    assertEquals(listOf(2L, 3L, 4L), keys)
    assertEquals(0, ChatCaptureRules.nameColorIndex(2L, keys))
    assertEquals(1, ChatCaptureRules.nameColorIndex(3L, keys))
    assertEquals(2, ChatCaptureRules.nameColorIndex(4L, keys))
    assertEquals(0, ChatCaptureRules.nameColorIndex(99L, keys))
  }
}
