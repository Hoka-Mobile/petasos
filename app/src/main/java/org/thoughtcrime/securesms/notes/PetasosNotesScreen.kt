/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.notes

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.signal.core.ui.compose.SignalIcons
import org.thoughtcrime.securesms.MainNavigator
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.quicksends.MyMessagesActivity
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.PetasosMotion
import org.thoughtcrime.securesms.avatar.AvatarImage
import org.thoughtcrime.securesms.notes.PetasosNotesRepository.PickerEntry
import org.thoughtcrime.securesms.notes.PetasosNotesViewModel.EditorState
import org.thoughtcrime.securesms.notes.PetasosNotesViewModel.NoteListItem
import org.thoughtcrime.securesms.notes.PetasosNotesViewModel.NotesState
import org.thoughtcrime.securesms.notes.PetasosNotesViewModel.PickerState
import org.signal.core.ui.R as CoreUiR

@Composable
fun PetasosNotesScreen(
  viewModel: PetasosNotesViewModel,
  onNavigateBack: () -> Unit,
  onOpenChat: (PetasosNoteReference) -> Unit,
  onViewSavedChats: () -> Unit = {},
  embedded: Boolean = false
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val editor = state.editor

  if (editor == null) {
    NotesListScreen(
      state = state,
      onNavigateBack = onNavigateBack,
      showTopBar = !embedded,
      onQueryChanged = viewModel::onQueryChanged,
      onTagSelected = viewModel::onTagSelected,
      onChatScopeChanged = viewModel::onChatScopeChanged,
      onNoteClick = viewModel::onOpenNote,
      onCreateNote = viewModel::onCreateNote,
      onViewSavedChats = onViewSavedChats
    )
  } else {
    BackHandler { viewModel.onCloseEditor() }
    NoteEditorScreen(
      editor = editor,
      onClose = viewModel::onCloseEditor,
      onTitleChanged = viewModel::onTitleChanged,
      onBodyChanged = viewModel::onBodyChanged,
      onTagInputChanged = viewModel::onTagInputChanged,
      onAddTags = viewModel::onAddTagsFromInput,
      onRemoveTag = viewModel::onRemoveTag,
      onRemoveLink = viewModel::onRemoveLink,
      onLinkClick = { onOpenChat(it.reference) },
      onShowPicker = viewModel::onShowPicker,
      onSave = viewModel::onSave,
      onDelete = viewModel::onRequestDelete
    )
  }

  state.picker?.let { picker ->
    LinkPickerSheet(
      picker = picker,
      onDismiss = viewModel::onDismissPicker,
      onModeChanged = viewModel::onPickerModeChanged,
      onQueryChanged = viewModel::onPickerQueryChanged,
      onPick = viewModel::onAddLink
    )
  }

  if (state.confirmDelete) {
    AlertDialog(
      onDismissRequest = viewModel::onCancelDelete,
      title = { Text(stringResource(R.string.PetasosNotes__delete_note_question)) },
      text = { Text(stringResource(R.string.PetasosNotes__delete_note_body)) },
      confirmButton = {
        TextButton(onClick = viewModel::onConfirmDelete) {
          Text(stringResource(R.string.PetasosNotes__delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = viewModel::onCancelDelete) { Text(stringResource(R.string.PetasosNotes__cancel)) }
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesListScreen(
  state: NotesState,
  onNavigateBack: () -> Unit,
  showTopBar: Boolean,
  onQueryChanged: (String) -> Unit,
  onTagSelected: (String?) -> Unit,
  onChatScopeChanged: (Boolean) -> Unit,
  onNoteClick: (Long) -> Unit,
  onCreateNote: () -> Unit,
  onViewSavedChats: () -> Unit
) {
  val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val title = if (state.hasChatScope && state.scopedToChat && !state.scopeName.isNullOrEmpty()) {
    state.scopeName
  } else {
    stringResource(R.string.PetasosNotes__notes)
  }

  Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
      // In the main Notes tab the app toolbar is already above this list.
      if (showTopBar) LargeTopAppBar(
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
          IconButton(onClick = onNavigateBack) {
            Icon(
              imageVector = SignalIcons.ArrowStart.imageVector,
              contentDescription = stringResource(CoreUiR.string.DefaultTopAppBar__navigate_up_content_description)
            )
          }
        },
        scrollBehavior = scrollBehavior
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onCreateNote,
        icon = { Icon(imageVector = SignalIcons.Plus.imageVector, contentDescription = null) },
        text = { Text(stringResource(R.string.PetasosNotes__new_note)) }
      )
    }
  ) { padding ->
    LazyColumn(
      modifier = Modifier
        .padding(padding)
        .fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      item(key = "shortcuts") {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          NotesShortcut(
            icon = R.drawable.symbol_note_24,
            label = stringResource(R.string.note_to_self),
            modifier = Modifier.weight(1f),
            onClick = {
              val host = context.findHostActivity() ?: return@NotesShortcut
              scope.launch {
                val self = withContext(Dispatchers.IO) { Recipient.self() }
                val threadId = withContext(Dispatchers.IO) { SignalDatabase.threads.getOrCreateThreadIdFor(self) }
                MainNavigator.get(host).goToSelfChatFromNotes(self.id, threadId)
              }
            }
          )
          NotesShortcut(
            icon = CoreUiR.drawable.symbol_chat_24,
            label = stringResource(R.string.QuickSend__my_messages),
            modifier = Modifier.weight(1f),
            onClick = { context.startActivity(MyMessagesActivity.intent(context)) }
          )
          NotesShortcut(
            icon = CoreUiR.drawable.symbol_save_android_24,
            label = stringResource(R.string.ChatCapture__saved_chats),
            modifier = Modifier.weight(1f),
            onClick = onViewSavedChats
          )
        }
      }

      item(key = "search") {
        OutlinedTextField(
          value = state.query,
          onValueChange = onQueryChanged,
          modifier = Modifier.fillMaxWidth(),
          singleLine = true,
          shape = RoundedCornerShape(28.dp),
          placeholder = { Text(stringResource(R.string.PetasosNotes__search_notes)) },
          leadingIcon = { Icon(imageVector = SignalIcons.Search.imageVector, contentDescription = null) },
          trailingIcon = {
            if (state.query.isNotEmpty()) {
              IconButton(onClick = { onQueryChanged("") }) {
                Icon(imageVector = SignalIcons.X.imageVector, contentDescription = stringResource(R.string.PetasosNotes__clear_search))
              }
            }
          },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
        )
      }

      if (state.allTags.isNotEmpty() || state.hasChatScope) {
        item(key = "filters") {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.hasChatScope) {
              item(key = "scope") {
                FilterChip(
                  selected = state.scopedToChat,
                  onClick = { onChatScopeChanged(!state.scopedToChat) },
                  label = { Text(stringResource(R.string.PetasosNotes__this_chat_only)) }
                )
              }
            }
            item(key = "all-tags") {
              FilterChip(
                selected = state.selectedTag == null,
                onClick = { onTagSelected(null) },
                label = { Text(stringResource(R.string.PetasosNotes__all)) }
              )
            }
            items(state.allTags, key = { "tag-$it" }) { tag ->
              FilterChip(
                selected = tag.equals(state.selectedTag, ignoreCase = true),
                onClick = { onTagSelected(if (tag.equals(state.selectedTag, ignoreCase = true)) null else tag) },
                label = { Text("#$tag") }
              )
            }
          }
        }
      }

      item(key = "privacy") {
        PrivacyBanner()
      }

      when {
        state.loading -> item(key = "loading") {
          Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }

        state.notes.isEmpty() && state.totalCount == 0 -> item(key = "empty") {
          EmptyState(
            title = stringResource(R.string.PetasosNotes__empty_title),
            body = stringResource(R.string.PetasosNotes__empty_body)
          )
        }

        state.notes.isEmpty() -> item(key = "no-results") {
          EmptyState(title = stringResource(R.string.PetasosNotes__no_results), body = null)
        }

        else -> items(state.notes, key = { it.note.id }) { item ->
          NoteCard(item = item, onClick = { onNoteClick(item.note.id) })
        }
      }
    }
  }
}

