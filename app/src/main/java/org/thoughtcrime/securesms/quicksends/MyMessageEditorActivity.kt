/*
 * Copyright 2026 Petasos contributors
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.quicksends

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.ComposeText
import org.thoughtcrime.securesms.conversation.MessageStyler
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.databaseprotos.BodyRangeList
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.util.MediaUtil
import android.text.SpannableString

/**
 * Compose and format a saved message the same way a chat composer does, and edit its image
 * with the chat image editor. The result stays a template until it is edited or deleted.
 */
class MyMessageEditorActivity : PassphraseRequiredActivity() {

  private var templateId: Long? = null
  private var image: ByteArray? = null
  private lateinit var body: ComposeText
  private lateinit var preview: ImageView

  private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      openEditor(uri)
    }
  }

  private val editImage = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val uri = result.data?.data
    if (result.resultCode != RESULT_OK || uri == null) {
      return@registerForActivityResult
    }
    lifecycleScope.launch {
      val bytes = withContext(Dispatchers.IO) { readImage(uri) }
      if (bytes == null) {
        Toast.makeText(this@MyMessageEditorActivity, R.string.QuickSend__image_failed, Toast.LENGTH_SHORT).show()
      } else {
        image = bytes
        showPreview()
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)
    setContentView(R.layout.my_message_editor)
    body = findViewById(R.id.my_message_body)
    preview = findViewById(R.id.my_message_image)
    val formatButtons = intArrayOf(
      R.id.edittext_bold,
      R.id.edittext_italic,
      R.id.edittext_strikethrough,
      R.id.edittext_monospace,
      R.id.edittext_spoiler,
      R.id.edittext_clear_formatting
    )
    formatButtons.forEach { id ->
      findViewById<View>(id).setOnClickListener { body.handleFormatText(id) }
    }
    findViewById<Button>(R.id.my_message_add_image).setOnClickListener { pickImage.launch("image/*") }
    findViewById<Button>(R.id.my_message_edit_image).setOnClickListener { editCurrentImage() }
    findViewById<Button>(R.id.my_message_remove_image).setOnClickListener {
      image = null
      showPreview()
    }
    findViewById<Button>(R.id.my_message_save).setOnClickListener { save() }

    val existing = intent.getLongExtra(EXTRA_TEMPLATE_ID, -1L)
    if (existing > 0 && savedInstanceState == null) {
      templateId = existing
      val template = SignalDatabase.quickSends.template(existing)
      if (template != null) {
        val ranges = template.bodyRanges?.let { encoded ->
          try {
            BodyRangeList.ADAPTER.decode(encoded)
          } catch (e: Exception) {
            null
          }
        }
        val styled = SpannableString(template.body)
        if (ranges != null) {
          MessageStyler.style(Any(), ranges, styled, false)
        }
        body.setDraftText(styled)
        image = template.image
        showPreview()
      }
    }
  }

  private fun editCurrentImage() {
    val bytes = image ?: return
    val uri = AppDependencies.blobs.forData(bytes).withMimeType(MediaUtil.IMAGE_JPEG).createForSingleSessionInMemory()
    editImage.launch(MyMessageImageEditorActivity.intent(this, uri))
  }

  private fun openEditor(uri: Uri) {
    editImage.launch(MyMessageImageEditorActivity.intent(this, uri))
  }

  private fun showPreview() {
    val bytes = image
    val edit = findViewById<Button>(R.id.my_message_edit_image)
    val remove = findViewById<Button>(R.id.my_message_remove_image)
    if (bytes == null) {
      preview.setImageDrawable(null)
      preview.visibility = View.GONE
      edit.visibility = View.GONE
      remove.visibility = View.GONE
      return
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    preview.setImageBitmap(bitmap)
    preview.visibility = View.VISIBLE
    edit.visibility = View.VISIBLE
    remove.visibility = View.VISIBLE
  }

  private fun save() {
    val text = body.textTrimmed?.toString().orEmpty()
    val ranges = QuickSendSender.encodeRanges(body.styling)
    val bytes = image
    if (text.isBlank() && bytes == null) {
      Toast.makeText(this, R.string.QuickSend__nothing_to_send, Toast.LENGTH_SHORT).show()
      return
    }
    SignalDatabase.quickSends.saveTemplate(templateId, text, ranges, bytes)
    finish()
  }

  private fun readImage(uri: Uri): ByteArray? {
    return try {
      contentResolver.openInputStream(uri)?.use { input ->
        val bytes = input.readBytes()
        if (bytes.size > MAX_IMAGE_BYTES) null else bytes
      }
    } catch (e: Exception) {
      null
    }
  }

  companion object {
    private const val EXTRA_TEMPLATE_ID = "my_message_template_id"
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

    fun createIntent(context: android.content.Context): android.content.Intent {
      return android.content.Intent(context, MyMessageEditorActivity::class.java)
    }

    fun editIntent(context: android.content.Context, templateId: Long): android.content.Intent {
      return createIntent(context).putExtra(EXTRA_TEMPLATE_ID, templateId)
    }
  }
}
