/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.journey

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.PendingIntentFlags
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.mms.ImageSlide
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.mms.SlideDeck
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.notifications.NotificationIds
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.sms.MessageSender
import org.thoughtcrime.securesms.util.MediaUtil
import com.google.android.gms.maps.model.LatLng
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tracks the driver's location locally and sends dual-format "On my way" updates.
 * Live GPS is used only on-device: ETA is computed from the last OSRM route
 * geometry, and the public OSRM demo is re-queried only when the driver goes
 * off-route (or for the first fix). Never shares live coordinates — only ETA
 * minutes (plus an optional parked pin when the driver chooses).
 */
class JourneyTrackerService : Service(), LocationListener {
  companion object {
    private val TAG = Log.tag(JourneyTrackerService::class.java)

    const val EXTRA_RECIPIENT_ID = "recipient_id"
    const val EXTRA_THREAD_ID = "thread_id"
    const val EXTRA_DEST_LAT = "dest_lat"
    const val EXTRA_DEST_LON = "dest_lon"
    const val EXTRA_DEST_LABEL = "dest_label"
    const val EXTRA_JOURNEY_ID = "journey_id"
    const val EXTRA_PARK_LAT = "park_lat"
    const val EXTRA_PARK_LON = "park_lon"
    const val ACTION_ARRIVED = "org.thoughtcrime.securesms.journey.ARRIVED"
    const val ACTION_CANCEL = "org.thoughtcrime.securesms.journey.CANCEL"
    const val ACTION_PARKED = "org.thoughtcrime.securesms.journey.PARKED"
    const val ACTION_CONFIRM_ARRIVAL = "org.thoughtcrime.securesms.journey.CONFIRM_ARRIVAL"
    const val EXTRA_PARK_IMAGE_URI = "park_image_uri"

    /** How often we refresh the local notification ETA (no OSRM, no chat spam). */
    private val ETA_REFRESH_MS = TimeUnit.MINUTES.toMillis(2)
    private val LOCATION_MIN_MS = TimeUnit.SECONDS.toMillis(45)
    private const val LOCATION_MIN_M = 75f
    /** Re-query the public OSRM demo at most this often, and only when off-route. */
    private val MIN_OSRM_INTERVAL_MS = ETA_REFRESH_MS
    private const val OFF_ROUTE_METERS = 250.0
    private const val MAX_ACCURACY_FOR_OSRM_M = 150f

    const val ACTION_HUD_UPDATE = "org.thoughtcrime.securesms.journey.HUD_UPDATE"
    const val EXTRA_MANEUVER = "maneuver"
    const val EXTRA_ETA = "eta"

    @Volatile
    var activeJourneyId: String? = null
      private set

    @Volatile
    var lastEtaMinutes: Int = -1
      private set

    @Volatile
    var lastManeuver: String? = null
      private set

    /** Push a maneuver line into the ongoing FGS notification (HUD when overlays are unavailable). */
    fun updateLiveHud(context: Context, maneuver: String?, etaMinutes: Int) {
      if (activeJourneyId == null) return
      context.startService(
        Intent(context, JourneyTrackerService::class.java)
          .setAction(ACTION_HUD_UPDATE)
          .putExtra(EXTRA_MANEUVER, maneuver)
          .putExtra(EXTRA_ETA, etaMinutes)
      )
    }

    fun start(
      context: Context,
      recipientId: RecipientId,
      threadId: Long,
      destLat: Double,
      destLon: Double,
      destLabel: String,
      journeyId: String? = null
    ) {
      val intent = Intent(context, JourneyTrackerService::class.java).apply {
        putExtra(EXTRA_RECIPIENT_ID, recipientId.serialize())
        putExtra(EXTRA_THREAD_ID, threadId)
        putExtra(EXTRA_DEST_LAT, destLat)
        putExtra(EXTRA_DEST_LON, destLon)
        putExtra(EXTRA_DEST_LABEL, destLabel)
        putExtra(EXTRA_JOURNEY_ID, journeyId ?: UUID.randomUUID().toString())
      }
      ContextCompat.startForegroundService(context, intent)
    }

    fun markArrived(context: Context) {
      context.startService(Intent(context, JourneyTrackerService::class.java).setAction(ACTION_ARRIVED))
    }

    fun markParked(context: Context, parkLat: Double, parkLon: Double) {
      context.startService(
        Intent(context, JourneyTrackerService::class.java)
          .setAction(ACTION_PARKED)
          .putExtra(EXTRA_PARK_LAT, parkLat)
          .putExtra(EXTRA_PARK_LON, parkLon)
      )
    }

    /** Confirm arrival with optional client-rendered parking minimap JPEG. */
    fun confirmArrival(context: Context, parkLat: Double, parkLon: Double, parkImageUri: Uri?) {
      context.startService(
        Intent(context, JourneyTrackerService::class.java)
          .setAction(ACTION_CONFIRM_ARRIVAL)
          .putExtra(EXTRA_PARK_LAT, parkLat)
          .putExtra(EXTRA_PARK_LON, parkLon)
          .putExtra(EXTRA_PARK_IMAGE_URI, parkImageUri?.toString())
      )
    }

    fun cancel(context: Context) {
      context.startService(Intent(context, JourneyTrackerService::class.java).setAction(ACTION_CANCEL))
    }
  }

