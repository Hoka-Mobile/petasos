/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groupreview

import android.text.Annotation
import android.text.Spannable
import android.text.Spanned
import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList

/**
 * A group review is a message whose visible text starts with +rep or -rep and
 * names exactly one person. The name is ordinary text. The Signal UUID lives
 * only in a Petasos body range.
 */
object GroupReviewRules {

  const val SPAN_KEY = "petasos-review-aci"

  fun polarity(body: String): Int? {
    val text = body.trimStart()
    return when {
      text.startsWith("+rep") && boundary(text, 4) -> 1
      text.startsWith("-rep") && boundary(text, 4) -> -1
      else -> null
    }
  }

  fun tags(text: Spanned?): List<Tag> {
    if (text == null) return emptyList()
    return text.getSpans(0, text.length, Annotation::class.java)
      .filter { it.key == SPAN_KEY && !it.value.isNullOrBlank() }
      .map { Tag(text.getSpanStart(it), text.getSpanEnd(it), it.value) }
      .filter { it.start >= 0 && it.end > it.start }
  }

  /**
   * One range when the trimmed body is a review of exactly one tagged person.
   * [trimStart] is how many leading characters send-trim removed from [text].
   */
  fun rangeForSend(text: Spanned, trimStart: Int, body: String): BodyRangeList.BodyRange? {
    if (polarity(body) == null) return null
    val tags = tags(text).map {
      Tag(it.start - trimStart, it.end - trimStart, it.aci)
    }.filter { it.start >= 0 && it.end <= body.length && it.end > it.start }
    if (tags.size != 1) return null
    val tag = tags[0]
    if (body.substring(tag.start, tag.end).isBlank()) return null
    return BodyRangeList.BodyRange(
      start = tag.start,
      length = tag.end - tag.start,
      petasosReviewAci = tag.aci
    )
  }

  fun mark(text: Spannable, start: Int, end: Int, aci: String) {
    text.getSpans(0, text.length, Annotation::class.java)
      .filter { it.key == SPAN_KEY }
      .forEach { text.removeSpan(it) }
    if (start < 0 || end > text.length || end <= start || aci.isBlank()) return
    text.setSpan(Annotation(SPAN_KEY, aci), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
  }

  /** Where the tagged name should sit: immediately after "+rep " or "-rep ". */
  fun insertName(current: String, name: String): Insert? {
    val leading = current.takeWhile { it.isWhitespace() }
    val rest = current.drop(leading.length)
    val sign = when {
      rest.startsWith("+rep") && boundary(rest, 4) -> "+rep"
      rest.startsWith("-rep") && boundary(rest, 4) -> "-rep"
      else -> return null
    }
    val afterPrefix = rest.drop(sign.length).dropWhile { it.isWhitespace() }
    val rebuilt = "$leading$sign $name"
    val tail = if (afterPrefix.isEmpty()) "" else " $afterPrefix"
    val full = rebuilt + tail
    val start = leading.length + sign.length + 1
    return Insert(full, start, start + name.length)
  }

  private fun boundary(text: String, index: Int): Boolean {
    return text.length == index || text[index].isWhitespace()
  }

  data class Tag(val start: Int, val end: Int, val aci: String)

  data class Insert(val text: String, val nameStart: Int, val nameEnd: Int)
}
