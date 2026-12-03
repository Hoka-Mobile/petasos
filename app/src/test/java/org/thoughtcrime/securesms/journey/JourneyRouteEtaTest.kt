package org.thoughtcrime.securesms.journey

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyRouteEtaTest {

  // Short north-south line in central Auckland (~1.1 km).
  private val route = listOf(
    LatLng(-36.8485, 174.7633),
    LatLng(-36.8585, 174.7633)
  )

  @Test
  fun `at the start remaining matches full duration`() {
    val totalM = 1112.0
    val totalSec = 180.0
    val progress = JourneyRouteEta.progress(route[0].latitude, route[0].longitude, route, totalM, totalSec)
    assertNotNull(progress)
    assertTrue(progress!!.distanceToRouteMeters < 5.0)
    assertEquals(3, progress.etaMinutes)
  }

  @Test
  fun `near the end eta drops to one minute`() {
    val totalM = 1112.0
    val totalSec = 180.0
    val progress = JourneyRouteEta.progress(route[1].latitude, route[1].longitude, route, totalM, totalSec)
    assertNotNull(progress)
    assertTrue(progress!!.remainingMeters < 30.0)
    assertEquals(1, progress.etaMinutes)
  }

  @Test
  fun `far off the line reports a large cross-track distance`() {
    val totalM = 1112.0
    val totalSec = 180.0
    val progress = JourneyRouteEta.progress(-36.8485, 174.8000, route, totalM, totalSec)
    assertNotNull(progress)
    assertTrue(progress!!.distanceToRouteMeters > 1000.0)
  }
}
