package org.thoughtcrime.securesms.search

import org.signal.core.models.recipients.RecipientId

data class SearchFilter @JvmOverloads constructor(
  val startDate: Long? = null,
  val endDate: Long? = null,
  val author: RecipientId? = null,
  /** Display name or username still to resolve. The repository resolves it on a worker thread. */
  val authorName: String? = null,
  /**
   * Body text for an @author search. Null means the raw query is the body.
   * Empty means messages from the author with no extra word.
   */
  val messageQuery: String? = null,
  val threadKind: ThreadKind = ThreadKind.ANY,
  /** @ names still to resolve. Several names are OR. */
  val authorNames: List<String> = emptyList(),
  /** # names still to resolve. Several names are OR. */
  val groupNames: List<String> = emptyList(),
  /** Resolved senders. Empty means no sender constraint. */
  val authorIds: List<RecipientId> = emptyList(),
  /** Resolved group conversation recipients. Empty means no group constraint. */
  val groupRecipientIds: List<RecipientId> = emptyList()
) {
  enum class ThreadKind {
    ANY,
    DIRECT,
    GROUP
  }

  val isEmpty: Boolean
    get() = startDate == null && endDate == null && author == null &&
      authorName.isNullOrEmpty() && messageQuery == null && threadKind == ThreadKind.ANY &&
      authorNames.isEmpty() && groupNames.isEmpty() && authorIds.isEmpty() && groupRecipientIds.isEmpty()

  fun withAuthor(author: RecipientId): SearchFilter = copy(author = author)

  fun withResolvedScope(authors: List<RecipientId>, groups: List<RecipientId>): SearchFilter {
    return copy(
      author = null,
      authorName = null,
      authorNames = emptyList(),
      groupNames = emptyList(),
      authorIds = authors,
      groupRecipientIds = groups
    )
  }

  companion object {
    @JvmField
    val EMPTY = SearchFilter()
  }
}
