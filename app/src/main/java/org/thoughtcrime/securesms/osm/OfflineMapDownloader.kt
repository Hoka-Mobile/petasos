/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.osm

import android.content.Context
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import org.osmdroid.util.MapTileIndex
import org.signal.core.util.concurrent.SignalExecutors
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.net.Networking
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

/**
 * Downloads OSM tiles into [OfflineMapStore].
 *
 * Speed notes:
 * - Parallel workers (default 6) — sequential + 55ms sleep was the main bottleneck.
 * - Sticky tile host after first success (avoids retrying every mirror per tile).
 * - OkHttp connection pool + higher per-host concurrency for FOSS mirrors.
 */
object OfflineMapDownloader {
  private val TAG = Log.tag(OfflineMapDownloader::class.java)

  private val TILE_HOSTS = listOf(
    "https://tile.openstreetmap.de",
    "https://a.tile.openstreetmap.fr/osmfr",
    "https://b.tile.openstreetmap.fr/osmfr",
    "https://c.tile.openstreetmap.fr/osmfr"
  )

  /** Concurrent tile fetches — community mirrors tolerate modest parallelism. */
  private const val PARALLELISM = 6

  private val dispatcher = Dispatcher().apply {
    maxRequests = 64
    maxRequestsPerHost = PARALLELISM
  }

  private val client = OkHttpClient.Builder()
    .socketFactory(Networking.socketFactory)
    .proxySelector(Networking.proxySelectorForSocks)
    .dns(Networking.dns)
    .dispatcher(dispatcher)
    .connectionPool(ConnectionPool(PARALLELISM, 5, TimeUnit.MINUTES))
    .retryOnConnectionFailure(true)
    .callTimeout(20, TimeUnit.SECONDS)
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

  private val running = AtomicBoolean(false)

  @Volatile
  private var cancelRequested = false

  /** Prefer the host that last returned a valid PNG. */
  private val preferredHost = AtomicReference<String?>(null)

  fun isRunning(): Boolean = running.get()

  fun cancel() {
    cancelRequested = true
  }

  /** @deprecated Use [download] with [OfflineMapRegion.NEW_ZEALAND]. */
  fun downloadNz(
    context: Context,
    onProgress: (percent: Int, saved: Int, total: Int) -> Unit,
    onDone: (success: Boolean, savedTiles: Int, bytes: Long) -> Unit
  ) = download(context, OfflineMapRegion.NEW_ZEALAND, onProgress, onDone)

