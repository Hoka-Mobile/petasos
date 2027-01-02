package org.thoughtcrime.securesms.quicksends

import android.content.Context
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.signal.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.RetrieveProfileJob
import org.thoughtcrime.securesms.recipients.Recipient

internal object QuickSendSafetyCheck {

  /** Fetches current identity keys, then returns the people whose safety number needs approval. */
  fun changedPeople(chatIds: Collection<RecipientId>): List<RecipientId> {
    val people = QuickSendIdentityApproval.peopleOnChats(chatIds).toSet()
    RetrieveProfileJob.forRecipients(people, true).forEach {
      AppDependencies.jobManager.runSynchronously(it, 30_000)
    }
    return QuickSendIdentityApproval.untrustedPeople(chatIds)
  }

  /** Asks once for the whole list. Returns false if the user cancels. */
  suspend fun confirm(context: Context, chatIds: Collection<RecipientId>): Boolean {
    withContext(Dispatchers.Main) { Toast.makeText(context, "Checking safety numbers…", Toast.LENGTH_SHORT).show() }
    val names = withContext(Dispatchers.IO) {
      changedPeople(chatIds).map { Recipient.resolved(it).getDisplayName(context) }
    }
    if (names.isEmpty()) return true
    return withContext(Dispatchers.Main) {
      suspendCancellableCoroutine { continuation ->
        var approved = false
        val dialog = MaterialAlertDialogBuilder(context)
          .setTitle("Safety numbers changed")
          .setMessage(names.joinToString("\n"))
          .setNegativeButton(android.R.string.cancel, null)
          .setPositiveButton("Send anyway") { _, _ -> approved = true }
          .setOnDismissListener { if (continuation.isActive) continuation.resume(approved) }
          .show()
        continuation.invokeOnCancellation { dialog.dismiss() }
      }
    }
  }
}
