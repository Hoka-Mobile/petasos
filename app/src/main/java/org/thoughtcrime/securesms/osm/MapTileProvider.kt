package org.thoughtcrime.securesms.osm

import android.content.Context
import org.osmdroid.tileprovider.MapTileProviderArray
import org.osmdroid.tileprovider.modules.IFilesystemCache
import org.osmdroid.tileprovider.modules.MapTileApproximater
import org.osmdroid.tileprovider.modules.MapTileDownloader
import org.osmdroid.tileprovider.modules.NetworkAvailabliltyCheck
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.util.MapTileAreaBorderComputer
import org.osmdroid.util.MapTileAreaZoomComputer

/**
 * Tile pipeline for Petasos / GrapheneOS:
 * 1. Opt-in offline pack (encrypted, durable)
 * 2. Ephemeral single-session cache
 * 3. Approximation from nearby zoom
 * 4. Live download — skipped when "offline tiles only" is on and a pack exists
 */
class MapTileProvider @JvmOverloads constructor(
  context: Context,
  tileSource: ITileSource,
  allowLiveTiles: Boolean = true,
) : MapTileProviderArray(tileSource, null) {

  private val sessionWriter = SingleSessionDiskTileWriter(context)
  private val offlineWriter = OfflineMapStore.tileWriter(context)

  init {
    val networkAvailabilityCheck = NetworkAvailabliltyCheck(context)

    val offlineProvider = MapTileWriterCacheProvider(tileSource, offlineWriter)
    val sessionProvider = MapTileWriterCacheProvider(tileSource, sessionWriter)

    val approximationProvider = MapTileApproximater().also {
      it.addProvider(offlineProvider)
      it.addProvider(sessionProvider)
    }

    mTileProviderList.add(offlineProvider)
    mTileProviderList.add(sessionProvider)
    mTileProviderList.add(approximationProvider)

    val allowNetwork = allowLiveTiles &&
      !(OfflineMapStore.preferOfflineOnly() && OfflineMapStore.isNzPackReady(context))
    if (allowNetwork) {
      // Live fills go only to the ephemeral session writer — never the offline pack
      // (pack filenames are deterministic for the opt-in region, not a browse trail).
      val downloaderProvider = MapTileDownloader(tileSource, sessionWriter, networkAvailabilityCheck)
      mTileProviderList.add(downloaderProvider)
      tileCache.preCache.addProvider(downloaderProvider)
    }

    tileCache.protectedTileComputers.add(MapTileAreaZoomComputer(-1))
    tileCache.protectedTileComputers.add(MapTileAreaBorderComputer(1))
    tileCache.setAutoEnsureCapacity(true)
    tileCache.setStressedMemory(false)

    tileCache.preCache.addProvider(offlineProvider)
    tileCache.preCache.addProvider(sessionProvider)

    tileCache.protectedTileContainers.add(this)
  }

  override fun getTileWriter(): IFilesystemCache {
    return sessionWriter
  }
}
