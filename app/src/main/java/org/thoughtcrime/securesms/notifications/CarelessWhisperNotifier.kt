/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notifications

import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import org.signal.core.util.PendingIntentFlags.cancelCurrent
import org.signal.core.util.ServiceUtil
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.settings.app.AppSettingsActivity
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.CarelessWhisperAlert

/**
 * Posts a user-visible alert when [org.thoughtcrime.securesms.util.CarelessWhisperMonitor]
 * detects silent delivery-receipt probes.
 *
 * PETASOS: the notification is [NotificationCompat.VISIBILITY_PRIVATE] with a generic public
 * version, so the sender's name is never shown on a locked (GrapheneOS) lockscreen.
 */
object CarelessWhisperNotifier {

  /**
   * @return true if a system notification was posted. When the "Notify on timing probes" setting
   * or system notifications are off, nothing is posted; the alert is still persisted and surfaced
   * on the Privacy screen.
   */
  @JvmStatic
  fun notify(context: Context, sender: Recipient, alert: CarelessWhisperAlert, isGroup: Boolean): Boolean {
    // "Notify on timing probes" only controls this notification; recording and the in-app banner continue.
    if (!SignalStore.isInitialized || !SignalStore.molly.notifyCarelessWhisperProbes) {
      return false
    }
    if (!NotificationChannels.getInstance().areNotificationsEnabled()) {
      return false
    }

    val baseName = sender.getDisplayName(context)
    val displayName = if (isGroup) context.getString(R.string.CarelessWhisperNotifier__sender_in_group, baseName) else baseName
    val (bodyRes, bodyLongRes) = when (alert) {
      CarelessWhisperAlert.SLOW -> R.string.CarelessWhisperNotifier__body_slow to R.string.CarelessWhisperNotifier__body_long_slow
      else -> R.string.CarelessWhisperNotifier__body to R.string.CarelessWhisperNotifier__body_long
    }

    val pendingIntent = PendingIntent.getActivity(
      context,
      NotificationIds.CARELESS_WHISPER_ALERT,
      AppSettingsActivity.privacy(context),
      cancelCurrent()
    )

    val publicVersion = NotificationCompat.Builder(context, NotificationChannels.getInstance().APP_ALERTS)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(context.getString(R.string.CarelessWhisperNotifier__public_title))
      .setContentText(context.getString(R.string.CarelessWhisperNotifier__public_body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .build()

    val builder = NotificationCompat.Builder(context, NotificationChannels.getInstance().APP_ALERTS)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(context.getString(R.string.CarelessWhisperNotifier__possible_timing_probe))
      .setContentText(context.getString(bodyRes, displayName))
      .setStyle(
        NotificationCompat.BigTextStyle()
          .bigText(context.getString(bodyLongRes, displayName))
      )
      .setContentIntent(pendingIntent)
      .setAutoCancel(true)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setPublicVersion(publicVersion)

    ServiceUtil.getNotificationManager(context).notify(NotificationIds.CARELESS_WHISPER_ALERT, builder.build())
    return true
  }
}
