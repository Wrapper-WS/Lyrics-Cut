package com.example.media

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.example.R
import com.example.data.VideoProject
import com.example.data.combinePostText

data class InstalledShareApps(
    val metricoolInstalled: Boolean = false,
    val metricoolAcceptsVideoShare: Boolean = false,
    val bufferInstalled: Boolean = false,
    val tikTokInstalled: Boolean = false,
    val youTubeInstalled: Boolean = false
) {
    val otherInstalledLabels: List<String>
        get() = buildList {
            if (bufferInstalled) add("Buffer")
            if (tikTokInstalled) add("TikTok")
            if (youTubeInstalled) add("YouTube")
        }
}

sealed interface ShareLaunchResult {
    data class OpenedMetricool(val textCopied: Boolean) : ShareLaunchResult
    data class OpenedShareSheet(
        val textCopied: Boolean,
        val metricoolMissing: Boolean = false
    ) : ShareLaunchResult
    data object MissingVideoFile : ShareLaunchResult
}

object VideoShareHelper {
    const val METRICOOL_PACKAGE = "com.ionicframework.metricool185346"
    const val BUFFER_PACKAGE = "org.buffer.android"
    val TIKTOK_PACKAGES = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
    const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun copyPostTextToClipboard(context: Context, text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("LyricCut post", clean))
            true
        }.getOrDefault(false)
    }

    fun copyCaptionToClipboard(context: Context, caption: String): Boolean =
        copyPostTextToClipboard(context, caption)

    fun detectInstalledApps(context: Context): InstalledShareApps {
        val pm = context.packageManager
        val metricoolInstalled = isPackageInstalled(pm, METRICOOL_PACKAGE)
        val probeIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            setPackage(METRICOOL_PACKAGE)
        }
        val metricoolAcceptsVideoShare = metricoolInstalled && resolveSendActivity(pm, probeIntent)
        return InstalledShareApps(
            metricoolInstalled = metricoolInstalled,
            metricoolAcceptsVideoShare = metricoolAcceptsVideoShare,
            bufferInstalled = isPackageInstalled(pm, BUFFER_PACKAGE),
            tikTokInstalled = TIKTOK_PACKAGES.any { isPackageInstalled(pm, it) },
            youTubeInstalled = isPackageInstalled(pm, YOUTUBE_PACKAGE)
        )
    }

    /**
     * Copies caption + optional description to the clipboard and opens Metricool directly with
     * the MP4 via FileProvider (with read permission). Falls back to the Android share sheet if
     * Metricool is not installed or cannot handle the video share intent directly.
     */
    fun sendToMetricool(
        context: Context,
        project: VideoProject,
        overrideShareUri: Uri? = null
    ): ShareLaunchResult {
        val uri = overrideShareUri ?: VideoExporter.resolveShareUri(context, project)
            ?: return ShareLaunchResult.MissingVideoFile

        val postText = combinePostText(project.caption, project.description)
        val textCopied = copyPostTextToClipboard(context, postText)

        val directIntent = buildSendIntent(
            context = context,
            uri = uri,
            title = project.title,
            postText = postText
        ).apply {
            setPackage(METRICOOL_PACKAGE)
        }

        val pm = context.packageManager
        val metricoolInstalled = isPackageInstalled(pm, METRICOOL_PACKAGE)
        if (metricoolInstalled && resolveSendActivity(pm, directIntent)) {
            runCatching {
                context.grantUriPermission(
                    METRICOOL_PACKAGE,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val launched = runCatching {
                context.startActivity(directIntent)
                true
            }.getOrDefault(false)
            if (launched) {
                return ShareLaunchResult.OpenedMetricool(textCopied = textCopied)
            }
        }

        openShareChooser(context, uri, project.title, postText)
        return ShareLaunchResult.OpenedShareSheet(
            textCopied = textCopied,
            metricoolMissing = !metricoolInstalled
        )
    }

    /**
     * Copies caption + optional description (when non-blank) and opens the standard Android
     * share sheet with the MP4 via FileProvider (Buffer, TikTok, YouTube, and other apps).
     */
    fun shareToAnotherApp(
        context: Context,
        project: VideoProject,
        overrideShareUri: Uri? = null
    ): ShareLaunchResult {
        val uri = overrideShareUri ?: VideoExporter.resolveShareUri(context, project)
            ?: return ShareLaunchResult.MissingVideoFile

        val postText = combinePostText(project.caption, project.description)
        val textCopied = copyPostTextToClipboard(context, postText)

        openShareChooser(context, uri, project.title, postText)
        return ShareLaunchResult.OpenedShareSheet(
            textCopied = textCopied,
            metricoolMissing = false
        )
    }

    fun shareVideo(
        context: Context,
        project: VideoProject,
        overrideShareUri: Uri? = null
    ): ShareLaunchResult = shareToAnotherApp(context, project, overrideShareUri)

    private fun openShareChooser(
        context: Context,
        uri: Uri,
        title: String,
        postText: String
    ) {
        val shareIntent = buildSendIntent(
            context = context,
            uri = uri,
            title = title,
            postText = postText
        )
        val chooser = Intent.createChooser(
            shareIntent,
            context.getString(R.string.post_share_chooser_title)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun buildSendIntent(
        context: Context,
        uri: Uri,
        title: String,
        postText: String
    ): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, title)
        if (postText.isNotEmpty()) {
            putExtra(Intent.EXTRA_TEXT, postText)
        }
        clipData = ClipData.newUri(context.contentResolver, title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)

    private fun resolveSendActivity(pm: PackageManager, intent: Intent): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0)) != null
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, 0) != null
        }
}
