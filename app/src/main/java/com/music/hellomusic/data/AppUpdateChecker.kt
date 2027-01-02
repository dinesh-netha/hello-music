package com.music.hellomusic.data

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import com.music.hellomusic.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Hello Music's update channel: the releases of its public GitHub repository
 * (BuildConfig.UPDATE_GITHUB_REPO). Publishing a release there with its APKs
 * attached is all it takes; this finds it and offers it.
 *
 * It looks when the app starts and every [POLL_INTERVAL_MS] while it runs,
 * takes the highest version that has an APK this phone can run (its own
 * processor's file if there is one, else the universal one), and shows the
 * release's name and notes.
 *
 * GitHub answers 60 anonymous questions an hour per address, and phones on
 * mobile data share addresses. When it refuses, the public "latest release"
 * link still names the version; that update opens in the browser instead.
 *
 * Two flows come out: [available], the newest release this build can update
 * to (the top bar's icon), and [prompt], the one to pop up now, which leaves
 * out a release the user dismissed or snoozed ("Remind Me Later").
 *
 * The update itself stays in the app: the APK is downloaded into the cache,
 * checked against the size and SHA-256 GitHub publishes for it, and handed to
 * the system installer. Installing over the app keeps its data, so settings,
 * library and the saved queue survive.
 */
object AppUpdateChecker {

    private const val TAG = "HelloUpdates"

    data class UpdateInfo(
        val version: String,
        /** Where to send the user when the in-app download cannot be used. */
        val releaseUrl: String,
        val apkUrl: String?,
        val apkSha256: String? = null,
        val apkSize: Long? = null,
        val title: String = "",
        val description: String? = null,
        val features: List<String> = emptyList(),
        /** The picture over "what's new", when the release has one. */
        val imageUrl: String? = null,
        /** The update cannot be put off. GitHub releases have no such mark, so nothing sets it today. */
        val mandatory: Boolean = false,
    ) {
        /** Markdown "what's new", built from [description] and [features]. */
        val notes: String?
            get() = (listOfNotNull(description) + features.map { "- $it" }).joinToString("\n").ifEmpty { null }
    }

    private const val CACHE_SUBDIR = "updates"
    private const val POLL_INTERVAL_MS = 30 * 60 * 1000L
    private const val POLL_RETRY_MIN_MS = 60 * 1000L
    private const val PROMPT_TICK_MS = 60 * 1000L
    private const val MAX_FEATURES = 20
    private val REMIND_LATER_MS = TimeUnit.HOURS.toMillis(BuildConfig.UPDATE_REMIND_HOURS.toLong())

    private const val PREFS = "update_prompts"
    private const val KEY_DISMISSED = "dismissed_version"
    private const val KEY_SNOOZED = "snoozed_version"
    private const val KEY_SNOOZED_UNTIL = "snoozed_until"

    private val json = Json { ignoreUnknownKeys = true }

    /** Whether this build has an update channel at all (the TV build does not). */
    val enabled: Boolean
        get() = BuildConfig.UPDATE_GITHUB_REPO.isNotBlank()

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    private val _prompt = MutableStateFlow<UpdateInfo?>(null)
    val prompt = _prompt.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    @Volatile
    private var prefs: SharedPreferences? = null
    private var liveJob: Job? = null

    /**
     * Starts the channel: a check now, then the poll, for as long as [scope]
     * lives. Calling it again while it runs does nothing.
     */
    @Synchronized
    fun start(context: Context, scope: CoroutineScope) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!enabled || liveJob?.isActive == true) return
        liveJob = scope.launch(Dispatchers.IO) {
            launch { promptTicker() }
            pollLoop()
        }
    }

    /** Asks GitHub once. False when it could not be asked; what was known before then stands. */
    suspend fun check(): Boolean = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext false
        runCatching { checkReleases() || checkLatestLink() }
            .onFailure { Log.d(TAG, "update check failed: ${it.message}") }
            .getOrDefault(false)
    }

    /** The full answer: every recent release with its notes and files. */
    private fun checkReleases(): Boolean {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_GITHUB_REPO}/releases?per_page=20")
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache")
            .build()
        val body = Http.transportClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.d(TAG, "GitHub releases answered ${response.code}")
                return false
            }
            response.body?.string()
        } ?: return false
        val releases = json.parseToJsonElement(body) as? JsonArray ?: return false
        offer(pickUpdate(releases, BuildConfig.VERSION_NAME, Build.SUPPORTED_ABIS.toList()))
        return true
    }

    /** The short answer, outside the API's limit: where "latest release" leads names its version, and no more. */
    private fun checkLatestLink(): Boolean {
        val client = Http.transportClient.newBuilder().followRedirects(false).build()
        val request = Request.Builder()
            .url("https://github.com/${BuildConfig.UPDATE_GITHUB_REPO}/releases/latest")
            .head()
            .build()
        val target = client.newCall(request).execute().use { it.header("Location") } ?: return false
        val version = versionFromReleaseLink(target) ?: return false
        val known = _available.value
        if (known?.version == version) return true // already known, with its file
        offer(
            UpdateInfo(version = version, releaseUrl = target, apkUrl = null, title = "Hello Music v$version")
                .takeIf { isNewer(version, BuildConfig.VERSION_NAME) },
        )
        return true
    }

    private fun offer(info: UpdateInfo?) {
        _available.value = info
        recomputePrompt()
    }

    /** Polls for good; a check that failed is tried again sooner (after a minute, doubling). */
    private suspend fun pollLoop() {
        var retry = POLL_RETRY_MIN_MS
        while (coroutineContext.isActive) {
            if (check()) {
                retry = POLL_RETRY_MIN_MS
                delay(POLL_INTERVAL_MS)
            } else {
                delay(retry)
                retry = (retry * 2).coerceAtMost(POLL_INTERVAL_MS)
            }
        }
    }

    /** Re-evaluates the prompt each minute, so a snooze that runs out brings the popup back on time. */
    private suspend fun promptTicker() {
        while (coroutineContext.isActive) {
            delay(PROMPT_TICK_MS)
            recomputePrompt()
        }
    }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonObject.flag(key: String) = this[key]?.jsonPrimitive?.booleanOrNull == true

    /**
     * The update GitHub's [releases] offer a build at [currentVersion] on a
     * phone that runs [abis] (best first), or null when there is none.
     *
     * Drafts and pre-releases don't count, nor does a release without an APK
     * this phone can run: one whose files are still uploading is offered once
     * they are there.
     */
    internal fun pickUpdate(releases: JsonArray, currentVersion: String, abis: List<String>): UpdateInfo? =
        releases.asSequence()
            .filterIsInstance<JsonObject>()
            .filterNot { it.flag("draft") || it.flag("prerelease") }
            .mapNotNull { release -> releaseVersion(release.str("tag_name"))?.let { it to release } }
            .filter { (version, _) -> isNewer(version, currentVersion) }
            .sortedWith { a, b -> if (isNewer(a.first, b.first)) -1 else if (isNewer(b.first, a.first)) 1 else 0 }
            .firstNotNullOfOrNull { (version, release) ->
                val assets = (release["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                pickApk(assets, abis)?.let { toUpdate(version, release, it) }
            }

    private fun toUpdate(version: String, release: JsonObject, apk: JsonObject): UpdateInfo {
        val downloadUrl = apk.str("browser_download_url")?.takeIf { it.startsWith("https://") }
        val sha256 = apk.str("digest")?.lowercase()?.removePrefix("sha256:")?.takeIf { Regex("[0-9a-f]{64}").matches(it) }
        val notes = parseNotes(release.str("body").orEmpty())
        return UpdateInfo(
            version = version,
            releaseUrl = release.str("html_url")?.takeIf { it.startsWith("https://") }
                ?: "https://github.com/${BuildConfig.UPDATE_GITHUB_REPO}/releases",
            // Without a checksum the app can't tell what it downloaded, so it
            // doesn't install it: the release opens in the browser instead.
            apkUrl = downloadUrl?.takeIf { sha256 != null },
            apkSha256 = sha256,
            apkSize = apk["size"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 },
            title = release.str("name") ?: "Hello Music v$version",
            description = notes.description,
            features = notes.features,
            imageUrl = notes.imageUrl,
        )
    }

    /** What each processor's APK has in its name. x86_64 comes before anything that would match "x86". */
    private val ABI_MARKS = mapOf(
        "arm64-v8a" to listOf("arm64"),
        "armeabi-v7a" to listOf("armeabi", "armv7", "arm32", "v7a"),
        "x86_64" to listOf("x86_64", "x86-64", "x64"),
        "x86" to listOf("x86"),
    )

    /** APKs that may sit beside the phone's in a release, but aren't it. */
    private val OTHER_APK = Regex("(^|[-_. ])(tv|wear|watch|dev|debug|unsigned)([-_. ]|$)")

    /** Which processor an APK's name says it is for; null is the universal one. */
    private fun abiOf(name: String): String? =
        ABI_MARKS.entries.firstOrNull { (_, marks) -> marks.any(name::contains) }?.key

    /** The release file for this phone: the one for its best processor type, else the universal one, else none. */
    internal fun pickApk(assets: List<JsonObject>, abis: List<String>): JsonObject? {
        val apks = assets.mapNotNull { asset ->
            val name = asset.str("name")?.lowercase() ?: return@mapNotNull null
            val uploaded = (asset.str("state") ?: "uploaded") == "uploaded"
            (abiOf(name) to asset).takeIf { uploaded && name.endsWith(".apk") && !OTHER_APK.containsMatchIn(name) }
        }
        return abis.firstNotNullOfOrNull { abi -> apks.firstOrNull { it.first == abi } }?.second
            ?: apks.firstOrNull { it.first == null }?.second
    }

    /** "v1.3.2" and "1.3.2" are versions; any other tag ("models", "nightly") is not a release of the app. */
    internal fun releaseVersion(tag: String?): String? =
        tag?.trim()?.removePrefix("v")?.takeIf { Regex("""\d+(\.\d+)+(-[\w.]+)?""").matches(it) }

    /** The version a ".../releases/tag/v1.3.2" link points at. */
    internal fun versionFromReleaseLink(link: String): String? =
        link.takeIf { it.startsWith("https://github.com/") && "/releases/tag/" in it }
            ?.substringAfterLast("/releases/tag/")?.let(::releaseVersion)

    internal data class Notes(val description: String?, val features: List<String>, val imageUrl: String?)

    private val HEADING = Regex("""^#{1,6}\s+(.*)$""")
    private val BULLET = Regex("""^[-*+]\s+(.*)$""")
    /** Sections about the files rather than the app; the update picks the file itself. */
    private val FILE_SECTION = Regex("which file|download|install|checksum|sha-?256", RegexOption.IGNORE_CASE)
    private val IMAGE = Regex("""!\[[^\]]*]\((https://[^)\s]+)[^)]*\)|<img[^>]*\ssrc="(https://[^"]+)"[^>]*>""")

    /**
     * A release's Markdown as the popup shows it: the text before the first
     * list as the description, every list item as a feature, and the first
     * picture. Headings, and the sections about which file to take, are left out.
     */
    internal fun parseNotes(markdown: String): Notes {
        val image = IMAGE.find(markdown)?.let { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } }
        val description = mutableListOf<String>()
        val features = mutableListOf<String>()
        var skipping = false
        for (raw in markdown.replace(IMAGE, "").lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val heading = HEADING.find(line)
            if (heading != null) {
                skipping = FILE_SECTION.containsMatchIn(heading.groupValues[1])
                continue
            }
            if (skipping) continue
            val bullet = BULLET.find(line)
            when {
                bullet != null -> features += plain(bullet.groupValues[1])
                features.isEmpty() -> description += plain(line)
            }
        }
        return Notes(
            description = description.joinToString("\n").ifBlank { null },
            features = features.filter { it.isNotBlank() }.take(MAX_FEATURES),
            imageUrl = image,
        )
    }

    /** Markdown's bold, code and link marks taken off a line. */
    private fun plain(text: String): String = text
        .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
        .replace("**", "").replace("__", "").replace("`", "")
        .trim()

    private fun recomputePrompt() {
        val info = _available.value
        _prompt.value = info?.takeIf { shouldPrompt(it, prefs, System.currentTimeMillis()) }
    }

    internal fun shouldPrompt(info: UpdateInfo, prefs: SharedPreferences?, now: Long): Boolean {
        if (info.mandatory) return true
        if (prefs == null) return true
        if (prefs.getString(KEY_DISMISSED, null) == info.version) return false
        val snoozedUntil = prefs.getLong(KEY_SNOOZED_UNTIL, 0L)
        return !(prefs.getString(KEY_SNOOZED, null) == info.version && now < snoozedUntil)
    }

    /** "Remind Me Later": hide this release's popup for [REMIND_LATER_MS]. */
    fun remindLater(info: UpdateInfo) {
        if (info.mandatory) return
        prefs?.edit {
            putString(KEY_SNOOZED, info.version)
            putLong(KEY_SNOOZED_UNTIL, System.currentTimeMillis() + REMIND_LATER_MS)
        }
        recomputePrompt()
    }

    /** Close: never pop this release up again (a newer one still will; the top-bar icon stays). */
    fun dismiss(info: UpdateInfo) {
        if (info.mandatory) return
        prefs?.edit { putString(KEY_DISMISSED, info.version) }
        recomputePrompt()
    }

    /**
     * Wipes any APK left over from a previous run. Called once at cold start
     * so a downloaded update is only ever "Install Now" for the session that
     * downloaded it — the next launch starts clean rather than trying to work
     * out whether a leftover file is still good.
     */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach { it.delete() }
    }

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. A finished file survives a cancelled dialog: until
     * the state is reset, "Install Now" comes straight back without a second
     * download.
     */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        runCatching {
            val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            // Drop anything left over from an earlier attempt.
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, "hello-music-${info.version}.apk")

            val request = Request.Builder().url(url).build()
            val digest = MessageDigest.getInstance("SHA-256")
            var readTotal = 0L
            Http.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body ?: error("Empty download body")
                val total = body.contentLength().takeIf { it > 0 } ?: info.apkSize

                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) {
                                target.delete()
                                _download.value = DownloadState.Idle
                                return@withContext
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            readTotal += read
                            total?.let {
                                _download.value =
                                    DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            val expectedSize = info.apkSize
            val failure = when {
                expectedSize != null && readTotal != expectedSize -> "Downloaded APK size does not match the release"
                !actual.equals(info.apkSha256, ignoreCase = true) ->
                    "Downloaded APK failed its SHA-256 check"
                else -> null
            }
            if (failure != null) {
                // Never leave a file that failed verification where a later
                // install could pick it up.
                target.delete()
                error(failure)
            }
            _download.value = DownloadState.Ready(target)
        }.onFailure { error ->
            _download.value = if (downloadCancelled) {
                DownloadState.Idle
            } else {
                DownloadState.Failed(error.message ?: "Download failed")
            }
        }
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     * Some TV builds have no such settings screen; there the installer is
     * launched anyway and shows its own "not allowed" prompt with a way in.
     */
    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        // Digest and size are checked before this point; also refuse an APK
        // that is a different package, which would otherwise hand the user a
        // silent failed install after a 100 MB download.
        //
        // Reported through the download state, never thrown: both the phone
        // and TV dialogs call this straight from a click handler, so an
        // exception here would crash the app (e.g. a dev build offered the
        // release package).
        val archive = runCatching { context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return
        }
        // GitHub names versions but not version codes, and Android refuses an
        // APK whose code is lower than the installed one.
        if (archive != null && PackageInfoCompat.getLongVersionCode(archive) <= BuildConfig.VERSION_CODE) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not newer than this version")
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK,
                ),
        )
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val clean = raw.trim().removePrefix("v")
        val dash = clean.indexOf('-')
        val base = if (dash >= 0) clean.substring(0, dash) else clean
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build is treated as older than a plain release of
     * the same numbers, since the beta by definition predates it.
     */
    internal fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }
}
