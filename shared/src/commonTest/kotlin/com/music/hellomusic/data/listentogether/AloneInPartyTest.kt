package com.music.hellomusic.data.listentogether

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When a party with nobody else in it is given up. */
class AloneInPartyTest {

    private fun member(id: String, connected: Boolean = true) = PartyMember(memberId = id, connected = connected)

    @Test
    fun `alone means nobody else is connected`() {
        assertTrue(isAloneInParty(listOf(member("me")), "me"))
        assertTrue(isAloneInParty(listOf(member("me"), member("b", connected = false)), "me"))
        assertFalse(isAloneInParty(listOf(member("me"), member("b")), "me"))
    }

    @Test
    fun `the limit is two minutes`() = assertEquals(120_000L, ALONE_IN_PARTY_LIMIT_MS)

    @Test
    fun `it fires once the wait is over`() = runBlocking {
        var left = 0
        val watch = launch { watchAloneInParty(MutableStateFlow(true), limitMs = 50) { left++ } }
        delay(400)
        watch.cancel()
        assertEquals(1, left)
    }

    @Test
    fun `somebody connecting starts the wait over`() = runBlocking {
        var left = 0
        val alone = MutableStateFlow(true)
        val watch = launch { watchAloneInParty(alone, limitMs = 1_000) { left++ } }
        delay(500)
        alone.value = false
        delay(100)
        alone.value = true
        delay(700)
        assertEquals(0, left)
        delay(900)
        watch.cancel()
        assertEquals(1, left)
    }
}