  private val handler = Handler(Looper.getMainLooper())
  private val worker: ExecutorService = Executors.newSingleThreadExecutor()
  private val stopped = AtomicBoolean(false)

  private var recipientId: RecipientId? = null
  private var threadId: Long = -1
  private var destLat: Double = 0.0
  private var destLon: Double = 0.0
  private var destLabel: String = ""
  private var journeyId: String = ""
  private var parkLat: Double? = null
  private var parkLon: Double? = null

  private val cadence = JourneyCadenceLogic.State()
  private var parkImageUri: Uri? = null
  private var routePoints: List<LatLng> = emptyList()
  private var routeTotalMeters: Double = 0.0
  private var routeDurationSeconds: Double = 0.0
  private var lastOsrmAt: Long = 0L

  private val periodicTick = object : Runnable {
    override fun run() {
      if (stopped.get()) return
      // Refresh local notification ETA from the last route geometry — no OSRM poll.
      requestEtaUpdate()
      handler.postDelayed(this, ETA_REFRESH_MS)
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_HUD_UPDATE -> {
        lastManeuver = intent.getStringExtra(EXTRA_MANEUVER)
        val eta = intent.getIntExtra(EXTRA_ETA, lastEtaMinutes)
        if (eta > 0) lastEtaMinutes = eta
        if (activeJourneyId != null) startAsForeground()
        return START_STICKY
      }
      ACTION_ARRIVED -> {
        finishJourney(PetasosJourneyCodec.Status.ARRIVED)
        return START_NOT_STICKY
      }
      ACTION_CANCEL -> {
        finishJourney(PetasosJourneyCodec.Status.CANCELLED)
        return START_NOT_STICKY
      }
      ACTION_PARKED -> {
        parkLat = intent.getDoubleExtra(EXTRA_PARK_LAT, Double.NaN).takeUnless { it.isNaN() }
        parkLon = intent.getDoubleExtra(EXTRA_PARK_LON, Double.NaN).takeUnless { it.isNaN() }
        finishJourney(PetasosJourneyCodec.Status.PARKED)
        return START_NOT_STICKY
      }
      ACTION_CONFIRM_ARRIVAL -> {
        parkLat = intent.getDoubleExtra(EXTRA_PARK_LAT, Double.NaN).takeUnless { it.isNaN() }
        parkLon = intent.getDoubleExtra(EXTRA_PARK_LON, Double.NaN).takeUnless { it.isNaN() }
        parkImageUri = intent.getStringExtra(EXTRA_PARK_IMAGE_URI)?.let { Uri.parse(it) }
        finishJourney(PetasosJourneyCodec.Status.PARKED, withParkImage = true)
        return START_NOT_STICKY
      }
    }

    recipientId = RecipientId.from(intent?.getStringExtra(EXTRA_RECIPIENT_ID) ?: return START_NOT_STICKY)
    threadId = intent.getLongExtra(EXTRA_THREAD_ID, -1)
    destLat = intent.getDoubleExtra(EXTRA_DEST_LAT, 0.0)
    destLon = intent.getDoubleExtra(EXTRA_DEST_LON, 0.0)
    destLabel = intent.getStringExtra(EXTRA_DEST_LABEL).orEmpty()
    journeyId = intent.getStringExtra(EXTRA_JOURNEY_ID) ?: UUID.randomUUID().toString()
    activeJourneyId = journeyId
    cadence.sentStartPing = false
    cadence.sentFiveMinuteMark = false
    routePoints = emptyList()
    routeTotalMeters = 0.0
    routeDurationSeconds = 0.0
    lastOsrmAt = 0L
    lastManeuver = null

    startAsForeground()
    startLocationUpdates()
    handler.removeCallbacks(periodicTick)
    handler.post(periodicTick)
    // Start route → immediate ETA chat message; then ≤5 min once; then confirm/cancel.
    requestEtaUpdate()
    return START_STICKY
  }

