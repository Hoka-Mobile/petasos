/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings.help

/**
 * [HelpSettingsScreen] state.
 *
 * This is logged, so be sure `toString()` contains nothing sensitive.
 */
data class HelpSettingsState(
  val logEnabled: Boolean = false,
  /** The installed app version, shown on the version row and copied when it is long-pressed. */
  val versionName: String = "",
  /** PETASOS: Whether this build has in-app updates, so the app-update settings can be opened from here. */
  val showAppUpdates: Boolean = false,
  val showProjectLog: Boolean = false,
  /** PETASOS: When on, Labs and Internal preferences appear on the settings home screen. */
  val developerOptionsEnabled: Boolean = false,
  /** PETASOS: Nested under developer options. Shows ACI/PNI rows that copy to the clipboard. */
  val showSignalUuids: Boolean = false,
  val ownAci: String? = null,
  val ownPni: String? = null,
  /** The snackbar to show, or [Snackbar.None]. */
  val snackbar: Snackbar = Snackbar.None
) {

  override fun toString(): String {
    return "HelpSettingsState(" +
      "logEnabled=$logEnabled, " +
      "versionName=$versionName, " +
      "showAppUpdates=$showAppUpdates, " +
      "showProjectLog=$showProjectLog, " +
      "developerOptionsEnabled=$developerOptionsEnabled, " +
      "showSignalUuids=$showSignalUuids, " +
      "hasOwnAci=${ownAci != null}, " +
      "hasOwnPni=${ownPni != null}, " +
      "snackbar=$snackbar)"
  }

  /** Whichever snackbar the screen is showing, if any. */
  sealed interface Snackbar {
    data object None : Snackbar

    /** The version was copied to the clipboard. */
    data object VersionCopied : Snackbar

    /** A Signal UUID was copied to the clipboard. */
    data object UuidCopied : Snackbar
  }
}
