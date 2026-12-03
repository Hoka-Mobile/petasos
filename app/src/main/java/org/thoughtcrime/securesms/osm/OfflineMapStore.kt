/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.osm

import android.content.Context
import android.graphics.drawable.Drawable
import org.osmdroid.tileprovider.modules.IFilesystemCache
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.util.EncryptedStreamUtils
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Persistent (opt-in) offline OSM tile pack for GrapheneOS / Petasos.
 * Separate from the ephemeral single-session cache so browsing does not leave
 * durable tile fingerprints unless the user downloads a region.
 */
object OfflineMapStore {
  private val TAG = Log.tag(OfflineMapStore::class.java)

  private const val DIR = "offline_maps"

  /** @deprecated Prefer [OfflineMapRegion.NEW_ZEALAND]. Kept for callers that still reference NZ_BBOX. */
  val NZ_BBOX get() = OfflineMapRegion.NEW_ZEALAND.bbox
  const val NZ_ZOOM_MIN = 6
  const val NZ_ZOOM_MAX = 10

  /**
   * Shared live + offline tile source. Name stays "Mapnik" so offline pack keys match.
   * Prefer community mirrors — tile.openstreetmap.org rate-limits / blocks many apps,
   * which shows up as a mostly blank map with only one tile loaded.
   */
  val OFFLINE_TILE_SOURCE: OnlineTileSourceBase = XYTileSource(
    "Mapnik",
    2,
    19,
    256,
    ".png",
    arrayOf(
      "https://tile.openstreetmap.de/",
      "https://a.tile.openstreetmap.fr/osmfr/",
      "https://b.tile.openstreetmap.fr/osmfr/",
      "https://c.tile.openstreetmap.fr/osmfr/"
    )
  )

  fun getRootDir(context: Context): File = File(context.filesDir, DIR)

  fun isAnyPackReady(context: Context): Boolean {
    return (isRegionReady(OfflineMapRegion.AUCKLAND) || isRegionReady(OfflineMapRegion.NEW_ZEALAND)) &&
      getRootDir(context).exists()
  }

  /** Back-compat for MapTileProvider / older call sites. */
  fun isNzPackReady(context: Context): Boolean = isAnyPackReady(context)

  fun isRegionReady(region: OfflineMapRegion): Boolean {
    return when (region) {
      OfflineMapRegion.AUCKLAND -> SignalStore.molly.offlineMapsAucklandReady
      OfflineMapRegion.NEW_ZEALAND -> SignalStore.molly.offlineMapsNzReady
    }
  }

  fun markRegionReady(region: OfflineMapRegion, ready: Boolean, approxBytes: Long = 0L) {
    when (region) {
      OfflineMapRegion.AUCKLAND -> SignalStore.molly.offlineMapsAucklandReady = ready
      OfflineMapRegion.NEW_ZEALAND -> SignalStore.molly.offlineMapsNzReady = ready
    }
    if (ready && approxBytes > 0) {
      // Keep the larger known size (Auckland + NZ packs share one store; size is approximate).
      SignalStore.molly.offlineMapsNzBytes = maxOf(SignalStore.molly.offlineMapsNzBytes, approxBytes)
    }
    if (!ready && !SignalStore.molly.offlineMapsAucklandReady && !SignalStore.molly.offlineMapsNzReady) {
      SignalStore.molly.offlineMapsNzBytes = 0
    }
  }

  fun markNzPackReady(ready: Boolean, approxBytes: Long = 0L) {
    markRegionReady(OfflineMapRegion.NEW_ZEALAND, ready, approxBytes)
  }

  fun approximateBytes(): Long = SignalStore.molly.offlineMapsNzBytes

  fun preferOfflineOnly(): Boolean = SignalStore.molly.offlineMapsOnly

  fun setPreferOfflineOnly(enabled: Boolean) {
    SignalStore.molly.offlineMapsOnly = enabled
  }

  fun deleteAll(context: Context) {
    getRootDir(context).deleteRecursively()
    SignalStore.molly.offlineMapsAucklandReady = false
    SignalStore.molly.offlineMapsNzReady = false
    SignalStore.molly.offlineMapsNzBytes = 0
  }

  fun tileWriter(context: Context): IFilesystemCache = OfflineTileWriter(context)

  private class OfflineTileWriter(private val context: Context) : IFilesystemCache {
    private val root by lazy {
      getRootDir(context).also { it.mkdirs() }
    }

    private fun fileFor(tileSource: ITileSource, mapTileIndex: Long): File {
      val unique = tileSource.name() + mapTileIndex.toString(36)
      val uuid = UUID.nameUUIDFromBytes(unique.toByteArray())
      return File(root, uuid.toString())
    }

    override fun saveFile(tileSource: ITileSource, mapTileIndex: Long, inputStream: InputStream, expirationTime: Long): Boolean {
      val tileFile = fileFor(tileSource, mapTileIndex)
      return try {
        root.mkdirs()
        inputStream.use { input ->
          val data = input.readBytes()
          EncryptedStreamUtils.getOutputStream(context, tileFile).use { out -> out.write(data) }
        }
        true
      } catch (e: IOException) {
        Log.w(TAG, "Failed to save offline tile", e)
        false
      }
    }

    override fun exists(tileSource: ITileSource, mapTileIndex: Long): Boolean =
      fileFor(tileSource, mapTileIndex).exists()

    override fun onDetach() = Unit

    override fun remove(tileSource: ITileSource, mapTileIndex: Long): Boolean =
      fileFor(tileSource, mapTileIndex).delete()

    override fun getExpirationTimestamp(pTileSource: ITileSource, mapTileIndex: Long): Long? = null

    override fun loadTile(tileSource: ITileSource, mapTileIndex: Long): Drawable? {
      val tileFile = fileFor(tileSource, mapTileIndex)
      if (!tileFile.exists()) return null
      return EncryptedStreamUtils.getInputStream(context, tileFile).use { tileSource.getDrawable(it) }
    }
  }
}
