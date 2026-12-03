/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Rational
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.permissions.Permissions
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.DynamicNoActionBarTheme
import org.thoughtcrime.securesms.util.DynamicTheme
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Fully in-app NZ driving directions on the OSM/osmdroid shim (GrapheneOS-friendly).
 * No third-party maps app is launched — route planning and live turn-by-turn stay here.
 * Shares ETA only via [JourneyTrackerService] — never the driver's live pin.
 */
class JourneyActivity : AppCompatActivity(), LocationListener {

  companion object {
    private val TAG = Log.tag(JourneyActivity::class.java)

    private const val EXTRA_RECIPIENT = "recipient_id"
    private const val EXTRA_THREAD = "thread_id"
    private const val EXTRA_LAT = "lat"
    private const val EXTRA_LON = "lon"
    private const val EXTRA_LABEL = "label"
    private const val EXTRA_WATCH_ONLY = "watch_only"
    private const val EXTRA_ETA = "eta"
    private const val EXTRA_JOURNEY_ID = "journey_id"
    private const val EXTRA_STATUS = "status"

    /** Auto-arrive once the driver has been within this radius for [ARRIVE_HOLD_MS]. */
    private const val ARRIVE_RADIUS_M = JourneyArrivalLogic.DEFAULT_ARRIVE_RADIUS_M
    private const val ARRIVE_HOLD_MS = 5_000L
    private const val REROUTE_INTERVAL_MS = 60_000L

    /** Heading-up nav zoom (shim adds +2 vs Google Maps levels). */
    private const val NAV_ZOOM = 17.5f
    private const val PIP_NAV_ZOOM = 16.5f
    /** Fake tilt passed to the osmdroid look-ahead offset (0–67.5). */
    private const val NAV_TILT = 58f
    /**
     * Mild perspective only — aggressive rotationX clips osmdroid's tile grid so the map
     * can look like a single tile. Heading-up + look-ahead carry most of the 2.5D feel.
     */
    private const val NAV_PERSPECTIVE_DEG = 28f
    private const val PIP_PERSPECTIVE_DEG = 0f
    /** Look-ahead distance along bearing so the camera target sits ahead of the car. */
    private const val NAV_LOOKAHEAD_M = 110.0

    @JvmStatic
    @JvmOverloads
    fun openForDrive(
      context: Context,
      recipientId: RecipientId,
      threadId: Long,
      lat: Double,
      lon: Double,
      label: String,
      journeyId: String? = null
    ) {
      context.startActivity(
        Intent(context, JourneyActivity::class.java)
          .putExtra(EXTRA_RECIPIENT, recipientId.serialize())
          .putExtra(EXTRA_THREAD, threadId)
          .putExtra(EXTRA_LAT, lat)
          .putExtra(EXTRA_LON, lon)
          .putExtra(EXTRA_LABEL, label)
          .putExtra(EXTRA_JOURNEY_ID, journeyId)
          .putExtra(EXTRA_WATCH_ONLY, false)
      )
    }

    @JvmStatic
    @JvmOverloads
    fun openEtaWatch(
      context: Context,
      lat: Double,
      lon: Double,
      label: String,
      etaMinutes: Int,
      status: String? = null,
      parkLat: Double? = null,
      parkLon: Double? = null
    ) {
      context.startActivity(
        Intent(context, JourneyActivity::class.java)
          .putExtra(EXTRA_LAT, lat)
          .putExtra(EXTRA_LON, lon)
          .putExtra(EXTRA_LABEL, label)
          .putExtra(EXTRA_ETA, etaMinutes)
          .putExtra(EXTRA_STATUS, status)
          .apply {
            if (parkLat != null) putExtra("park_lat", parkLat)
            if (parkLon != null) putExtra("park_lon", parkLon)
          }
          .putExtra(EXTRA_WATCH_ONLY, true)
      )
    }
  }

  private val dynamicTheme: DynamicTheme = DynamicNoActionBarTheme()

