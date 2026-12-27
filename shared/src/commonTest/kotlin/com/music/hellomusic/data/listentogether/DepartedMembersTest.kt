package com.music.hellomusic.data.listentogether

import kotlin.test.Test
import kotlin.test.assertEquals

/** Who the party is told has left. */
class DepartedMembersTest {

    private fun member(id: String, user: String = "u-$id", connected: Boolean = true) =
        PartyMember(memberId = id, userId = user, displayName = id, connected = connected)

    @Test
    fun `everyone gone from the list has left`() {
        val before = listOf(member("a"), member("b"), member("c"))
        assertEquals(listOf("b", "c"), departedMembers(before, listOf(member("a"))).map { it.memberId })
    }

    @Test
    fun `a dropped connection is not a departure`() {
        val after = listOf(member("a"), member("b", connected = false))
        assertEquals(emptyList(), departedMembers(listOf(member("a"), member("b")), after))
    }

    @Test
    fun `joining says nothing and neither does rejoining under a new id`() {
        assertEquals(emptyList(), departedMembers(listOf(member("a")), listOf(member("a"), member("b"))))
        val back = listOf(member("a"), member("b2", user = "u-b"))
        assertEquals(emptyList(), departedMembers(listOf(member("a"), member("b")), back))
    }

    @Test
    fun `members without a user id are told apart by membership`() {
        val before = listOf(member("a", user = ""), member("b", user = ""))
        assertEquals(listOf("b"), departedMembers(before, listOf(member("a", user = ""))).map { it.memberId })
    }
}
