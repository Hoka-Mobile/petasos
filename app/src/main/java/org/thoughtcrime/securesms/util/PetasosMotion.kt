/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import android.graphics.Color
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator

/**
 * A short haptic and a small scale, used when an action should feel like it landed.
 */
object PetasosMotion {

  fun haptic(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= 30) {
      HapticFeedbackConstants.CONFIRM
    } else {
      HapticFeedbackConstants.CONTEXT_CLICK
    }
    view.performHapticFeedback(constant)
  }

  fun bounce(view: View) {
    haptic(view)
    view.animate().cancel()
    view.scaleX = 0.94f
    view.scaleY = 0.94f
    view.animate()
      .scaleX(1f)
      .scaleY(1f)
      .setDuration(180)
      .setInterpolator(OvershootInterpolator(1.6f))
      .start()
  }

  fun snapshot(parent: ViewGroup) {
    haptic(parent)
    val flash = View(parent.context)
    flash.setBackgroundColor(Color.WHITE)
    flash.alpha = 0.78f
    parent.addView(flash, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    flash.animate().alpha(0f).setDuration(320).withEndAction { parent.removeView(flash) }.start()
  }
}