  fun download(
    context: Context,
    region: OfflineMapRegion,
    onProgress: (percent: Int, saved: Int, total: Int) -> Unit,
    onDone: (success: Boolean, savedTiles: Int, bytes: Long) -> Unit
  ) {
    if (!running.compareAndSet(false, true)) {
      onDone(false, 0, 0)
      return
    }
    cancelRequested = false
    val app = context.applicationContext
    SignalExecutors.BOUNDED.execute {
      var success = false
      var saved = 0
      var bytes = 0L
      try {
        val writer = OfflineMapStore.tileWriter(app)
        val tiles = buildTileList(region)
        val total = tiles.size.coerceAtLeast(1)
        val doneCount = AtomicInteger(0)
        val savedCount = AtomicInteger(0)
        val byteCount = AtomicLong(0)
        val failCount = AtomicInteger(0)
        val alreadyHad = AtomicInteger(0)

        Log.i(TAG, "Downloading ${tiles.size} tiles for ${region.id} z${region.zoomMin}-${region.zoomMax} (parallel=$PARALLELISM)")

        val pool = Executors.newFixedThreadPool(PARALLELISM)
        try {
          val futures = tiles.map { (z, x, y) ->
            pool.submit {
              if (cancelRequested) return@submit
              val index = MapTileIndex.getTileIndex(z, x, y)
              if (writer.exists(OfflineMapStore.OFFLINE_TILE_SOURCE, index)) {
                alreadyHad.incrementAndGet()
                savedCount.incrementAndGet()
              } else {
                try {
                  val data = fetchTilePng(z, x, y)
                  if (data != null) {
                    val ok = synchronized(writer) {
                      writer.saveFile(
                        OfflineMapStore.OFFLINE_TILE_SOURCE,
                        index,
                        ByteArrayInputStream(data),
                        System.currentTimeMillis() + 365L * 24 * 3600 * 1000
                      )
                    }
                    if (ok) {
                      savedCount.incrementAndGet()
                      byteCount.addAndGet(data.size.toLong())
                    } else {
                      failCount.incrementAndGet()
                    }
                  } else {
                    failCount.incrementAndGet()
                  }
                } catch (e: Exception) {
                  failCount.incrementAndGet()
                  Log.w(TAG, "Tile $z/$x/$y failed", e)
                }
              }
              val done = doneCount.incrementAndGet()
              if (done % 20 == 0 || done == total) {
                onProgress(((done * 100L) / total).toInt().coerceIn(0, 100), savedCount.get(), total)
              }
            }
          }
          for (f in futures) {
            try {
              f.get()
            } catch (_: Exception) {
            }
            if (cancelRequested) {
              pool.shutdownNow()
              break
            }
          }
        } finally {
          pool.shutdownNow()
        }

        saved = savedCount.get()
        bytes = byteCount.get()
        val failures = failCount.get()
        val coverageOk = saved >= (total * 0.85).toInt().coerceAtLeast(1)
        success = !cancelRequested && coverageOk && (bytes >= region.minReadyBytes || alreadyHad.get() >= (total * 0.85).toInt())
        if (success) {
          // Store approximate pack size: new bytes + rough estimate for already-cached tiles.
          val reportBytes = if (bytes > 0) bytes else (alreadyHad.get() * 4_000L)
          OfflineMapStore.markRegionReady(region, true, reportBytes)
          Log.i(TAG, "${region.id} pack ready: $saved/$total tiles, +$bytes bytes, failures=$failures cached=${alreadyHad.get()}")
        } else {
          Log.w(TAG, "${region.id} pack incomplete: saved=$saved/$total bytes=$bytes failures=$failures cancelled=$cancelRequested")
          if (saved == 0) {
            OfflineMapStore.markRegionReady(region, false, 0)
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "${region.id} offline download failed", e)
        success = false
      } finally {
        running.set(false)
        cancelRequested = false
        onDone(success, saved, bytes)
      }
    }
  }

  private fun buildTileList(region: OfflineMapRegion): List<Triple<Int, Int, Int>> {
    val bbox = region.bbox
    val tiles = ArrayList<Triple<Int, Int, Int>>(1024)
    for (z in region.zoomMin..region.zoomMax) {
      val minX = lonToTileX(bbox.lonWest, z)
      val maxX = lonToTileX(bbox.lonEast, z)
      val minY = latToTileY(bbox.latNorth, z)
      val maxY = latToTileY(bbox.latSouth, z)
      for (x in minX..maxX) {
        for (y in minY..maxY) {
          tiles.add(Triple(z, x, y))
        }
      }
    }
    return tiles
  }

  @Throws(IOException::class)
  private fun fetchTilePng(z: Int, x: Int, y: Int): ByteArray? {
    val hosts = LinkedHashSet<String>()
    preferredHost.get()?.let { hosts.add(it) }
    hosts.addAll(TILE_HOSTS)

    var lastError: Exception? = null
    for (host in hosts) {
      if (cancelRequested) return null
      val url = "$host/$z/$x/$y.png"
      try {
        val request = Request.Builder()
          .url(url)
          .header("User-Agent", "Petasos/1.0 (NZ journey; https://petasos.im)")
          .header("Accept", "image/png")
          .get()
          .build()
        client.newCall(request).execute().use { response ->
          if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code} for $url")
          }
          if (response.header("x-blocked") != null) {
            throw IOException("Tile CDN blocked request for $url")
          }
          val body = response.body?.bytes() ?: return@use null
          if (!isPng(body)) {
            throw IOException("Non-PNG response (${body.size} bytes) from $url")
          }
          preferredHost.set(host)
          return body
        }
      } catch (e: Exception) {
        lastError = e
        if (host == preferredHost.get()) {
          preferredHost.compareAndSet(host, null)
        }
      }
    }
    if (lastError != null) {
      Log.w(TAG, "All tile hosts failed for $z/$x/$y", lastError)
    }
    return null
  }

  private fun isPng(data: ByteArray): Boolean {
    return data.size > 8 &&
      data[0] == 0x89.toByte() &&
      data[1] == 0x50.toByte() &&
      data[2] == 0x4E.toByte() &&
      data[3] == 0x47.toByte()
  }

  private fun lonToTileX(lon: Double, zoom: Int): Int {
    val n = 1 shl zoom
    return (((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, n - 1)
  }

  private fun latToTileY(lat: Double, zoom: Int): Int {
    val n = 1 shl zoom
    val rad = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
    val y = (1.0 - ln(tan(rad) + 1.0 / cos(rad)) / Math.PI) / 2.0 * n
    return y.toInt().coerceIn(0, n - 1)
  }
}
