/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import com.google.android.gms.maps.model.LatLng
import org.thoughtcrime.securesms.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Optional floating corner HUD with live turn-by-turn text while Petasos is in the background.
 * Requires [Settings.canDrawOverlays]. If overlays are denied (typical on GrapheneOS),
 * [start] is a no-op and the caller must use the journey FGS notification and/or PiP
 * instead — this service is never the only HUD.
 * Does not share location — display only.
 */
class JourneyNavHudService : Service(), LocationListener {

  companion object {
    private val TAG = Log.tag(JourneyNavHudService::class.java)

    const val EXTRA_DEST_LAT = "dest_lat"
    const val EXTRA_DEST_LON = "dest_lon"
    const val EXTRA_DEST_LABEL = "dest_label"
    const val EXTRA_RECIPIENT = "recipient_id"
    const val EXTRA_THREAD = "thread_id"
    const val EXTRA_JOURNEY_ID = "journey_id"

    private const val ACTION_STOP = "org.thoughtcrime.securesms.journey.HUD_STOP"
    private const val ACTION_UPDATE = "org.thoughtcrime.securesms.journey.HUD_UPDATE"
    private const val EXTRA_MANEUVER = "maneuver"
    private const val EXTRA_ETA = "eta"

    @Volatile
    private var running = false

    fun isRunning(): Boolean = running

    fun canDrawOverlays(context: Context): Boolean {
      return Settings.canDrawOverlays(context)
    }

    fun start(
      context: Context,
      destLat: Double,
      destLon: Double,
      destLabel: String,
      recipientId: String?,
      threadId: Long,
      journeyId: String
    ) {
      if (!canDrawOverlays(context)) {
        Log.w(TAG, "Overlay permission not granted; HUD not started")
        return
      }
      val intent = Intent(context, JourneyNavHudService::class.java).apply {
        putExtra(EXTRA_DEST_LAT, destLat)
        putExtra(EXTRA_DEST_LON, destLon)
        putExtra(EXTRA_DEST_LABEL, destLabel)
        putExtra(EXTRA_RECIPIENT, recipientId)
        putExtra(EXTRA_THREAD, threadId)
        putExtra(EXTRA_JOURNEY_ID, journeyId)
      }
      // Kept alive by JourneyTrackerService's FGS; overlay itself is not a foreground service.
      context.startService(intent)
    }

    fun stop(context: Context) {
      context.startService(Intent(context, JourneyNavHudService::class.java).setAction(ACTION_STOP))
    }

    /** Push a maneuver line from [JourneyActivity] when it has fresher turn data. */
    fun updateManeuver(context: Context, maneuver: String, etaMinutes: Int) {
      if (!running) return
      context.startService(
        Intent(context, JourneyNavHudService::class.java)
          .setAction(ACTION_UPDATE)
          .putExtra(EXTRA_MANEUVER, maneuver)
          .putExtra(EXTRA_ETA, etaMinutes)
      )
    }
  }

  private var windowManager: WindowManager? = null
  private var hudView: View? = null
  private var etaView: TextView? = null
  private var maneuverView: TextView? = null
  private var layoutParams: WindowManager.LayoutParams? = null

