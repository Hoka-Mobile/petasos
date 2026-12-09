/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * Based on AndroidX fragment-compose AndroidFragment (Apache-2.0). Hardens onDispose so
 * saveFragmentInstanceState is only called while the fragment is still in the FragmentManager,
 * which avoids crashes when Compose discards unused movable content around conversation panes.
 */

package org.signal.core.ui.compose

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commitNow
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Same role as AndroidX [androidx.fragment.compose.AndroidFragment], but skips save/remove when
 * the fragment has already left the manager (NavDisplay / deferred-enter movable-content discard).
 *
 * Key the call site (for example `key(route) { SafeAndroidFragment(...) }`) so saved state follows
 * the screen identity the same way [androidx.fragment.compose.rememberFragmentState] would.
 */
@Composable
fun <T : Fragment> SafeAndroidFragment(
  clazz: Class<T>,
  modifier: Modifier = Modifier,
  arguments: Bundle = Bundle.EMPTY,
  onUpdate: (T) -> Unit = {}
) {
  val updateCallback = rememberUpdatedState(onUpdate)
  @Suppress("DEPRECATION")
  val hashKey = currentCompositeKeyHash
  val view = LocalView.current
  val fragmentManager = remember(view) { FragmentManager.findFragmentManager(view) }
  val context = LocalContext.current
  val containerFactory = remember { SafeFragmentContainerViewFactory(hashKey) }
  val savedState = rememberSaveable(saver = fragmentSavedStateSaver()) { mutableStateOf<Fragment.SavedState?>(null) }

  AndroidView(factory = { containerFactory.create(it) }, modifier = modifier)

  DisposableEffect(fragmentManager, containerFactory, clazz) {
    var removeEvenIfStateIsSaved = false
    val fragment =
      fragmentManager.findFragmentById(containerFactory.container.id)
        ?: fragmentManager.fragmentFactory
          .instantiate(context.classLoader, clazz.name)
          .apply {
            setInitialSavedState(savedState.value)
            setArguments(arguments)
            val transaction =
              fragmentManager
                .beginTransaction()
                .setReorderingAllowed(true)
                .add(containerFactory.container, this, "$hashKey")
            if (fragmentManager.isStateSaved) {
              removeEvenIfStateIsSaved = true
              lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                  override fun onStart(owner: LifecycleOwner) {
                    removeEvenIfStateIsSaved = false
                    lifecycle.removeObserver(this)
                  }
                }
              )
              transaction.commitNowAllowingStateLoss()
            } else {
              transaction.commitNow()
            }
          }
    fragmentManager.onContainerAvailable(containerFactory.container)
    @Suppress("UNCHECKED_CAST")
    updateCallback.value(fragment as T)
    onDispose {
      val stillManaged =
        fragment.isAdded && fragmentManager.findFragmentById(containerFactory.container.id) === fragment
      if (stillManaged) {
        savedState.value = fragmentManager.saveFragmentInstanceState(fragment)
        if (removeEvenIfStateIsSaved) {
          fragmentManager.commitNow(allowStateLoss = true) { remove(fragment) }
        } else if (!fragmentManager.isStateSaved) {
          fragmentManager.commitNow { remove(fragment) }
        }
      }
    }
  }
}

private fun fragmentSavedStateSaver(): Saver<MutableState<Fragment.SavedState?>, *> =
  Saver(
    save = { it.value },
    restore = { mutableStateOf(it) }
  )

private class SafeFragmentContainerViewFactory(private val containerId: Int) {
  lateinit var container: FragmentContainerView
    private set

  fun create(context: Context): View =
    FragmentContainerView(context).also { created ->
      created.id = containerId
      container = created
    }
}
