/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.thoughtcrime.securesms.MainNavigator
import org.thoughtcrime.securesms.chatcapture.ChatCaptureActivity

/**
 * PETASOS: the Notes tab in the main bottom bar. Shows the same browse list and editor as
 * [PetasosNotesActivity] (all notes, no chat scope), under the main toolbar.
 *
 * Autosave matches the activity: a dirty editor is saved when the app pauses or the tab is left.
 */
@Composable
fun PetasosNotesPane(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val viewModel: PetasosNotesViewModel = viewModel {
    PetasosNotesViewModel(
      repository = PetasosNotesRepository(context.applicationContext),
      scopeRecipientId = null,
      scopeThreadId = null
    )
  }
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current
  val navigatorProvider = LocalActivity.current as? MainNavigator.NavigatorProvider

  LaunchedEffect(navigatorProvider) {
    // MainActivity holds the first draw until a list pane reports ready.
    navigatorProvider?.onFirstRender()
  }

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> viewModel.onSaveInPlace()
        Lifecycle.Event.ON_RESUME -> viewModel.reload()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.onSaveInPlace()
    }
  }

  Box(modifier = modifier) {
    PetasosNotesScreen(
      viewModel = viewModel,
      onNavigateBack = {},
      onOpenChat = { reference ->
        scope.launch { context.startActivity(viewModel.createOpenChatIntent(reference)) }
      },
      onViewSavedChats = { context.startActivity(ChatCaptureActivity.createIntent(context)) },
      embedded = true
    )
  }
}
