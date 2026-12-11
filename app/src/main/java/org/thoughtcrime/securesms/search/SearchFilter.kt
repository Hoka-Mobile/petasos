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
  val threadKind: ThreadKind = ThreadKind.ANY
) {
  enum class ThreadKind {
    ANY,
    DIRECT,
    GROUP
  }

  val isEmpty: Boolean
    get() = startDate == null && endDate == null && author == null &&
      authorName.isNullOrEmpty() && messageQuery == null && threadKind == ThreadKind.ANY

  fun withAuthor(author: RecipientId): SearchFilter = copy(author = author)

  companion object {
    @JvmField
    val EMPTY = SearchFilter()
  }
}
