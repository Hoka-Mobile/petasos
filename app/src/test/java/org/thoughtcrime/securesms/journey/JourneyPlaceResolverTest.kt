package org.thoughtcrime.securesms.journey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyPlaceResolverTest {

  @Test
  fun `resolves geo text without network`() {
    val body = LocationFormat.standardizedBody("Queen St", -36.8485, 174.7633)
    val payload = JourneyPlaceResolver.resolveStructured(body)
    assertNotNull(payload)
    assertEquals(PetasosJourneyCodec.Status.WAITING, payload!!.status)
    assertEquals(-36.8485, payload.destLat, 0.0001)
    assertEquals(174.7633, payload.destLon, 0.0001)
  }

  @Test
  fun `resolves journey trailer payload`() {
    val encoded = PetasosJourneyCodec.encodeMessage(
      PetasosJourneyCodec.Payload(
        journeyId = "j9",
        status = PetasosJourneyCodec.Status.ENROUTE,
        etaMinutes = 7,
        destLat = -41.28,
        destLon = 174.77,
        destLabel = "Wellington"
      )
    )
    val payload = JourneyPlaceResolver.resolveStructured(encoded)
    assertNotNull(payload)
    assertEquals("j9", payload!!.journeyId)
    assertEquals(7, payload.etaMinutes)
  }

  @Test
  fun `plain prose has no structured place`() {
    assertNull(JourneyPlaceResolver.resolveStructured("see you soon"))
  }
}
