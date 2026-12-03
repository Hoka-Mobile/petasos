/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.osm

import android.content.res.ColorStateList
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import org.thoughtcrime.securesms.util.DynamicTheme

/**
 * Download / manage NZ offline OSM tiles for in-app directions on GrapheneOS.
 */
class OfflineMapsActivity : AppCompatActivity() {

  companion object {
    private val TAG = Log.tag(OfflineMapsActivity::class.java)
  }

  private val dynamicTheme: DynamicTheme = DynamicNoActionBarTheme()
  private lateinit var status: TextView
  private lateinit var progress: TextView
  private lateinit var downloadAuckland: MaterialButton
  private lateinit var downloadNz: MaterialButton
  private lateinit var cancel: MaterialButton
  private lateinit var delete: MaterialButton
  private lateinit var offlineOnly: MaterialSwitch

  override fun onCreate(savedInstanceState: Bundle?) {
    dynamicTheme.onCreate(this)
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_offline_maps)

    val toolbar = findViewById<MaterialToolbar>(R.id.offline_maps_toolbar)
    setSupportActionBar(toolbar)
    supportActionBar?.setDisplayHomeAsUpEnabled(true)
    toolbar.setNavigationOnClickListener { finish() }

    val root = findViewById<View>(R.id.offline_maps_root)
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
      val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
      v.updatePadding(top = bars.top, bottom = bars.bottom)
      insets
    }
    ViewCompat.requestApplyInsets(root)

    status = findViewById(R.id.offline_maps_status)
    progress = findViewById(R.id.offline_maps_progress)
    downloadAuckland = findViewById(R.id.offline_maps_download_auckland)
    downloadNz = findViewById(R.id.offline_maps_download)
    cancel = findViewById(R.id.offline_maps_cancel)
    delete = findViewById(R.id.offline_maps_delete)
    offlineOnly = findViewById(R.id.offline_maps_offline_only)

    findViewById<TextView>(R.id.offline_maps_note).text = getString(R.string.OfflineMaps__graphene_note)

    offlineOnly.isChecked = OfflineMapStore.preferOfflineOnly()
    offlineOnly.setOnCheckedChangeListener { _, checked ->
      OfflineMapStore.setPreferOfflineOnly(checked)
    }

    downloadAuckland.setOnClickListener { startDownload(OfflineMapRegion.AUCKLAND) }
    downloadNz.setOnClickListener { startDownload(OfflineMapRegion.NEW_ZEALAND) }

    cancel.setOnClickListener {
      OfflineMapDownloader.cancel()
      progress.text = getString(R.string.OfflineMaps__cancelling)
    }

    delete.setOnClickListener {
      OfflineMapDownloader.cancel()
      OfflineMapStore.deleteAll(this)
      refreshStatus()
    }

    refreshStatus()
    if (OfflineMapDownloader.isRunning()) {
      setDownloadingUi(true)
    }
  }

  private fun startDownload(region: OfflineMapRegion) {
    if (OfflineMapDownloader.isRunning()) return
    setDownloadingUi(true)
    progress.text = getString(R.string.OfflineMaps__download_progress_detail, 0, 0, 0)
    OfflineMapDownloader.download(
      context = this,
      region = region,
      onProgress = { pct, saved, total ->
        runOnUiThread {
          progress.text = getString(R.string.OfflineMaps__download_progress_detail, pct, saved, total)
        }
      },
      onDone = { ok, saved, bytes ->
        runOnUiThread {
          setDownloadingUi(false)
          if (!ok) {
            status.text = if (saved == 0) {
              getString(R.string.OfflineMaps__failed)
            } else {
              getString(R.string.OfflineMaps__incomplete, saved)
            }
          } else {
            Log.i(TAG, "${region.id} pack ready: $saved tiles / $bytes bytes")
          }
          refreshStatus()
        }
      }
    )
  }

  private fun setDownloadingUi(downloading: Boolean) {
    downloadAuckland.isEnabled = !downloading
    downloadNz.isEnabled = !downloading
    cancel.visibility = if (downloading) View.VISIBLE else View.GONE
    progress.visibility = if (downloading) View.VISIBLE else View.GONE
    delete.isEnabled = !downloading && OfflineMapStore.isAnyPackReady(this)
  }

  private fun refreshStatus() {
    val auckland = OfflineMapStore.isRegionReady(OfflineMapRegion.AUCKLAND)
    val nz = OfflineMapStore.isRegionReady(OfflineMapRegion.NEW_ZEALAND)
    val mb = OfflineMapStore.approximateBytes() / (1024.0 * 1024.0)
    val sizeSuffix = if (mb > 0.1) String.format(" (≈%.0f MB)", mb) else ""
    status.text = when {
      auckland && nz -> getString(R.string.OfflineMaps__downloaded_both) + sizeSuffix
      auckland -> getString(R.string.OfflineMaps__downloaded_auckland) + sizeSuffix
      nz -> getString(R.string.OfflineMaps__downloaded) + sizeSuffix
      else -> getString(R.string.OfflineMaps__not_downloaded)
    }
    delete.isEnabled = !OfflineMapDownloader.isRunning() && (auckland || nz)
    styleRegionButtons(auckland, nz)
  }

  private fun styleRegionButtons(aucklandReady: Boolean, nzReady: Boolean) {
    if (aucklandReady) {
      downloadAuckland.text = getString(R.string.OfflineMaps__auckland_ready)
      downloadAuckland.isEnabled = !OfflineMapDownloader.isRunning() && false
      applyButtonEmphasis(downloadAuckland, primary = false)
    } else {
      downloadAuckland.text = getString(R.string.OfflineMaps__download_auckland)
      applyButtonEmphasis(downloadAuckland, primary = true)
    }
    applyButtonEmphasis(downloadNz, primary = aucklandReady && !nzReady)
  }

  private fun applyButtonEmphasis(button: MaterialButton, primary: Boolean) {
    val primaryColor = colorAttr(com.google.android.material.R.attr.colorPrimary)
    val onPrimary = colorAttr(com.google.android.material.R.attr.colorOnPrimary)
    val outline = colorAttr(com.google.android.material.R.attr.colorOutline)
    val onSurface = colorAttr(com.google.android.material.R.attr.colorOnSurface)
    if (primary) {
      button.strokeWidth = 0
      button.backgroundTintList = ColorStateList.valueOf(primaryColor)
      button.setTextColor(onPrimary)
    } else {
      button.strokeWidth = (resources.displayMetrics.density * 1).toInt().coerceAtLeast(1)
      button.strokeColor = ColorStateList.valueOf(outline)
      button.backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
      button.setTextColor(onSurface)
    }
  }

  private fun colorAttr(attr: Int): Int {
    val tv = TypedValue()
    theme.resolveAttribute(attr, tv, true)
    return if (tv.resourceId != 0) {
      getColor(tv.resourceId)
    } else {
      tv.data
    }
  }

  override fun onResume() {
    super.onResume()
    dynamicTheme.onResume(this)
  }
}
