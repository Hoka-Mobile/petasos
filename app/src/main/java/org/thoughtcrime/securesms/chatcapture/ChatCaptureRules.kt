/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.chatcapture

import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure chat-capture rules. No database, no UI, no logging of message bodies.
 */
object ChatCaptureRules {

  data class BubbleCorners(
    val topStart: Int,
    val topEnd: Int,
    val bottomEnd: Int,
    val bottomStart: Int,
    val topSpacing: Int,
    val bottomSpacing: Int
  )

  const val LOCAL_ONLY: Boolean = true
  const val YOU: String = "You"
  const val SHARE_CACHE_DIR: String = "chat_capture_share"
  const val JPEG_QUALITY: Int = 85
  const val MAX_SHARE_WIDTH_PX: Int = 1080
  const val MAX_SHARE_HEIGHT_PX: Int = 8192
  private val WHITESPACE = Regex("\\s+")

  enum class ShareFormat(val mime: String, val extension: String) {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg")
  }

  fun participantTags(senderNames: List<String>): List<String> {
    val seen = LinkedHashSet<String>()
    for (raw in senderNames) {
      val name = raw.trim()
      if (name.isNotEmpty()) {
        seen += name
      }
    }
    return seen.toList()
  }

  fun visibleAdapterRange(firstVisible: Int, lastVisible: Int, itemCount: Int): IntRange? {
    if (itemCount <= 0 || firstVisible < 0 || lastVisible < 0) {
      return null
    }
    val start = minOf(firstVisible, lastVisible).coerceIn(0, itemCount - 1)
    val end = maxOf(firstVisible, lastVisible).coerceIn(0, itemCount - 1)
    return start..end
  }

  fun <T : Stamp> chronological(items: List<T>): List<T> {
    return items.sortedWith(compareBy<T> { it.sentTimestamp }.thenBy { it.id })
  }

  fun formatTime12(sentTimestamp: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
    val format = SimpleDateFormat("h:mm a", Locale.US)
    format.timeZone = timeZone
    return format.format(sentTimestamp)
  }

  fun clusterStarts(
    currentTimestamp: Long,
    currentSender: Long,
    currentIsUpdate: Boolean,
    olderTimestamp: Long?,
    olderSender: Long?,
    olderIsUpdate: Boolean,
    timeZone: TimeZone = TimeZone.getDefault()
  ): Boolean {
    return olderTimestamp == null ||
      olderIsUpdate ||
      currentIsUpdate ||
      currentSender != olderSender ||
      !isSameLocalDay(currentTimestamp, olderTimestamp, timeZone) ||
      kotlin.math.abs(currentTimestamp - olderTimestamp) > CLUSTER_WINDOW_MILLIS
  }

  fun clusterEnds(
    currentTimestamp: Long,
    currentSender: Long,
    currentIsUpdate: Boolean,
    hasReactions: Boolean,
    newerTimestamp: Long?,
    newerSender: Long?,
    newerIsUpdate: Boolean,
    timeZone: TimeZone = TimeZone.getDefault()
  ): Boolean {
    return hasReactions ||
      newerTimestamp == null ||
      currentIsUpdate ||
      newerIsUpdate ||
      currentSender != newerSender ||
      !isSameLocalDay(currentTimestamp, newerTimestamp, timeZone) ||
      kotlin.math.abs(currentTimestamp - newerTimestamp) > CLUSTER_WINDOW_MILLIS
  }

  fun bubbleCorners(isOutgoing: Boolean, startsCluster: Boolean, endsCluster: Boolean): BubbleCorners {
    val big = 18
    val small = 4
    return BubbleCorners(
      topStart = if (startsCluster || isOutgoing) big else small,
      topEnd = if (startsCluster || !isOutgoing) big else small,
      bottomEnd = if (endsCluster || !isOutgoing) big else small,
      bottomStart = if (endsCluster || isOutgoing) big else small,
      topSpacing = if (startsCluster) 6 else 1,
      bottomSpacing = if (endsCluster) 6 else 1
    )
  }

  /** Same window Conversation uses before a run of messages from one person splits. */
  const val CLUSTER_WINDOW_MILLIS: Long = 3 * 60 * 1000L

  /**
   * True when this bubble is the end of a cluster, which is when the conversation shows the time.
   * A run breaks on a new day, a different sender, more than three minutes, reactions, or an update.
   */
  fun showsMessageTime(
    currentTimestamp: Long,
    nextTimestamp: Long?,
    sameSenderAsNext: Boolean,
    nextIsUpdate: Boolean,
    hasReactions: Boolean,
    force: Boolean = false,
    timeZone: TimeZone = TimeZone.getDefault()
  ): Boolean {
    if (force || nextTimestamp == null || nextIsUpdate || hasReactions || !sameSenderAsNext) {
      return true
    }
    if (!isSameLocalDay(currentTimestamp, nextTimestamp, timeZone)) {
      return true
    }
    return kotlin.math.abs(currentTimestamp - nextTimestamp) > CLUSTER_WINDOW_MILLIS
  }

  fun isSameLocalDay(first: Long, second: Long, timeZone: TimeZone = TimeZone.getDefault()): Boolean {
    val calendar = Calendar.getInstance(timeZone)
    calendar.timeInMillis = first
    val firstDay = calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR)
    calendar.timeInMillis = second
    val secondDay = calendar.get(Calendar.YEAR) * 1000 + calendar.get(Calendar.DAY_OF_YEAR)
    return firstDay == secondDay
  }

  fun matchesQuery(query: String, fields: Iterable<String>): Boolean {
    val tokens = query
      .lowercase(Locale.ROOT)
      .split(WHITESPACE)
      .map { it.trim() }
      .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) {
      return true
    }
    val haystack = fields.joinToString("\n") { it.lowercase(Locale.ROOT) }
    return tokens.all { haystack.contains(it) }
  }

  fun shareFileName(captureId: Long, format: ShareFormat): String {
    return "capture-$captureId.${format.extension}"
  }

  fun shareFile(cacheDir: File, captureId: Long, format: ShareFormat): File {
    return File(File(cacheDir, SHARE_CACHE_DIR), shareFileName(captureId, format))
  }

  fun isGalleryPath(path: String): Boolean {
    val lower = path.lowercase(Locale.ROOT)
    return lower.contains("/dcim/") || lower.contains("/pictures/")
  }

  fun incomingSenderKeys(senders: List<Pair<Long, Boolean>>): List<Long> {
    val seen = LinkedHashSet<Long>()
    for ((id, outgoing) in senders) {
      if (!outgoing) {
        seen += id
      }
    }
    return seen.toList()
  }

  fun nameColorIndex(senderKey: Long, orderedKeys: List<Long>): Int {
    val index = orderedKeys.indexOf(senderKey)
    return if (index < 0) 0 else index
  }

  interface Stamp {
    val id: Long
    val sentTimestamp: Long
  }
}
