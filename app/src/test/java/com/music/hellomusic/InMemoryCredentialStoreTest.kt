package com.music.hellomusic

import android.content.SharedPreferences
import com.music.hellomusic.auth.EncryptedPrefs.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The credential store of a phone whose Keystore can't be used, updating from a build that kept a plain file. */
class InMemoryCredentialStoreTest {

    /** Stands in for the plain file; an in-memory store without one of its own behaves as preferences do. */
    private fun legacy(vararg entries: Pair<String, String>): SharedPreferences =
        InMemorySharedPreferences().apply {
            edit().apply { entries.forEach { (key, value) -> putString(key, value) } }.commit()
        }

    @Test
    fun `a login saved by an older build is still there after the update`() {
        val file = legacy("cookie" to "old")
        assertEquals("old", InMemorySharedPreferences(file).getString("cookie", null))
        // Startup writes the restored cookie back unchanged: the file must survive that.
        InMemorySharedPreferences(file).edit().putString("cookie", "old").apply()
        assertEquals("old", InMemorySharedPreferences(file).getString("cookie", null))
    }

    @Test
    fun `signing out also forgets the older build's copy`() {
        val file = legacy("cookie" to "old", "other" to "kept")
        InMemorySharedPreferences(file).edit().remove("cookie").apply()
        assertNull(file.getString("cookie", null))
        assertEquals("kept", file.getString("other", null))
    }

    @Test
    fun `a new login is never written to the plain file`() {
        val file = legacy("cookie" to "old")
        val store = InMemorySharedPreferences(file)
        store.edit().putString("cookie", "new").putString("token", "secret").apply()
        assertEquals("new", store.getString("cookie", null))
        assertEquals(emptyMap<String, Any?>(), file.all)
    }
}
