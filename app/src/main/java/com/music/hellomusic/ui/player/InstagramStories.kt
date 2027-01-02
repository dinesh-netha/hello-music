package com.music.hellomusic.ui.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.music.hellomusic.BuildConfig

/**
 * The intent that opens Instagram's story editor on [media], or null when
 * Instagram isn't on this phone or takes no such file.
 *
 * With a Facebook app id built in ([BuildConfig.FACEBOOK_APP_ID]) this is Meta's
 * documented ADD_TO_STORY. Instagram has refused that intent without an id since
 * January 2023, with an error of its own, so without one it is never tried:
 * the file goes to the "Stories" entry Instagram lists in the system share sheet,
 * which needs no id and opens the same editor. If a later version of
 * Instagram has no such entry, its general share screen opens instead.
 *
 * https://developers.facebook.com/docs/instagram-platform/sharing-to-stories
 */
internal fun instagramStoryIntent(
    context: Context,
    media: Uri,
    mimeType: String,
    facebookAppId: String = BuildConfig.FACEBOOK_APP_ID,
): Intent? {
    val packages = context.packageManager
    if (facebookAppId.isNotBlank()) {
        val story = Intent(ADD_TO_STORY)
            .setPackage(INSTAGRAM)
            .setDataAndType(media, mimeType)
            .putExtra("source_application", facebookAppId)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (story.resolveActivity(packages) != null) return story
    }
    val send = Intent(Intent.ACTION_SEND)
        .setPackage(INSTAGRAM)
        .setType(mimeType)
        .putExtra(Intent.EXTRA_STREAM, media)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val targets = packages.queryIntentActivities(send, 0).map { it.activityInfo }
    if (targets.isEmpty()) return null
    targets.firstOrNull { it.name.substringAfterLast('.').contains("story", ignoreCase = true) }
        ?.let { send.setClassName(it.packageName, it.name) }
    return send
}

internal const val INSTAGRAM = "com.instagram.android"
internal const val ADD_TO_STORY = "com.instagram.share.ADD_TO_STORY"