  private lateinit var mapView: MapView
  private lateinit var addressView: TextView
  private lateinit var etaView: TextView
  private lateinit var bannerEtaView: TextView
  private lateinit var maneuverView: TextView
  private lateinit var turnBanner: View
  private lateinit var previewActions: View
  private lateinit var startButton: MaterialButton
  private lateinit var exitButton: MaterialButton
  private lateinit var arrivedButton: MaterialButton
  private lateinit var parkButton: MaterialButton
  private lateinit var cancelButton: MaterialButton
  private lateinit var sheet: View
  private lateinit var root: View
  private lateinit var myLocationButton: FloatingActionButton
  private lateinit var sheetBehavior: BottomSheetBehavior<*>
  private lateinit var privacyNoteView: TextView
  private var sheetBasePaddingBottom = 0
  private var statusBarInset = 0
  private var navBarInset = 0

  private var googleMap: GoogleMap? = null
  private var destLat = 0.0
  private var destLon = 0.0
  private var destLabel = ""
  private var journeyId: String = UUID.randomUUID().toString()
  private var recipientId: RecipientId? = null
  private var threadId = -1L
  private var watchOnly = false
  private var navigating = false
  private var awaitingGpsForPreview = false
  private var steps: List<OsrmClient.Maneuver> = emptyList()
  private var stepIndex = 0
  private var lastRouteAt = 0L
  private var withinArriveRadiusSince = 0L
  private var nearDestination = false
  private var lastEtaMinutes = -1
  private var lastRouteDistanceMeters = Double.POSITIVE_INFINITY
  private var routePoints: List<LatLng> = emptyList()
  private var routeTotalMeters = 0.0
  private var routeDurationSeconds = 0.0
  private var overlayPrompted = false
  private var lastNavBearing = 0f
  private var confirmingArrival = false
  private var inPipMode = false

  override fun onCreate(savedInstanceState: Bundle?) {
    dynamicTheme.onCreate(this)
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_journey)

    destLat = intent.getDoubleExtra(EXTRA_LAT, 0.0)
    destLon = intent.getDoubleExtra(EXTRA_LON, 0.0)
    destLabel = intent.getStringExtra(EXTRA_LABEL).orEmpty()
    watchOnly = intent.getBooleanExtra(EXTRA_WATCH_ONLY, false)
    threadId = intent.getLongExtra(EXTRA_THREAD, -1)
    journeyId = intent.getStringExtra(EXTRA_JOURNEY_ID)?.takeIf { it.isNotBlank() }
      ?: JourneyTrackerService.activeJourneyId
      ?: UUID.randomUUID().toString()
    intent.getStringExtra(EXTRA_RECIPIENT)?.let { recipientId = RecipientId.from(it) }

