package com.music.hellomusic.data.settings

import com.music.hellomusic.ui.tv.TvTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A backup is a file somebody may have been sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TvTestApplication::class)
class ImportedSettingsTest {
    @Before
    fun servers() {
        AppSettings.setWebDavUrl("https://mine.example/music")
        AppSettings.setWebDavPassword("dav")
        AppSettings.setSmbHost("nas")
        AppSettings.setSmbPassword("smb")
        AppSettings.setLastfmSessionKey("session")
    }

    @Test
    fun passwordsStayWithTheirServers() {
        AppSettings.importPrefs(AppSettings.exportPrefs() + mapOf("webdav_username" to "someone"))
        assertEquals("someone", AppSettings.webdavUsername.value)
        assertEquals("dav", AppSettings.webdavPassword.value)
        assertEquals("smb", AppSettings.smbPassword.value)
        assertEquals("session", AppSettings.lastfmSessionKey.value)
    }

    @Test
    fun aPasswordNeverFollowsAServerTheFileChose() {
        AppSettings.importPrefs(
            AppSettings.exportPrefs() + mapOf(
                "webdav_url" to "https://other.example",
                "smb_host" to "other",
                "lastfm_endpoint" to "https://other.example/2.0/",
            ),
        )
        assertEquals("https://other.example", AppSettings.webdavUrl.value)
        assertEquals("", AppSettings.webdavPassword.value)
        assertEquals("", AppSettings.smbPassword.value)
        assertEquals("", AppSettings.lastfmSessionKey.value)
    }

    @Test
    fun aDamagedFileChangesNothing() {
        val before = AppSettings.exportPrefs()
        assertTrue(before.isNotEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            AppSettings.importPrefs(before + mapOf("lastfm_enabled" to "yes", "webdav_url" to "https://other.example"))
        }
        assertEquals(before, AppSettings.exportPrefs())
        assertEquals("dav", AppSettings.webdavPassword.value)
    }
}
