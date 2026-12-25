package com.music.hellomusic.data.webdav

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * In-memory credentials for [com.music.hellomusic.data.Http]'s interceptor.
 *
 * Held outside SharedPreferences so the network layer never touches prefs:
 * [com.music.hellomusic.data.settings.AppSettings] publishes here on init and
 * on every WebDAV edit.
 */
object WebDavAuth {
    @Volatile private var origin: String? = null
    @Volatile var authHeader: String? = null
        private set

    /** The saved server's address, and [header] as WebDavConfig derives it. */
    fun update(serverUrl: String?, header: String?) {
        origin = serverUrl?.let(::originOf)
        authHeader = header
    }

    /**
     * Whether a request to [url] is one to the saved server: same scheme, host
     * and port. The host alone isn't enough. A password saved for an https
     * server must not go out over http, nor to something else on that machine.
     */
    fun shouldAuthorize(url: String): Boolean =
        !authHeader.isNullOrBlank() && origin != null && originOf(url) == origin

    private fun originOf(url: String): String? =
        url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}:${it.port}" }
}