  private var destLat = 0.0
  private var destLon = 0.0
  private var destLabel = ""
  private var recipientId: String? = null
  private var threadId = -1L
  private var journeyId = ""
  private var steps: List<OsrmClient.Maneuver> = emptyList()
  private var stepIndex = 0
  private var lastRouteAt = 0L
  private var routePoints: List<LatLng> = emptyList()
  private var routeTotalMeters = 0.0
  private var routeDurationSeconds = 0.0

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        tearDown()
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_UPDATE -> {
        val maneuver = intent.getStringExtra(EXTRA_MANEUVER).orEmpty()
        val eta = intent.getIntExtra(EXTRA_ETA, -1)
        if (maneuver.isNotBlank()) {
          maneuverView?.text = maneuver
        }
        if (eta >= 0) {
          etaView?.text = getString(R.string.JourneyActivity__banner_eta_minutes, eta)
        }
        return START_STICKY
      }
    }

    if (!canDrawOverlays(this)) {
      stopSelf()
      return START_NOT_STICKY
    }

    destLat = intent?.getDoubleExtra(EXTRA_DEST_LAT, destLat) ?: destLat
    destLon = intent?.getDoubleExtra(EXTRA_DEST_LON, destLon) ?: destLon
    destLabel = intent?.getStringExtra(EXTRA_DEST_LABEL) ?: destLabel
    recipientId = intent?.getStringExtra(EXTRA_RECIPIENT) ?: recipientId
    threadId = intent?.getLongExtra(EXTRA_THREAD, threadId) ?: threadId
    journeyId = intent?.getStringExtra(EXTRA_JOURNEY_ID) ?: journeyId

    if (hudView == null) {
      attachHud()
      startLocationUpdates()
      fetchRoute()
    }
    running = true
    return START_STICKY
  }

  private fun attachHud() {
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    val view = LayoutInflater.from(this).inflate(R.layout.journey_nav_hud, null)
    etaView = view.findViewById(R.id.journey_hud_eta)
    maneuverView = view.findViewById(R.id.journey_hud_maneuver)
    etaView?.text = getString(R.string.JourneyTracker__calculating_eta)
    maneuverView?.text = getString(R.string.JourneyActivity__navigating)

    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
      @Suppress("DEPRECATION")
      WindowManager.LayoutParams.TYPE_PHONE
    }

    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      type,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
      PixelFormat.TRANSLUCENT
    ).apply {
      gravity = Gravity.TOP or Gravity.END
      x = 24
      y = 160
    }

    var dragX = 0
    var dragY = 0
    var startX = 0f
    var startY = 0f
    var moved = false
    view.setOnTouchListener { _, event ->
      when (event.action) {
        MotionEvent.ACTION_DOWN -> {
          dragX = params.x
          dragY = params.y
          startX = event.rawX
          startY = event.rawY
          moved = false
          true
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = (event.rawX - startX).toInt()
          val dy = (event.rawY - startY).toInt()
          if (dx * dx + dy * dy > 36) moved = true
          // TOP|END gravity: increasing x moves left from the right edge.
          params.x = (dragX - dx).coerceAtLeast(0)
          params.y = (dragY + dy).coerceAtLeast(0)
          try {
            windowManager?.updateViewLayout(view, params)
          } catch (_: Exception) {
          }
          true
        }
        MotionEvent.ACTION_UP -> {
          if (!moved) openJourney()
          true
        }
        else -> false
      }
    }

    layoutParams = params
    hudView = view
    try {
      windowManager?.addView(view, params)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to add overlay HUD", e)
      stopSelf()
    }
  }

  private fun openJourney() {
    val recipient = recipientId
    val intent = if (recipient != null && threadId >= 0) {
      Intent(this, JourneyActivity::class.java)
        .putExtra("recipient_id", recipient)
        .putExtra("thread_id", threadId)
        .putExtra("lat", destLat)
        .putExtra("lon", destLon)
        .putExtra("label", destLabel)
        .putExtra("journey_id", journeyId)
        .putExtra("watch_only", false)
    } else {
      Intent(this, JourneyActivity::class.java)
        .putExtra("lat", destLat)
        .putExtra("lon", destLon)
        .putExtra("label", destLabel)
        .putExtra("watch_only", false)
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
    startActivity(intent)
  }

  private fun startLocationUpdates() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    try {
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, this, Looper.getMainLooper())
      lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000L, 12f, this, Looper.getMainLooper())
    } catch (e: Exception) {
      Log.w(TAG, "HUD location updates failed", e)
    }
  }

  private fun fetchRoute(location: Location? = null) {
    SignalExecutors.BOUNDED.execute {
      try {
        val origin = location ?: lastKnownLocationForRouting() ?: return@execute
        if (!JourneyRouteEta.isUsableForRouting(origin)) return@execute
        val summary = OsrmClient.drivingRoute(
          origin.latitude,
          origin.longitude,
          destLat,
          destLon,
          withGeometry = true,
          withSteps = true
        )
        lastRouteAt = System.currentTimeMillis()
        steps = summary.steps
        stepIndex = 0
        routePoints = summary.geometryPolyline?.let { PolylineUtil.decode(it) }.orEmpty()
        routeTotalMeters = summary.distanceMeters
        routeDurationSeconds = summary.durationSeconds
        val first = summary.steps.firstOrNull()?.instruction
          ?: getString(R.string.JourneyActivity__navigating)
        runOnMain {
          etaView?.text = getString(R.string.JourneyActivity__banner_eta_minutes, summary.etaMinutes)
          maneuverView?.text = first
        }
      } catch (e: Exception) {
        Log.w(TAG, "HUD route failed", e)
      }
    }
  }

  private fun lastKnownLocationForRouting(): Location? {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      return null
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    val gps = try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (_: Exception) { null }
    return gps?.takeIf { JourneyRouteEta.isUsableForRouting(it) }
  }

  private fun runOnMain(block: () -> Unit) {
    android.os.Handler(Looper.getMainLooper()).post(block)
  }

  override fun onLocationChanged(location: Location) {
    val now = System.currentTimeMillis()
    val local = if (routePoints.size >= 2 && routeTotalMeters > 0 && routeDurationSeconds > 0) {
      JourneyRouteEta.progress(
        location.latitude,
        location.longitude,
        routePoints,
        routeTotalMeters,
        routeDurationSeconds
      )
    } else {
      null
    }
    if (local != null) {
      runOnMain {
        etaView?.text = getString(R.string.JourneyActivity__banner_eta_minutes, local.etaMinutes)
      }
    }
    val offRoute = local == null || local.distanceToRouteMeters > 250.0
    val intervalOk = lastRouteAt == 0L || now - lastRouteAt >= 60_000L
    if ((routePoints.size < 2 || offRoute) && intervalOk && JourneyRouteEta.isUsableForRouting(location)) {
      fetchRoute(location)
    }
    if (steps.isEmpty()) return
    while (stepIndex < steps.lastIndex) {
      val step = steps[stepIndex]
      val d = haversineMeters(location.latitude, location.longitude, step.locationLat, step.locationLon)
      if (d < 35) stepIndex++ else break
    }
    val current = steps.getOrNull(stepIndex) ?: return
    val remaining = haversineMeters(location.latitude, location.longitude, current.locationLat, current.locationLon)
    val distLabel = if (remaining >= 1000) String.format("%.1f km", remaining / 1000.0) else "${remaining.toInt()} m"
    maneuverView?.text = getString(R.string.JourneyActivity__next_maneuver, current.instruction, distLabel)
  }

  private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
      cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
      sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(a), sqrt(1 - a))
  }

  @Deprecated("Deprecated in Java")
  override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
  override fun onProviderEnabled(provider: String) = Unit
  override fun onProviderDisabled(provider: String) = Unit

  private fun tearDown() {
    running = false
    try {
      val lm = getSystemService(LOCATION_SERVICE) as LocationManager
      lm.removeUpdates(this)
    } catch (_: Exception) {
    }
    hudView?.let { view ->
      try {
        windowManager?.removeView(view)
      } catch (_: Exception) {
      }
    }
    hudView = null
  }

  override fun onDestroy() {
    tearDown()
    super.onDestroy()
  }
}
