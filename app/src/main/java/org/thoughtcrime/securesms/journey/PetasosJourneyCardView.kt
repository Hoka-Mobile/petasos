/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import org.signal.core.ui.util.ViewUtil

/**
 * Compact client-side minimap + status for Petasos journey / shared-location bubbles.
 * Renders tiles on-device, then freezes to a static bitmap so RecyclerView stays smooth.
 */
class CollieJourneyCardView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

  private val mapHost: FrameLayout
  private val preview: ImageView
  private val statusView: TextView
  private var mapView: MapView? = null
  private var boundPayload: PetasosJourneyCodec.Payload? = null
  private var mapLifecycleStarted = false
  private var frozenKey: String? = null
  private var freezeAttemptKey: String? = null
  private var allowLiveTiles: Boolean = false
  private var loadTilesHint: TextView? = null
  private val freezeFallbackRunnable = Runnable {
    val key = freezeAttemptKey ?: return@Runnable
    val mv = mapView ?: return@Runnable
    if (frozenKey == key) return@Runnable
    mv.getMapAsync { map -> map.snapshot { bitmap -> freezeMap(key, bitmap) } }
  }

  var onCardClick: ((PetasosJourneyCodec.Payload) -> Unit)? = null
  var onUnresolvedAddressClick: (() -> Unit)? = null

  init {
    orientation = VERTICAL
    layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    val pad = ViewUtil.dpToPx(8)
    setPadding(pad, pad, pad, pad)

    mapHost = FrameLayout(context).apply {
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewUtil.dpToPx(160))
    }
    addView(mapHost)

    preview = ImageView(context).apply {
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
      scaleType = ImageView.ScaleType.CENTER_CROP
      visibility = GONE
    }
    mapHost.addView(preview)

    val scrim = View(context).apply {
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewUtil.dpToPx(72)
      ).also { it.gravity = Gravity.BOTTOM }
      setBackgroundResource(org.thoughtcrime.securesms.R.drawable.journey_card_scrim)
    }
    mapHost.addView(scrim)

    statusView = TextView(context).apply {
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).also {
        it.gravity = Gravity.BOTTOM
        val inset = ViewUtil.dpToPx(10)
        it.setMargins(inset, inset, inset, inset)
      }
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
      setTextColor(Color.WHITE)
      setShadowLayer(4f, 0f, 1f, Color.BLACK)
      gravity = Gravity.START
    }
    mapHost.addView(statusView)

    isClickable = true
    isFocusable = true
    setOnClickListener {
      boundPayload?.let { onCardClick?.invoke(it) } ?: onUnresolvedAddressClick?.invoke()
    }
  }

  fun bindUnresolvedAddress(address: String) {
    boundPayload = null
    visibility = VISIBLE
    mapHost.visibility = GONE
    destroyMap()
    // Keep a compact, readable prompt (no map, no network).
    if (statusView.parent != this) {
      (statusView.parent as? ViewGroup)?.removeView(statusView)
      val lp = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
      addView(statusView, lp)
    }
    statusView.setTextColor(Color.WHITE)
    // Use a dark chip so white text stays readable in both bubble themes.
    statusView.setBackgroundColor(Color.parseColor("#CC000000"))
    val inset = ViewUtil.dpToPx(10)
    statusView.setPadding(inset, inset, inset, inset)
    statusView.text = context.getString(org.thoughtcrime.securesms.R.string.JourneyCard__lookup_address, address)
  }

  @JvmOverloads
  fun bind(payload: PetasosJourneyCodec.Payload, allowLiveTiles: Boolean = false) {
    boundPayload = payload
    visibility = VISIBLE
    onUnresolvedAddressClick = null
    this.allowLiveTiles = allowLiveTiles
    mapHost.visibility = VISIBLE
    ensureLoadTilesHint()
    loadTilesHint?.visibility = if (allowLiveTiles) GONE else VISIBLE
    if (statusView.parent != mapHost) {
      (statusView.parent as? ViewGroup)?.removeView(statusView)
      val lp = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).also {
        it.gravity = Gravity.BOTTOM
        val inset = ViewUtil.dpToPx(10)
        it.setMargins(inset, inset, inset, inset)
      }
      statusView.layoutParams = lp
      statusView.setBackgroundColor(Color.TRANSPARENT)
      statusView.setPadding(0, 0, 0, 0)
      mapHost.addView(statusView)
    }
    statusView.setTextColor(Color.WHITE)
    statusView.text = PetasosJourneyCodec.statusLabel(payload.status, payload.etaMinutes)

    val key = freezeKey(payload)
    if (frozenKey == key && preview.drawable != null) {
      preview.visibility = VISIBLE
      mapView?.visibility = GONE
      return
    }

    frozenKey = null
    freezeAttemptKey = key
    removeCallbacks(freezeFallbackRunnable)
    preview.setImageBitmap(null)
    preview.visibility = GONE
    ensureMap()
    mapView?.visibility = VISIBLE
    mapView?.getMapAsync { googleMap ->
      googleMap.clearRoute()
      googleMap.clearMarkers()
      googleMap.uiSettings.setAllGesturesEnabled(false)
      googleMap.setMyLocationEnabled(false)
      val dest = LatLng(payload.destLat, payload.destLon)
      googleMap.addMarker(MarkerOptions().position(dest))
      if (payload.parkLat != null && payload.parkLon != null) {
        googleMap.addMarker(MarkerOptions().position(LatLng(payload.parkLat, payload.parkLon)))
      }
      googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(dest, 14f))
      // Wait for tiles to actually paint — a short fixed delay freezes a blank grid.
      googleMap.setOnMapLoadedCallback {
        if (freezeAttemptKey == key && frozenKey != key) {
          googleMap.snapshot { bitmap -> freezeMap(key, bitmap) }
        }
      }
      // Fallback if the loaded callback never fires (offline / slow network).
      postDelayed(freezeFallbackRunnable, 3_500)
    }
  }

  fun clear() {
    boundPayload = null
    onUnresolvedAddressClick = null
    frozenKey = null
    freezeAttemptKey = null
    removeCallbacks(freezeFallbackRunnable)
    preview.setImageBitmap(null)
    preview.visibility = GONE
    visibility = GONE
  }

  private fun freezeKey(payload: PetasosJourneyCodec.Payload): String {
    return listOf(
      payload.destLat,
      payload.destLon,
      payload.parkLat,
      payload.parkLon,
      payload.status.wire
    ).joinToString("|")
  }

  private fun freezeMap(key: String, bitmap: Bitmap?) {
    if (bitmap == null) return
    if (boundPayload == null || freezeKey(boundPayload!!) != key) return
    // Reject nearly-empty snapshots (gray grid before tiles arrive).
    if (!looksLikeRenderedMap(bitmap)) {
      if (freezeAttemptKey == key && frozenKey != key) {
        postDelayed(freezeFallbackRunnable, 1_200)
      }
      return
    }
    val mv = mapView ?: return
    removeCallbacks(freezeFallbackRunnable)
    preview.setImageBitmap(bitmap)
    preview.visibility = VISIBLE
    mv.visibility = GONE
    frozenKey = key
    loadTilesHint?.visibility = GONE
    // Tear down live map to free GL / tile loaders in the list.
    post {
      if (frozenKey == key) {
        destroyMap()
      }
    }
  }

  /**
   * Blank osmdroid frames are near-uniform light gray. Real tiles have roads/parks/contrast.
   * Skip the center cluster so the destination pin alone cannot fake a "rendered" map.
   */
  private fun looksLikeRenderedMap(bitmap: Bitmap): Boolean {
    if (bitmap.width < 16 || bitmap.height < 16) return false
    var colorful = 0
    var total = 0
    for (row in 0 until 4) {
      for (col in 0 until 4) {
        if (row in 1..2 && col in 1..2) continue
        val x = bitmap.width * (col * 2 + 1) / 8
        val y = bitmap.height * (row * 2 + 1) / 8
        val c = bitmap.getPixel(x, y)
        val r = (c shr 16) and 0xff
        val g = (c shr 8) and 0xff
        val b = c and 0xff
        total++
        val blankGrid = r in 220..250 && g in 220..250 && b in 220..250 &&
          kotlin.math.abs(r - g) < 10 && kotlin.math.abs(g - b) < 10
        if (!blankGrid) colorful++
      }
    }
    return colorful >= (total / 3).coerceAtLeast(2)
  }

  private fun ensureLoadTilesHint() {
    if (loadTilesHint != null) return
    val hint = TextView(context).apply {
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
      ).also {
        it.gravity = Gravity.CENTER
        val inset = ViewUtil.dpToPx(8)
        it.setMargins(inset, inset, inset, inset)
      }
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
      setTextColor(Color.WHITE)
      setBackgroundColor(Color.parseColor("#CC000000"))
      val pad = ViewUtil.dpToPx(8)
      setPadding(pad, pad, pad, pad)
      text = context.getString(org.thoughtcrime.securesms.R.string.JourneyCard__load_map_tiles)
      isClickable = true
      isFocusable = true
      setOnClickListener { enableLiveTiles() }
    }
    mapHost.addView(hint)
    loadTilesHint = hint
  }

  private fun enableLiveTiles() {
    if (allowLiveTiles) return
    allowLiveTiles = true
    loadTilesHint?.visibility = GONE
    val payload = boundPayload ?: return
    frozenKey = null
    destroyMap()
    bind(payload, allowLiveTiles = true)
  }

  private fun ensureMap() {
    if (mapView != null) return
    val mv = MapView(context, allowLiveTiles)
    mv.layoutParams = FrameLayout.LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      ViewGroup.LayoutParams.MATCH_PARENT
    )
    mv.setMultiTouchControls(false)
    mv.isClickable = false
    mv.isFocusable = false
    mapHost.addView(mv, 0)
    mapView = mv
    if (!mapLifecycleStarted) {
      mv.onCreate(null)
      mv.onResume()
      mapLifecycleStarted = true
    }
  }

  private fun destroyMap() {
    val mv = mapView ?: return
    try {
      mv.onPause()
      mv.onDestroy()
    } catch (_: Exception) {
    }
    mapHost.removeView(mv)
    mapView = null
    mapLifecycleStarted = false
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    mapView?.let {
      if (!mapLifecycleStarted) {
        it.onCreate(null)
        mapLifecycleStarted = true
      }
      it.onResume()
    }
  }

  override fun onDetachedFromWindow() {
    removeCallbacks(freezeFallbackRunnable)
    mapView?.onPause()
    super.onDetachedFromWindow()
  }
}