@Composable
private fun PrivacyBanner() {
  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer,
    shape = RoundedCornerShape(16.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = SignalIcons.Lock.imageVector,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(20.dp)
      )
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = stringResource(R.string.PetasosNotes__private_banner),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer
      )
    }
  }
}

@Composable
private fun NotesShortcut(
  icon: Int,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val view = LocalView.current
  Surface(
    modifier = modifier.clickable {
      PetasosMotion.haptic(view)
      onClick()
    },
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 14.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(28.dp)
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun EmptyState(title: String, body: String?) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 48.dp, horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Icon(
      painter = painterResource(R.drawable.symbol_note_24),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(48.dp)
    )
    Spacer(modifier = Modifier.height(16.dp))
    Text(text = title, style = MaterialTheme.typography.titleLarge)
    if (body != null) {
      Spacer(modifier = Modifier.height(8.dp))
      Text(text = body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteCard(item: NoteListItem, onClick: () -> Unit) {
  val note = item.note
  ElevatedCard(
    onClick = onClick,
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Text(
        text = note.title.ifBlank { stringResource(R.string.PetasosNotes__untitled) },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (note.body.isNotBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = note.body,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis
        )
      }

      if (item.links.isNotEmpty() || note.tags.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          item.links.take(3).forEach { link -> LinkPill(link) }
          note.tags.forEach { tag -> TagPill(tag) }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(
          R.string.PetasosNotes__edited,
          DateUtils.getRelativeTimeSpanString(note.dateModified, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        ),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
private fun LinkPill(link: PickerEntry) {
  Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
    Row(modifier = Modifier.padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
      AvatarImage(recipientId = link.reference.recipientId, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(text = link.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun TagPill(tag: String) {
  Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(50)) {
    Text(
      text = "#$tag",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onTertiaryContainer,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NoteEditorScreen(
  editor: EditorState,
  onClose: () -> Unit,
  onTitleChanged: (String) -> Unit,
  onBodyChanged: (String) -> Unit,
  onTagInputChanged: (String) -> Unit,
  onAddTags: () -> Unit,
  onRemoveTag: (String) -> Unit,
  onRemoveLink: (PickerEntry) -> Unit,
  onLinkClick: (PickerEntry) -> Unit,
  onShowPicker: () -> Unit,
  onSave: () -> Unit,
  onDelete: () -> Unit
) {
  val transparentFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent
  )

  Scaffold(
    topBar = {
      TopAppBar(
        title = {},
        navigationIcon = {
          IconButton(onClick = onClose) {
            Icon(
              imageVector = SignalIcons.ArrowStart.imageVector,
              contentDescription = stringResource(CoreUiR.string.DefaultTopAppBar__navigate_up_content_description)
            )
          }
        },
        actions = {
          val hasContent = editor.title.isNotBlank() || editor.body.isNotBlank()
          val isSaved = editor.noteId != null && !editor.dirty && editor.tagInput.isBlank()
          val saveView = LocalView.current
          TextButton(
            onClick = {
              PetasosMotion.haptic(saveView)
              onSave()
            },
            enabled = hasContent && !isSaved
          ) {
            Text(stringResource(if (hasContent && isSaved) R.string.PetasosNotes__saved else R.string.PetasosNotes__save))
          }
          if (editor.noteId != null || editor.title.isNotBlank() || editor.body.isNotBlank()) {
            IconButton(onClick = onDelete) {
              Icon(imageVector = SignalIcons.Trash.imageVector, contentDescription = stringResource(R.string.PetasosNotes__delete_note))
            }
          }
        }
      )
    }
  ) { padding ->
    Column(
      modifier = Modifier
        .padding(padding)
        .fillMaxSize()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 8.dp)
    ) {
      TextField(
        value = editor.title,
        onValueChange = onTitleChanged,
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.headlineSmall,
        placeholder = { Text(stringResource(R.string.PetasosNotes__title_hint), style = MaterialTheme.typography.headlineSmall) },
        colors = transparentFieldColors,
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next)
      )

      TextField(
        value = editor.body,
        onValueChange = onBodyChanged,
        modifier = Modifier
          .fillMaxWidth()
          .height(240.dp),
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(stringResource(R.string.PetasosNotes__body_hint)) },
        colors = transparentFieldColors,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
      )

      HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

      SectionLabel(stringResource(R.string.PetasosNotes__linked))
      FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        editor.links.forEach { link ->
          InputChip(
            selected = false,
            onClick = { onLinkClick(link) },
            label = { Text(link.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            avatar = { AvatarImage(recipientId = link.reference.recipientId, modifier = Modifier.size(24.dp)) },
            trailingIcon = {
              Icon(
                imageVector = SignalIcons.X.imageVector,
                contentDescription = stringResource(R.string.PetasosNotes__remove),
                modifier = Modifier
                  .size(18.dp)
                  .clickable { onRemoveLink(link) }
              )
            }
          )
        }
        AssistChip(
          onClick = onShowPicker,
          label = { Text(stringResource(R.string.PetasosNotes__link_person_or_chat)) },
          leadingIcon = { Icon(imageVector = SignalIcons.Plus.imageVector, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) }
        )
      }

      SectionLabel(stringResource(R.string.PetasosNotes__tags))
      FlowRow(
        modifier = Modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        editor.tags.forEach { tag ->
          InputChip(
            selected = false,
            onClick = { onRemoveTag(tag) },
            label = { Text("#$tag") },
            trailingIcon = {
              Icon(imageVector = SignalIcons.X.imageVector, contentDescription = stringResource(R.string.PetasosNotes__remove), modifier = Modifier.size(18.dp))
            }
          )
        }
      }
      OutlinedTextField(
        value = editor.tagInput,
        onValueChange = { value ->
          onTagInputChanged(value)
          if (value.endsWith(",")) onAddTags()
        },
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        placeholder = { Text(stringResource(R.string.PetasosNotes__add_tag_hint)) },
        leadingIcon = { Icon(painter = painterResource(R.drawable.symbol_tag_24), contentDescription = null) },
        trailingIcon = {
          if (editor.tagInput.isNotBlank()) {
            IconButton(onClick = onAddTags) {
              Icon(imageVector = SignalIcons.Plus.imageVector, contentDescription = stringResource(R.string.PetasosNotes__add_tag))
            }
          }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onAddTags() })
      )

      Spacer(modifier = Modifier.height(16.dp))
      Box(modifier = Modifier.padding(horizontal = 8.dp)) {
        PrivacyBanner()
      }
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

@Composable
private fun SectionLabel(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkPickerSheet(
  picker: PickerState,
  onDismiss: () -> Unit,
  onModeChanged: (PetasosNoteReference.Type) -> Unit,
  onQueryChanged: (String) -> Unit,
  onPick: (PickerEntry) -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = picker.mode == PetasosNoteReference.Type.CHAT,
          onClick = { onModeChanged(PetasosNoteReference.Type.CHAT) },
          label = { Text(stringResource(R.string.PetasosNotes__chats)) },
          leadingIcon = { Icon(imageVector = SignalIcons.Chat.imageVector, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
        FilterChip(
          selected = picker.mode == PetasosNoteReference.Type.PERSON,
          onClick = { onModeChanged(PetasosNoteReference.Type.PERSON) },
          label = { Text(stringResource(R.string.PetasosNotes__people)) },
          leadingIcon = { Icon(imageVector = SignalIcons.Person.imageVector, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
      }

      OutlinedTextField(
        value = picker.query,
        onValueChange = onQueryChanged,
        modifier = Modifier
          .fillMaxWidth()
          .padding(16.dp),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(R.string.PetasosNotes__search_people_and_chats)) },
        leadingIcon = { Icon(imageVector = SignalIcons.Search.imageVector, contentDescription = null) }
      )

      when {
        picker.loading -> Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }

        picker.results.isEmpty() -> Text(
          text = stringResource(R.string.PetasosNotes__nothing_found),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(24.dp)
        )

        else -> LazyColumn(modifier = Modifier.fillMaxWidth().height(420.dp)) {
          items(picker.results, key = { "${it.reference.type}-${it.reference.recipientId.toLong()}" }) { entry ->
            ListItem(
              modifier = Modifier.clickable { onPick(entry) },
              leadingContent = { AvatarImage(recipientId = entry.reference.recipientId, modifier = Modifier.size(40.dp)) },
              headlineContent = { Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              supportingContent = {
                Text(
                  text = if (entry.reference.type == PetasosNoteReference.Type.CHAT) stringResource(R.string.PetasosNotes__chat) else stringResource(R.string.PetasosNotes__person)
                )
              }
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

private fun Context.findHostActivity(): Activity? {
  var current = this
  while (current is ContextWrapper) {
    if (current is Activity) {
      return current
    }
    current = current.baseContext
  }
  return null
}
