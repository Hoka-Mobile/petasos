package org.thoughtcrime.securesms.notifications.profiles

import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.conversation.colors.AvatarColor
import org.whispersystems.signalservice.api.storage.StorageId

data class NotificationProfile(
  val id: Long,
  val name: String,
  val emoji: String,
  val color: AvatarColor = DEFAULT_NOTIFICATION_PROFILE_COLOR,
  val createdAt: Long,
  val allowAllCalls: Boolean = true,
  val allowAllMentions: Boolean = false,
  val schedule: NotificationProfileSchedule,
  val allowedMembers: Set<RecipientId> = emptySet(),
  /** Words that notify for a group message even when that chat is muted or not allowed on this profile. */
  val keywords: List<String> = emptyList(),
  val notificationProfileId: NotificationProfileId,
  val deletedTimestampMs: Long = 0,
  val storageServiceId: StorageId? = null,
  val storageServiceProto: ByteArray? = null
) : Comparable<NotificationProfile> {

  fun isRecipientAllowed(id: RecipientId): Boolean {
    return allowedMembers.contains(id)
  }

  /** Case-insensitive match against a message body. Blank keywords never match. */
  fun matchesKeyword(body: String): Boolean {
    if (body.isEmpty() || keywords.isEmpty()) {
      return false
    }
    val haystack = body.lowercase()
    return keywords.any { keyword -> keyword.isNotEmpty() && haystack.contains(keyword.lowercase()) }
  }

  companion object {
    val DEFAULT_NOTIFICATION_PROFILE_COLOR = AvatarColor.A210

    fun parseKeywords(raw: String): List<String> {
      val unique = LinkedHashSet<String>()
      raw.split(',', '\n').forEach { part ->
        val keyword = part.trim()
        if (keyword.isNotEmpty() && unique.none { it.equals(keyword, ignoreCase = true) }) {
          unique.add(keyword)
        }
      }
      return unique.toList()
    }

    fun serializeKeywords(keywords: List<String>): String = keywords.joinToString("\n")

    fun deserializeKeywords(stored: String?): List<String> {
      if (stored.isNullOrBlank()) {
        return emptyList()
      }
      return stored.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    }
  }

  override fun compareTo(other: NotificationProfile): Int {
    return createdAt.compareTo(other.createdAt)
  }
}
