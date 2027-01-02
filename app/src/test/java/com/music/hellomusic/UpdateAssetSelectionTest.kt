package com.music.hellomusic

import com.music.hellomusic.data.AppUpdateChecker
import com.music.hellomusic.data.AppUpdateChecker.UpdateInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update channel's decisions: which GitHub release and which APK this phone is offered, and when it pops up. */
class UpdateAssetSelectionTest {

    private val arm64Phone = listOf("arm64-v8a", "armeabi-v7a", "armeabi")
    private val arm32Phone = listOf("armeabi-v7a", "armeabi")

    private fun asset(name: String, digest: String? = "sha256:" + "A".repeat(64), state: String = "uploaded") =
        """{"name":"$name","state":"$state","size":1234,"digest":${digest?.let { "\"$it\"" }},
            "browser_download_url":"https://github.com/o/r/releases/download/x/$name"}"""

    private fun release(tag: String, vararg assets: String, draft: Boolean = false, pre: Boolean = false, body: String = "") =
        """{"tag_name":"$tag","name":"Hello Music $tag","draft":$draft,"prerelease":$pre,
            "html_url":"https://github.com/o/r/releases/tag/$tag","body":"$body","assets":[${assets.joinToString()}]}"""

    private fun pick(vararg releases: String, current: String = "1.3.1", abis: List<String> = arm64Phone) =
        AppUpdateChecker.pickUpdate(Json.parseToJsonElement("[${releases.joinToString()}]").jsonArray, current, abis)

    private val both = arrayOf(asset("HelloMusic-1.3.2-arm64.apk"), asset("HelloMusic-1.3.2.apk"))

    @Test
    fun `each phone gets the file for its processor`() {
        val arm64 = pick(release("v1.3.2", *both))!!
        assertEquals("1.3.2", arm64.version)
        assertTrue(arm64.apkUrl!!.endsWith("/HelloMusic-1.3.2-arm64.apk"))
        assertEquals("a".repeat(64), arm64.apkSha256)
        assertEquals(1234L, arm64.apkSize)
        assertTrue(pick(release("v1.3.2", *both), abis = arm32Phone)!!.apkUrl!!.endsWith("/HelloMusic-1.3.2.apk"))
        assertTrue(pick(release("v1.3.2", both[1]))!!.apkUrl!!.endsWith("/HelloMusic-1.3.2.apk"))
    }

    @Test
    fun `a release with all four files gives each phone its own`() {
        val names = listOf("", "-arm64-v8a", "-armeabi-v7a", "-x86_64").map { "HelloMusic-1.3.2$it.apk" }
        val four = release("v1.3.2", *names.map { asset(it) }.toTypedArray())
        fun fileFor(vararg abis: String) = pick(four, abis = abis.toList())!!.apkUrl!!.substringAfterLast('/')
        assertEquals("HelloMusic-1.3.2-arm64-v8a.apk", fileFor(*arm64Phone.toTypedArray()))
        assertEquals("HelloMusic-1.3.2-armeabi-v7a.apk", fileFor(*arm32Phone.toTypedArray()))
        assertEquals("HelloMusic-1.3.2-x86_64.apk", fileFor("x86_64", "arm64-v8a", "x86"))
        assertEquals("HelloMusic-1.3.2.apk", fileFor("x86"))
    }

    @Test
    fun `a release this phone cannot run is not offered`() {
        assertNull(pick(release("v1.3.2", both[0]), abis = arm32Phone))
        assertNull(pick(release("v1.3.2")))
        assertNull(pick(release("v1.3.2", asset("HelloMusic-1.3.2.apk", state = "starter"))))
        assertNull(pick(release("v1.3.2", asset("HelloMusic-1.3.2-tv.apk"), asset("HelloMusic-1.3.2-dev-debug.apk"))))
        // The next one down that does run is.
        assertEquals("1.3.2", pick(release("v1.3.3", both[0]), release("v1.3.2", both[1]), abis = arm32Phone)!!.version)
    }

    @Test
    fun `the highest published version wins, whatever the order`() {
        assertEquals("1.10.0", pick(release("v1.9.0", *both), release("v1.10.0", *both), release("v1.3.2", *both))!!.version)
        assertNull(pick(release("v1.3.1", *both), release("v1.3.0", *both)))
        assertNull(pick(release("v1.4.0", *both, draft = true), release("v1.4.1", *both, pre = true), release("models", *both)))
    }

