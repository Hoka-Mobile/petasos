package org.thoughtcrime.securesms.journey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NzAddressDetectorTest {

  @Test
  fun `detects NZ street with city`() {
    val match = NzAddressDetector.find("Meet at 12 Queen Street, Auckland")
    assertNotNull(match)
    assertTrue(match!!.raw.contains("Queen Street", ignoreCase = true))
    assertTrue(match.query.contains("New Zealand"))
  }

  @Test
  fun `detects street with postcode`() {
    val match = NzAddressDetector.find("45A Great North Road 1021")
    assertNotNull(match)
    assertEquals(true, match!!.raw.contains("Great North", ignoreCase = true))
  }

  @Test
  fun `rejects bare street without locality or postcode`() {
    assertNull(NzAddressDetector.find("12 Queen Street"))
  }

  @Test
  fun `rejects ordinary chat prose`() {
    assertFalse(NzAddressDetector.looksLikeAddress("I'll be there in 12 minutes"))
    assertFalse(NzAddressDetector.looksLikeAddress("Call me at 021 123 4567"))
    assertNull(NzAddressDetector.find("hello world"))
  }

  @Test
  fun `skips bodies that already have geo structure`() {
    val body = LocationFormat.standardizedBody("12 Queen Street, Auckland", -36.84, 174.76)
    assertNull(NzAddressDetector.find(body))
  }

  @Test
  fun `skips journey trailers`() {
    val withTrailer = PetasosJourneyCodec.appendWaitingTrailer(
      "📍 Spot\ngeo:-36.84,174.76\nOpenStreetMap: https://www.openstreetmap.org/",
      -36.84,
      174.76,
      "Spot",
      "jid"
    )
    assertNull(NzAddressDetector.find(withTrailer))
  }
}
