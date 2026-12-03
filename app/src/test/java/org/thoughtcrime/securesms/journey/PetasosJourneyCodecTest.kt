package org.thoughtcrime.securesms.journey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PetasosJourneyCodecTest {

  @Test
  fun `round trip payload hides trailer in display`() {
    val payload = PetasosJourneyCodec.Payload(
      journeyId = "abc",
      status = PetasosJourneyCodec.Status.ENROUTE,
      etaMinutes = 12,
      destLat = -36.8485,
      destLon = 174.7633,
      destLabel = "Auckland"
    )
    val encoded = PetasosJourneyCodec.encodeMessage(payload)
    assertTrue(encoded.contains("On my way. 12 minutes away"))
    assertTrue(PetasosJourneyCodec.hasJourneyTrailer(encoded))
    assertTrue(encoded.contains("collie_jid=abc"))

    val parsed = PetasosJourneyCodec.parse(encoded)
    assertNotNull(parsed)
    assertEquals(12, parsed!!.etaMinutes)
    assertEquals(-36.8485, parsed.destLat, 0.0001)
    assertEquals(PetasosJourneyCodec.Status.ENROUTE, parsed.status)

    val display = PetasosJourneyCodec.stripTrailerForDisplay(encoded)
    assertFalse(display.contains("CJ1:"))
    assertTrue(display.contains("12 minutes away"))
    assertTrue(display.contains("Auckland"))
  }

  @Test
  fun `waiting and parked round trip`() {
    val waiting = PetasosJourneyCodec.Payload(
      journeyId = "j1",
      status = PetasosJourneyCodec.Status.WAITING,
      etaMinutes = 0,
      destLat = -41.2865,
      destLon = 174.7762,
      destLabel = "Wellington"
    )
    val waitingParsed = PetasosJourneyCodec.parse(PetasosJourneyCodec.encodeMessage(waiting))
    assertEquals(PetasosJourneyCodec.Status.WAITING, waitingParsed!!.status)

    val parked = waiting.copy(
      status = PetasosJourneyCodec.Status.PARKED,
      parkLat = -41.2870,
      parkLon = 174.7770
    )
    val parkedParsed = PetasosJourneyCodec.parse(PetasosJourneyCodec.encodeMessage(parked))
    assertEquals(PetasosJourneyCodec.Status.PARKED, parkedParsed!!.status)
    assertEquals(-41.2870, parkedParsed.parkLat!!, 0.0001)
    assertEquals(174.7770, parkedParsed.parkLon!!, 0.0001)
  }

  @Test
  fun `append waiting trailer strips google maps footer`() {
    val body = "📍 Queen St\ngeo:-36.84,174.76\nOpenStreetMap: https://www.openstreetmap.org/\n\nGoogle Maps: https://maps.google.com/"
    val withTrailer = PetasosJourneyCodec.appendWaitingTrailer(body, -36.84, 174.76, "Queen St", "jid-1")
    assertTrue(PetasosJourneyCodec.hasJourneyTrailer(withTrailer))
    assertFalse(withTrailer.contains("Google Maps"))
    assertEquals("jid-1", PetasosJourneyCodec.parse(withTrailer)!!.journeyId)
    assertEquals(PetasosJourneyCodec.Status.WAITING, PetasosJourneyCodec.parse(withTrailer)!!.status)
  }

  @Test
  fun `nz coords parse from geo and osm`() {
    val geo = LocationFormat.parseFromText("geo:-36.848460,174.763336?q=Test")
    assertNotNull(geo)
    assertTrue(LocationFormat.isLikelyNewZealand(geo!!.lat, geo.lon))

    val osm = LocationFormat.parseFromText("https://www.openstreetmap.org/?mlat=-41.2865&mlon=174.7762&zoom=16")
    assertNotNull(osm)
    assertTrue(LocationFormat.isLikelyNewZealand(osm!!.lat, osm.lon))

    assertTrue(LocationFormat.isLikelyNewZealand(-43.95, -176.55)) // Chatham
  }

  @Test
  fun `non journey body has no payload`() {
    assertNull(PetasosJourneyCodec.parse("hello world"))
  }
}