    root = findViewById(R.id.journey_root)
    mapView = findViewById(R.id.journey_map)
    sheet = findViewById(R.id.journey_sheet)
    addressView = findViewById(R.id.journey_address)
    etaView = findViewById(R.id.journey_eta)
    bannerEtaView = findViewById(R.id.journey_banner_eta)
    maneuverView = findViewById(R.id.journey_maneuver)
    turnBanner = findViewById(R.id.journey_turn_banner)
    previewActions = findViewById(R.id.journey_preview_actions)
    startButton = findViewById(R.id.journey_start)
    exitButton = findViewById(R.id.journey_exit)
    arrivedButton = findViewById(R.id.journey_arrived)
    parkButton = findViewById(R.id.journey_park)
    cancelButton = findViewById(R.id.journey_cancel)
    privacyNoteView = findViewById(R.id.journey_privacy_note)
    myLocationButton = findViewById(R.id.journey_my_location)
    sheetBasePaddingBottom = sheet.paddingBottom
    sheetBehavior = BottomSheetBehavior.from(sheet).apply {
      isHideable = false
      isDraggable = true
      skipCollapsed = false
      isFitToContents = true
      addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
        override fun onStateChanged(bottomSheet: View, newState: Int) {
          updateMapPaddingForChrome()
        }
        override fun onSlide(bottomSheet: View, slideOffset: Float) {
          updateMapPaddingForChrome()
        }
      })
    }
    applySystemInsets()
    myLocationButton.setOnClickListener {
      if (googleMap?.animateToMyLocation() != true) {
        currentLocation()?.let { loc ->
          googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 16f))
        }
      }
    }

    addressView.text = destLabel.ifBlank { String.format("%.5f, %.5f", destLat, destLon) }
    val watchStatus = intent.getStringExtra(EXTRA_STATUS)?.let { PetasosJourneyCodec.Status.fromWire(it) }
    findViewById<TextView>(R.id.journey_title).text = watchTitle(watchStatus)

    if (watchOnly) {
      startButton.visibility = View.GONE
      arrivedButton.visibility = View.GONE
      parkButton.visibility = View.GONE
      cancelButton.visibility = View.GONE
      turnBanner.visibility = View.GONE
      previewActions.visibility = View.VISIBLE
      exitButton.visibility = View.VISIBLE
      exitButton.text = getString(R.string.JourneyActivity__close)
      exitButton.setOnClickListener { finish() }
      myLocationButton.visibility = View.GONE
      val eta = intent.getIntExtra(EXTRA_ETA, -1)
      etaView.text = when (watchStatus) {
        PetasosJourneyCodec.Status.ARRIVED -> getString(R.string.JourneyTracker__arrived)
        PetasosJourneyCodec.Status.PARKED -> getString(R.string.JourneyActivity__parked_nearby)
        PetasosJourneyCodec.Status.WAITING -> getString(R.string.JourneyActivity__waiting_to_start)
        PetasosJourneyCodec.Status.CANCELLED -> getString(R.string.JourneyActivity__journey_cancelled)
        PetasosJourneyCodec.Status.ENROUTE -> if (eta > 0) {
          getString(R.string.JourneyTracker__eta_minutes, eta)
        } else {
          getString(R.string.JourneyTracker__calculating_eta)
        }
        null -> if (eta > 0) {
          getString(R.string.JourneyTracker__eta_minutes, eta)
        } else {
          getString(R.string.JourneyTracker__calculating_eta)
        }
      }
      privacyNoteView.text = getString(R.string.JourneyActivity__watch_privacy_note)
    } else {
      exitButton.setOnClickListener { finish() }
      startButton.setOnClickListener { onStartRoute() }
      arrivedButton.setOnClickListener { confirmArrival() }
      parkButton.setOnClickListener { confirmArrival() }
      cancelButton.setOnClickListener { cancelJourney() }
      if (JourneyTrackerService.activeJourneyId != null) {
        showNavigatingChrome()
        navigating = true
        maneuverView.text = getString(R.string.JourneyActivity__navigating)
        turnBanner.visibility = View.VISIBLE
        val eta = JourneyTrackerService.lastEtaMinutes
        if (eta > 0) {
          lastEtaMinutes = eta
          setEtaChrome(
            getString(R.string.JourneyTracker__eta_minutes, eta),
            compactEta = getString(R.string.JourneyActivity__banner_eta_minutes, eta)
          )
        }
        applyDrivingPerspective(true)
        ensureFloatingDirections()
      }
    }

    mapView.onCreate(savedInstanceState)
    mapView.getMapAsync { map ->
      googleMap = map
      val dest = LatLng(destLat, destLon)
      map.clearMarkers()
      map.addMarker(MarkerOptions().position(dest))
      val parkLat = if (intent.hasExtra("park_lat")) intent.getDoubleExtra("park_lat", destLat) else null
      val parkLon = if (intent.hasExtra("park_lon")) intent.getDoubleExtra("park_lon", destLon) else null
      if (parkLat != null && parkLon != null) {
        map.addMarker(MarkerOptions().position(LatLng(parkLat, parkLon)))
      }
      map.moveCamera(CameraUpdateFactory.newLatLngZoom(dest, 14f))
      sheet.post { updateMapPaddingForChrome() }
      if (!watchOnly) {
        if (navigating) {
          // Re-opened mid-trip: resume GPS follow + route (don't leave UI stuck on Arrived-only).
          resumeActiveNavigation()
        } else {
          requestPreviewRoute()
        }
      }
    }
  }

  private fun resumeActiveNavigation() {
    Permissions.with(this)
      .request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
      .ifNecessary()
      .onAllGranted {
        googleMap?.setMyLocationEnabled(true)
        startLocationUpdates()
        val origin = currentLocation()
        if (origin != null) {
          animateNavCamera(origin)
          if (JourneyRouteEta.isUsableForRouting(origin)) {
            fetchAndDrawRoute(origin, updateManeuver = true)
          }
        } else {
          awaitingGpsForPreview = false
          etaView.text = getString(R.string.JourneyActivity__getting_gps)
        }
      }
      .execute()
  }

  /** Ask for location if needed, then fetch an in-app OSRM preview (never opens another app). */
  private fun requestPreviewRoute() {
    Permissions.with(this)
      .request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
      .ifNecessary()
      .onAllGranted {
        etaView.text = getString(R.string.JourneyActivity__getting_gps)
        val origin = currentLocation()
        if (origin != null && JourneyRouteEta.isUsableForRouting(origin)) {
          fetchAndDrawRoute(origin, updateManeuver = true)
        } else {
          awaitingGpsForPreview = true
          startLocationUpdates()
        }
      }
      .onAnyDenied {
        etaView.text = getString(R.string.JourneyActivity__location_permission_required)
      }
      .execute()
  }

  private fun fetchAndDrawRoute(origin: Location, updateManeuver: Boolean) {
    SignalExecutors.BOUNDED.execute {
      try {
        val summary = OsrmClient.drivingRoute(
          origin.latitude,
          origin.longitude,
          destLat,
          destLon,
          withGeometry = true,
          withSteps = true
        )
        val points = summary.geometryPolyline?.let { PolylineUtil.decode(it) }.orEmpty()
        lastRouteAt = System.currentTimeMillis()
        runOnUiThread {
          steps = summary.steps
          stepIndex = 0
          lastEtaMinutes = summary.etaMinutes
          lastRouteDistanceMeters = summary.distanceMeters
          routePoints = points
          routeTotalMeters = summary.distanceMeters
          routeDurationSeconds = summary.durationSeconds
          setEtaChrome(
            getString(
              R.string.JourneyActivity__eta_distance,
              summary.etaMinutes,
              (summary.distanceMeters / 1000.0)
            ),
            compactEta = getString(R.string.JourneyActivity__banner_eta_minutes, summary.etaMinutes)
          )
          if (points.isNotEmpty()) {
            googleMap?.setRoute(points, Color.parseColor("#FF1565C0"))
            if (!navigating) {
              googleMap?.zoomToRoute(points)
            }
          }
          if (updateManeuver && summary.steps.isNotEmpty()) {
            if (navigating) {
              turnBanner.visibility = View.VISIBLE
              maneuverView.text = summary.steps.first().instruction
              publishManeuver(summary.steps.first().instruction, summary.etaMinutes)
            }
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Route preview failed", e)
        runOnUiThread {
          etaView.text = getString(R.string.JourneyActivity__route_unavailable)
        }
      }
    }
  }

  private fun currentLocation(): Location? {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      return null
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    return lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
      ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
      ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
  }

  private fun onStartRoute() {
    val recipient = recipientId
    if (recipient == null || threadId < 0) {
      finish()
      return
    }

    Permissions.with(this)
      .request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
      .ifNecessary()
      .onAllGranted {
        JourneyTrackerService.start(this, recipient, threadId, destLat, destLon, destLabel, journeyId)
        showNavigatingChrome()
        setEtaChrome(getString(R.string.JourneyTracker__calculating_eta))
        maneuverView.text = getString(R.string.JourneyActivity__navigating)
        navigating = true
        awaitingGpsForPreview = false
        googleMap?.setMyLocationEnabled(true)
        applyDrivingPerspective(true)
        startLocationUpdates()
        ensureFloatingDirections()
        updatePipParams()
        // Keep directions entirely in this activity — do not hand off to any other app.
        val origin = currentLocation()
        if (origin != null && JourneyRouteEta.isUsableForRouting(origin)) {
          fetchAndDrawRoute(origin, updateManeuver = true)
          animateNavCamera(origin)
        } else {
          setEtaChrome(getString(R.string.JourneyActivity__getting_gps))
        }
      }
      .onAnyDenied {
        etaView.text = getString(R.string.JourneyActivity__location_permission_required)
      }
      .execute()
  }

  private fun showNavigatingChrome() {
    previewActions.visibility = View.GONE
    startButton.visibility = View.GONE
    exitButton.visibility = View.GONE
    arrivedButton.visibility = View.VISIBLE
    parkButton.visibility = View.GONE
    cancelButton.visibility = View.VISIBLE
    turnBanner.visibility = View.VISIBLE
    updateConfirmArrivalChrome()
    turnBanner.post { updateMapPaddingForChrome() }
    sheet.post { updateMapPaddingForChrome() }
  }

  private fun updateConfirmArrivalChrome() {
    if (!navigating || watchOnly) return
    arrivedButton.visibility = View.VISIBLE
    arrivedButton.text = getString(R.string.JourneyActivity__confirm_arrival)
    privacyNoteView.text = getString(
      if (nearDestination) R.string.JourneyActivity__near_destination
      else R.string.JourneyActivity__privacy_note
    )
  }

  private fun setEtaChrome(sheetText: String, compactEta: String? = null) {
    etaView.text = sheetText
    bannerEtaView.text = compactEta ?: sheetText
  }

  /** Perspective foreshortening + heading-up framing so distant streets fall away toward a horizon. */
  private fun applyDrivingPerspective(active: Boolean) {
    mapView.post {
      if (!active || watchOnly) {
        mapView.animate().rotationX(0f).setDuration(180).start()
        mapView.cameraDistance = 8f * resources.displayMetrics.density * 160f
        return@post
      }
      if (mapView.width == 0 || mapView.height == 0) {
        mapView.post { applyDrivingPerspective(true) }
        return@post
      }
      val density = resources.displayMetrics.density
      // Larger cameraDistance = gentler foreshortening; keeps side tiles on-screen.
      mapView.cameraDistance = density * 22000f
      mapView.pivotX = mapView.width / 2f
      mapView.pivotY = mapView.height * 0.88f
      mapView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
      val tilt = if (inPipMode) PIP_PERSPECTIVE_DEG else NAV_PERSPECTIVE_DEG
      mapView.animate().rotationX(tilt).setDuration(260).withEndAction {
        mapView.invalidate()
      }.start()
    }
  }

  private fun updateMapPaddingForChrome() {
    if (inPipMode) {
      googleMap?.setPadding(0, 0, 0, 0)
      return
    }
    val top = if (turnBanner.visibility == View.VISIBLE) {
      (turnBanner.bottom).coerceAtLeast(statusBarInset + dp(96))
    } else {
      statusBarInset + dp(24)
    }
    val bottom = if (sheet.visibility == View.VISIBLE && ::root.isInitialized && root.height > 0) {
      (root.height - sheet.top).coerceAtLeast(dp(180) + navBarInset)
    } else if (sheet.visibility == View.VISIBLE) {
      sheet.height.coerceAtLeast(dp(180)) + navBarInset
    } else {
      dp(24) + navBarInset
    }
    googleMap?.setPadding(dp(12), top, dp(12), bottom)
  }

  private fun applySystemInsets() {
    ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
      val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
      statusBarInset = bars.top
      navBarInset = bars.bottom
      turnBanner.updatePadding(top = turnBanner.paddingTop)
      val bannerLp = turnBanner.layoutParams as? android.view.ViewGroup.MarginLayoutParams
      bannerLp?.topMargin = bars.top + dp(12)
      turnBanner.layoutParams = bannerLp
      sheet.updatePadding(bottom = sheetBasePaddingBottom + bars.bottom)
      updateMapPaddingForChrome()
      insets
    }
    ViewCompat.requestApplyInsets(root)
  }

  private fun watchTitle(status: PetasosJourneyCodec.Status?): String {
    if (!watchOnly) return getString(R.string.JourneyActivity__drive_to_destination)
    return when (status) {
      PetasosJourneyCodec.Status.CANCELLED -> getString(R.string.JourneyActivity__journey_cancelled)
      PetasosJourneyCodec.Status.ARRIVED -> getString(R.string.JourneyTracker__arrived)
      PetasosJourneyCodec.Status.PARKED -> getString(R.string.JourneyActivity__parked_nearby)
      else -> getString(R.string.JourneyActivity__incoming_eta)
    }
  }

  private fun publishManeuver(maneuver: String, etaMinutes: Int) {
    JourneyNavHudService.updateManeuver(this, maneuver, etaMinutes)
    JourneyTrackerService.updateLiveHud(this, maneuver, etaMinutes)
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun updatePipParams() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !navigating || watchOnly) return
    try {
      setPictureInPictureParams(buildPipParams())
    } catch (e: Exception) {
      Log.w(TAG, "Could not update PiP params", e)
    }
  }

  private fun buildPipParams(): PictureInPictureParams {
    val builder = PictureInPictureParams.Builder()
      .setAspectRatio(Rational(9, 16))
    val hint = Rect()
    if (mapView.getGlobalVisibleRect(hint) && !hint.isEmpty) {
      builder.setSourceRectHint(hint)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      builder.setAutoEnterEnabled(true)
      builder.setSeamlessResizeEnabled(true)
    }
    return builder.build()
  }

  private fun ensureFloatingDirections() {
    if (JourneyNavHudService.canDrawOverlays(this)) {
      JourneyNavHudService.start(
        this,
        destLat,
        destLon,
        destLabel,
        recipientId?.serialize(),
        threadId,
        journeyId
      )
      return
    }
    // GrapheneOS commonly denies SYSTEM_ALERT_WINDOW. Never send the user to overlay
    // settings. Directions stay in this activity, PiP, and the ongoing FGS notification.
    if (!overlayPrompted) {
      overlayPrompted = true
      Snackbar.make(root, R.string.JourneyActivity__directions_in_notification, Snackbar.LENGTH_LONG)
        .setAnchorView(sheet)
        .show()
    }
  }

  private fun cancelJourney() {
    applyDrivingPerspective(false)
    stopLocationUpdates()
    JourneyNavHudService.stop(this)
    JourneyTrackerService.cancel(this)
    finish()
  }

  /** Confirm arrival: send status + client-rendered parking minimap JPEG (Signal-readable). */
  private fun confirmArrival() {
    if (confirmingArrival) return
    Permissions.with(this)
      .request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
      .ifNecessary()
      .onAllGranted {
        val loc = currentLocation()
        val parkLat = loc?.latitude ?: destLat
        val parkLon = loc?.longitude ?: destLon
        googleMap?.addMarker(MarkerOptions().position(LatLng(parkLat, parkLon)))
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(parkLat, parkLon), 16f))
        confirmingArrival = true
        etaView.text = getString(R.string.JourneyActivity__parked_nearby)
        googleMap?.snapshot { bitmap ->
          if (bitmap == null) {
            confirmingArrival = false
            JourneyTrackerService.markParked(this, parkLat, parkLon)
            stopLocationUpdates()
            JourneyNavHudService.stop(this)
            finish()
            return@snapshot
          }
          val blob = org.signal.core.util.bitmaps.BitmapUtil.toByteArray(bitmap)
            ?: run {
              confirmingArrival = false
              JourneyTrackerService.markParked(this, parkLat, parkLon)
              stopLocationUpdates()
              JourneyNavHudService.stop(this)
              finish()
              return@snapshot
            }
          val uri = org.thoughtcrime.securesms.dependencies.AppDependencies.blobs
            .forData(blob)
            .withMimeType(org.thoughtcrime.securesms.util.MediaUtil.IMAGE_JPEG)
            .createForSingleSessionInMemory()
          JourneyNavHudService.stop(this)
          JourneyTrackerService.confirmArrival(this, parkLat, parkLon, uri)
          stopLocationUpdates()
          finish()
        }
      }
      .execute()
  }

  private fun enterNavPip(): Boolean {
    if (!navigating || watchOnly) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    return try {
      // Hide chrome before the system snapshots the PiP surface so the map fills the bubble.
      applyPipChrome(true)
      enterPictureInPictureMode(buildPipParams())
    } catch (e: Exception) {
      Log.w(TAG, "PiP failed", e)
      applyPipChrome(false)
      false
    }
  }

  private fun applyPipChrome(pip: Boolean) {
    inPipMode = pip
    sheet.visibility = if (pip) View.GONE else View.VISIBLE
    myLocationButton.visibility = if (pip || watchOnly) View.GONE else View.VISIBLE
    if (navigating) {
      turnBanner.visibility = View.VISIBLE
    }
    // True perspective foreshortening is hard to read in a tiny PiP bubble — keep heading-up only.
    if (pip) {
      mapView.animate().rotationX(0f).setDuration(120).start()
    } else {
      applyDrivingPerspective(navigating && !watchOnly)
    }
    updateMapPaddingForChrome()
    mapView.post {
      mapView.onResume()
      mapView.invalidate()
      currentLocation()?.let { animateNavCamera(it) }
    }
  }

  private fun startLocationUpdates() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    try {
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 3f, this, Looper.getMainLooper())
      lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 8f, this, Looper.getMainLooper())
    } catch (e: Exception) {
      Log.w(TAG, "Failed to register location updates", e)
    }
  }

  private fun stopLocationUpdates() {
    navigating = false
    awaitingGpsForPreview = false
    applyDrivingPerspective(false)
    removeLocationListener()
  }

  private fun removeLocationListener() {
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    try {
      lm.removeUpdates(this)
    } catch (_: Exception) {
    }
  }

  override fun onLocationChanged(location: Location) {
    if (watchOnly) return

    if (awaitingGpsForPreview && !navigating) {
      if (!JourneyRouteEta.isUsableForRouting(location)) return
      awaitingGpsForPreview = false
      fetchAndDrawRoute(location, updateManeuver = true)
      return
    }

    if (!navigating) return

    animateNavCamera(location)

    val destDist = haversineMeters(location.latitude, location.longitude, destLat, destLon)
    val accuracy = if (location.hasAccuracy()) location.accuracy else null
    val armNear = JourneyArrivalLogic.shouldArmNearDestination(
      straightLineMeters = destDist,
      etaMinutes = lastEtaMinutes.coerceAtLeast(0),
      routeRemainingMeters = lastRouteDistanceMeters,
      locationAccuracyMeters = accuracy,
      arriveRadiusM = ARRIVE_RADIUS_M
    )
    val now = System.currentTimeMillis()
    if (armNear) {
      if (withinArriveRadiusSince == 0L) {
        withinArriveRadiusSince = now
      }
      if (!nearDestination && now - withinArriveRadiusSince >= ARRIVE_HOLD_MS) {
        nearDestination = true
        turnBanner.visibility = View.VISIBLE
        maneuverView.text = getString(R.string.JourneyActivity__near_destination)
        updateConfirmArrivalChrome()
      }
    } else if (nearDestination || withinArriveRadiusSince != 0L) {
      nearDestination = false
      withinArriveRadiusSince = 0L
      updateConfirmArrivalChrome()
    }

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
      lastEtaMinutes = local.etaMinutes
      lastRouteDistanceMeters = local.remainingMeters
      setEtaChrome(
        getString(R.string.JourneyActivity__banner_eta_minutes, local.etaMinutes),
        compactEta = getString(R.string.JourneyActivity__banner_eta_minutes, local.etaMinutes)
      )
    }
    val offRoute = local == null || local.distanceToRouteMeters > 250.0
    val intervalOk = lastRouteAt == 0L || now - lastRouteAt >= REROUTE_INTERVAL_MS
    if ((routePoints.size < 2 || offRoute) && intervalOk && JourneyRouteEta.isUsableForRouting(location)) {
      fetchAndDrawRoute(location, updateManeuver = true)
    }

    if (steps.isEmpty() || nearDestination) return
    while (stepIndex < steps.lastIndex) {
      val step = steps[stepIndex]
      val d = haversineMeters(location.latitude, location.longitude, step.locationLat, step.locationLon)
      if (d < 35) {
        stepIndex++
      } else {
        break
      }
    }
    val current = steps.getOrNull(stepIndex) ?: return
    val remaining = haversineMeters(location.latitude, location.longitude, current.locationLat, current.locationLon)
    val distLabel = if (remaining >= 1000) String.format("%.1f km", remaining / 1000.0) else "${remaining.toInt()} m"
    val line = getString(R.string.JourneyActivity__next_maneuver, current.instruction, distLabel)
    maneuverView.text = line
    if (lastEtaMinutes > 0) {
      bannerEtaView.text = getString(R.string.JourneyActivity__banner_eta_minutes, lastEtaMinutes)
    }
    publishManeuver(line, lastEtaMinutes.coerceAtLeast(0))
  }

  /**
   * Heading-up, perspective-tilted framing: travel direction faces up, the camera looks
   * ahead of the car, and MapView rotationX foreshortens distant streets.
   */
  private fun animateNavCamera(location: Location) {
    val bearing = resolveNavBearing(location)
    lastNavBearing = bearing
    val lookAhead = if (inPipMode) NAV_LOOKAHEAD_M * 0.7 else NAV_LOOKAHEAD_M
    val focus = projectAhead(location.latitude, location.longitude, bearing, lookAhead)
    val camera = CameraPosition.builder()
      .target(focus)
      .zoom(if (inPipMode) PIP_NAV_ZOOM else NAV_ZOOM)
      .bearing(bearing)
      .tilt(NAV_TILT)
      .build()
    googleMap?.animateCamera(CameraUpdateFactory.newCameraPosition(camera))
  }

  private fun resolveNavBearing(location: Location): Float {
    if (location.hasBearing() && location.speed >= 1.0f) {
      return location.bearing
    }
    val step = steps.getOrNull(stepIndex)
    if (step != null) {
      return bearingDegrees(location.latitude, location.longitude, step.locationLat, step.locationLon)
    }
    if (destLat != 0.0 || destLon != 0.0) {
      return bearingDegrees(location.latitude, location.longitude, destLat, destLon)
    }
    return lastNavBearing
  }

  private fun projectAhead(lat: Double, lon: Double, bearingDeg: Float, meters: Double): LatLng {
    val r = 6371000.0
    val brng = Math.toRadians(bearingDeg.toDouble())
    val lat1 = Math.toRadians(lat)
    val lon1 = Math.toRadians(lon)
    val ang = meters / r
    val lat2 = Math.asin(sin(lat1) * cos(ang) + cos(lat1) * sin(ang) * cos(brng))
    val lon2 = lon1 + atan2(sin(brng) * sin(ang) * cos(lat1), cos(ang) - sin(lat1) * sin(lat2))
    return LatLng(Math.toDegrees(lat2), Math.toDegrees(lon2))
  }

  private fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val φ1 = Math.toRadians(lat1)
    val φ2 = Math.toRadians(lat2)
    val Δλ = Math.toRadians(lon2 - lon1)
    val y = sin(Δλ) * cos(φ2)
    val x = cos(φ1) * sin(φ2) - sin(φ1) * cos(φ2) * cos(Δλ)
    return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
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

  override fun onUserLeaveHint() {
    super.onUserLeaveHint()
    if (navigating && !watchOnly) {
      ensureFloatingDirections()
      enterNavPip()
    }
  }

  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    applyPipChrome(isInPictureInPictureMode)
    updatePipParams()
  }

  @Deprecated("Deprecated in Java")
  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
    @Suppress("DEPRECATION")
    super.onPictureInPictureModeChanged(isInPictureInPictureMode)
    applyPipChrome(isInPictureInPictureMode)
    updatePipParams()
  }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    if (navigating && !watchOnly && enterNavPip()) {
      return
    }
    if (navigating && !watchOnly) {
      ensureFloatingDirections()
      moveTaskToBack(true)
      return
    }
    @Suppress("DEPRECATION")
    super.onBackPressed()
  }

  override fun onResume() {
    super.onResume()
    dynamicTheme.onResume(this)
    mapView.onResume()
    if (navigating && JourneyNavHudService.canDrawOverlays(this) && !JourneyNavHudService.isRunning()) {
      ensureFloatingDirections()
    }
  }

  override fun onPause() {
    mapView.onPause()
    super.onPause()
  }

  override fun onDestroy() {
    // Always detach this activity's GPS listener; tracker + HUD keep their own.
    if (navigating && JourneyTrackerService.activeJourneyId != null) {
      removeLocationListener()
    } else {
      stopLocationUpdates()
    }
    mapView.onDestroy()
    super.onDestroy()
  }

  override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
    Permissions.onRequestPermissionsResult(this, requestCode, permissions, grantResults)
  }

  // Required on API < 31 when implementing LocationListener (avoid AbstractMethodError).
  @Deprecated("Deprecated in Java")
  override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
  override fun onProviderEnabled(provider: String) = Unit
  override fun onProviderDisabled(provider: String) = Unit
}