  private fun startAsForeground() {
    val arrived = PendingIntent.getService(
      this,
      1,
      Intent(this, JourneyTrackerService::class.java).setAction(ACTION_ARRIVED),
      PendingIntentFlags.updateCurrent()
    )
    val cancel = PendingIntent.getService(
      this,
      2,
      Intent(this, JourneyTrackerService::class.java).setAction(ACTION_CANCEL),
      PendingIntentFlags.updateCurrent()
    )
    val open = PendingIntent.getActivity(
      this,
      3,
      Intent(this, JourneyActivity::class.java)
        .putExtra("recipient_id", recipientId?.serialize())
        .putExtra("thread_id", threadId)
        .putExtra("lat", destLat)
        .putExtra("lon", destLon)
        .putExtra("label", destLabel)
        .putExtra("journey_id", journeyId)
        .putExtra("watch_only", false)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
      PendingIntentFlags.updateCurrent()
    )
    val notification: Notification = NotificationCompat.Builder(this, NotificationChannels.getInstance().OTHER)
      .setSmallIcon(R.drawable.ic_notification)
      .setContentTitle(getString(R.string.JourneyTracker__on_the_way))
      .setContentText(notificationBody())
      .setContentIntent(open)
      .setOngoing(true)
      .addAction(0, getString(R.string.JourneyTracker__arrived), arrived)
      .addAction(0, getString(R.string.JourneyTracker__cancel), cancel)
      .build()

    if (Build.VERSION.SDK_INT >= 34) {
      startForeground(NotificationIds.JOURNEY_TRACKER, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    } else {
      startForeground(NotificationIds.JOURNEY_TRACKER, notification)
    }
  }

  private fun startLocationUpdates() {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      Log.w(TAG, "No location permission; ETA updates will not track movement")
      return
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    try {
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, LOCATION_MIN_MS, LOCATION_MIN_M, this, Looper.getMainLooper())
      lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, LOCATION_MIN_MS, LOCATION_MIN_M, this, Looper.getMainLooper())
    } catch (e: Exception) {
      Log.w(TAG, "Failed to register location updates", e)
    }
  }

  override fun onLocationChanged(location: Location) {
    // Arrival is user-confirmed in JourneyActivity (with parking map image).
    requestEtaUpdate(location = location)
  }

  @Deprecated("Deprecated in Java")
  override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
  override fun onProviderEnabled(provider: String) = Unit
  override fun onProviderDisabled(provider: String) = Unit

  private fun notificationBody(): String {
    val eta = if (lastEtaMinutes > 0) {
      getString(R.string.JourneyTracker__eta_minutes, lastEtaMinutes)
    } else {
      getString(R.string.JourneyTracker__calculating_eta)
    }
    val maneuver = lastManeuver
    return if (!maneuver.isNullOrBlank()) "$eta · $maneuver" else eta
  }

  private fun requestEtaUpdate(location: Location? = null) {
    worker.execute {
      if (stopped.get()) return@execute
      val current = location ?: lastKnownLocation()
      if (current == null) {
        // Wait for a fix. Never send "On my way. 0 minutes away".
        return@execute
      }

      val local = if (routePoints.size >= 2 && routeTotalMeters > 0 && routeDurationSeconds > 0) {
        JourneyRouteEta.progress(
          current.latitude,
          current.longitude,
          routePoints,
          routeTotalMeters,
          routeDurationSeconds
        )
      } else {
        null
      }

      val offRoute = local == null || local.distanceToRouteMeters > OFF_ROUTE_METERS
      val accuracyOk = current.accuracy <= 0f || current.accuracy <= MAX_ACCURACY_FOR_OSRM_M
      val isNetworkOnly = current.provider == LocationManager.NETWORK_PROVIDER
      val now = System.currentTimeMillis()
      val intervalOk = lastOsrmAt == 0L || now - lastOsrmAt >= MIN_OSRM_INTERVAL_MS
      val needFirstRoute = routePoints.size < 2
      // Network-provider fixes are coarse — do not send them to the public router.
      val mayQueryOsrm = (needFirstRoute || offRoute) && accuracyOk && intervalOk && !isNetworkOnly

      if (mayQueryOsrm) {
        try {
          val route = OsrmClient.drivingRoute(
            current.latitude,
            current.longitude,
            destLat,
            destLon,
            withGeometry = true
          )
          lastOsrmAt = now
          routeTotalMeters = route.distanceMeters
          routeDurationSeconds = route.durationSeconds
          routePoints = route.geometryPolyline?.let { PolylineUtil.decode(it) }.orEmpty()
          applyKnownEta(route.etaMinutes)
          return@execute
        } catch (e: Exception) {
          Log.w(TAG, "ETA update failed", e)
          if (local != null) {
            applyKnownEta(local.etaMinutes)
          }
          return@execute
        }
      }

      if (local != null) {
        applyKnownEta(local.etaMinutes)
      }
    }
  }

  private fun applyKnownEta(eta: Int) {
    if (eta <= 0 || stopped.get()) return
    lastEtaMinutes = eta
    handler.post { startAsForeground() }
    when (JourneyCadenceLogic.onKnownEta(cadence, eta)) {
      JourneyCadenceLogic.ChatPing.START,
      JourneyCadenceLogic.ChatPing.FIVE_MINUTE -> sendEtaMessage(eta, PetasosJourneyCodec.Status.ENROUTE)
      JourneyCadenceLogic.ChatPing.NONE -> Unit
    }
  }

  private fun lastKnownLocation(): Location? {
    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
    ) {
      return null
    }
    val lm = getSystemService(LOCATION_SERVICE) as LocationManager
    val gps = try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (_: Exception) { null }
    if (gps != null) return gps
    val network = try { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) { null }
    // Coarse network fixes are fine for local remaining-ETA math, not for OSRM.
    return network
  }

  private fun sendEtaMessage(etaMinutes: Int, status: PetasosJourneyCodec.Status, withParkImage: Boolean = false) {
    val id = recipientId ?: return
    val recipient = Recipient.resolved(id)
    val payload = PetasosJourneyCodec.Payload(
      journeyId = journeyId,
      status = status,
      etaMinutes = etaMinutes,
      destLat = destLat,
      destLon = destLon,
      destLabel = destLabel,
      parkLat = parkLat,
      parkLon = parkLon
    )
    val body = PetasosJourneyCodec.encodeMessage(payload)
    val expiresIn = TimeUnit.SECONDS.toMillis(recipient.expiresInSeconds.toLong())
    val imageUri = parkImageUri
    val message = if (withParkImage && imageUri != null) {
      val size = AppDependencies.blobs.getFileSize(imageUri) ?: 0L
      val deck = SlideDeck().apply {
        addSlide(
          ImageSlide(
            this@JourneyTrackerService,
            imageUri,
            MediaUtil.IMAGE_JPEG,
            size,
            0,
            0,
            false,
            null,
            null
          )
        )
      }
      OutgoingMessage(
        recipient = recipient,
        slideDeck = deck,
        body = body,
        timestamp = System.currentTimeMillis(),
        expiresIn = expiresIn,
        isSecure = true
      )
    } else {
      OutgoingMessage.text(
        threadRecipient = recipient,
        body = body,
        expiresIn = expiresIn
      )
    }
    MessageSender.send(AppDependencies.application, message, threadId, MessageSender.SendType.SIGNAL, null, null)
  }

  private fun finishJourney(status: PetasosJourneyCodec.Status, withParkImage: Boolean = false) {
    if (!stopped.compareAndSet(false, true)) return
    handler.removeCallbacks(periodicTick)
    try {
      val lm = getSystemService(LOCATION_SERVICE) as LocationManager
      lm.removeUpdates(this)
    } catch (_: Exception) {
    }
    JourneyNavHudService.stop(this)
    val eta = lastEtaMinutes.coerceAtLeast(0)
    try {
      sendEtaMessage(eta, status, withParkImage = withParkImage)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to send final journey status", e)
    }
    activeJourneyId = null
    lastEtaMinutes = -1
    lastManeuver = null
    parkImageUri = null
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    stopped.set(true)
    handler.removeCallbacks(periodicTick)
    worker.shutdownNow()
    try {
      val lm = getSystemService(LOCATION_SERVICE) as LocationManager
      lm.removeUpdates(this)
    } catch (_: Exception) {
    }
    super.onDestroy()
  }
}
