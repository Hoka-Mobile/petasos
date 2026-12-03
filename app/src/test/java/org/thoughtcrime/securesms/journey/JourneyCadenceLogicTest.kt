package org.thoughtcrime.securesms.journey

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cadence rules for journey chat pings — tests the production [JourneyCadenceLogic].
 */
class JourneyCadenceLogicTest {

  @Test
  fun `start then five minute then confirm is three messages`() {
    val state = JourneyCadenceLogic.State()
    val pings = mutableListOf<Pair<JourneyCadenceLogic.ChatPing, Int>>()

    pings += JourneyCadenceLogic.onKnownEta(state, 22) to 22
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, 18))
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, 10))
    pings += JourneyCadenceLogic.onKnownEta(state, 5) to 5
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, 3))

    assertEquals(JourneyCadenceLogic.ChatPing.START, pings[0].first)
    assertEquals(22, pings[0].second)
    assertEquals(JourneyCadenceLogic.ChatPing.FIVE_MINUTE, pings[1].first)
    assertEquals(5, pings[1].second)
    assertTrue(state.sentStartPing)
    assertTrue(state.sentFiveMinuteMark)
  }

  @Test
  fun `start already under five minutes only sends once`() {
    val state = JourneyCadenceLogic.State()
    assertEquals(JourneyCadenceLogic.ChatPing.START, JourneyCadenceLogic.onKnownEta(state, 4))
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, 3))
    assertTrue(state.sentFiveMinuteMark)
  }

  @Test
  fun `unknown or zero eta never queues a start ping`() {
    val state = JourneyCadenceLogic.State()
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, 0))
    assertEquals(JourneyCadenceLogic.ChatPing.NONE, JourneyCadenceLogic.onKnownEta(state, -1))
    assertFalse(state.sentStartPing)
    assertEquals(JourneyCadenceLogic.ChatPing.START, JourneyCadenceLogic.onKnownEta(state, 15))
  }

  @Test
  fun `human copy stays signal readable and never says zero minutes away`() {
    assertEquals("On my way. 12 minutes away", PetasosJourneyCodec.encodeHumanMessage(12, PetasosJourneyCodec.Status.ENROUTE))
    assertEquals("On my way.", PetasosJourneyCodec.encodeHumanMessage(0, PetasosJourneyCodec.Status.ENROUTE))
    assertEquals("I've arrived.", PetasosJourneyCodec.encodeHumanMessage(0, PetasosJourneyCodec.Status.ARRIVED))
    assertEquals("I've parked nearby.", PetasosJourneyCodec.encodeHumanMessage(0, PetasosJourneyCodec.Status.PARKED))
    assertEquals("Journey cancelled.", PetasosJourneyCodec.encodeHumanMessage(0, PetasosJourneyCodec.Status.CANCELLED))
  }
}