    @Test
    fun `without a checksum the release opens in the browser`() {
        val info = pick(release("v1.3.2", asset("HelloMusic-1.3.2.apk", digest = null)))!!
        assertNull(info.apkUrl)
        assertEquals("https://github.com/o/r/releases/tag/v1.3.2", info.releaseUrl)
    }

    @Test
    fun `release notes become the popup's text`() {
        val notes = AppUpdateChecker.parseNotes(
            """
            ## Hello Music v1.3.2
            <img width="1600" alt="new" src="https://github.com/user-attachments/assets/abc" />
            Faster **everywhere**.

            ### What's New
            - **New logo:** a fresh look
            * See [the site](https://example.com)

            ### Which file?
            - **HelloMusic-1.3.2.apk:** works on all phones
            """.trimIndent(),
        )
        assertEquals("Faster everywhere.", notes.description)
        assertEquals(listOf("New logo: a fresh look", "See the site"), notes.features)
        assertEquals("https://github.com/user-attachments/assets/abc", notes.imageUrl)
        assertNull(AppUpdateChecker.parseNotes("![x](http://example.com/a.png)").imageUrl)
    }

    @Test
    fun `the latest-release link names its version`() {
        assertEquals("1.3.2", AppUpdateChecker.versionFromReleaseLink("https://github.com/o/r/releases/tag/v1.3.2"))
        assertNull(AppUpdateChecker.versionFromReleaseLink("https://github.com/o/r/releases"))
        assertNull(AppUpdateChecker.versionFromReleaseLink("https://example.com/releases/tag/v1.3.2"))
    }

    @Test
    fun `dismissed and snoozed releases do not pop up, mandatory ones always do`() {
        val info = UpdateInfo(version = "1.0.1", releaseUrl = "https://github.com/o/r/releases", apkUrl = null)
        assertTrue(AppUpdateChecker.shouldPrompt(info, FakePrefs(), now = 1000))
        assertFalse(AppUpdateChecker.shouldPrompt(info, FakePrefs("dismissed_version" to "1.0.1"), now = 1000))
        val snoozed = FakePrefs("snoozed_version" to "1.0.1", "snoozed_until" to 5000L)
        assertFalse(AppUpdateChecker.shouldPrompt(info, snoozed, now = 4999))
        assertTrue("the reminder comes back when the interval is over", AppUpdateChecker.shouldPrompt(info, snoozed, now = 5000))
        // Dismissing 1.0.1 does not hide 1.0.2.
        assertTrue(AppUpdateChecker.shouldPrompt(info.copy(version = "1.0.2"), FakePrefs("dismissed_version" to "1.0.1"), 1000))
        assertTrue(AppUpdateChecker.shouldPrompt(info.copy(mandatory = true), FakePrefs("dismissed_version" to "1.0.1"), 1000))
    }

    @Test
    fun `version comparison`() {
        assertTrue(AppUpdateChecker.isNewer("1.0.10", "1.0.9"))
        assertTrue(AppUpdateChecker.isNewer("v2.0.0", "1.10.2"))
        assertTrue(AppUpdateChecker.isNewer("1.0.0", "1.0.0-beta1"))
        assertFalse(AppUpdateChecker.isNewer("1.0.0", "1.0.0"))
    }

    @Test
    fun `a different or unreadable package is refused, never thrown`() {
        assertEquals(true, AppUpdateChecker.isExpectedPackage("com.hello.music", "com.hello.music"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage("com.music.hellomusic", "com.hello.music"))
        assertEquals(false, AppUpdateChecker.isExpectedPackage(null, "com.hello.music"))
    }

    /** Just enough SharedPreferences for the prompt rules. */
    private class FakePrefs(vararg values: Pair<String, Any>) : android.content.SharedPreferences {
        private val map = values.toMap()
        override fun getString(key: String?, defValue: String?) = map[key] as? String ?: defValue
        override fun getLong(key: String?, defValue: Long) = map[key] as? Long ?: defValue
        override fun getAll(): MutableMap<String, *> = map.toMutableMap()
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = defValue
        override fun getFloat(key: String?, defValue: Float) = defValue
        override fun getBoolean(key: String?, defValue: Boolean) = defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun edit(): android.content.SharedPreferences.Editor = throw UnsupportedOperationException()
        override fun registerOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
