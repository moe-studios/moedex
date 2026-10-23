package moe.studios.moedex.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.core.net.toUri
import java.time.Instant
import kotlin.math.abs

/** Opens a link in a Custom Tab, or any browser, telling the user when there's none. */
fun openUrl(context: Context, url: String) {
    val uri = url.toUri()
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app can open links", Toast.LENGTH_SHORT).show()
        }
    }
}

fun shareText(context: Context, text: String, title: String? = null) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        title?.let { putExtra(Intent.EXTRA_TITLE, it) }
    }
    context.startActivity(Intent.createChooser(send, null))
}

suspend fun Clipboard.copyText(label: String, text: String) {
    setClipEntry(ClipData.newPlainText(label, text).toClipEntry())
}

/** True for links worth opening: sources are often free text like "Twitter" or a file name. */
fun isWebLink(text: String?): Boolean = text != null && (text.startsWith("http://") || text.startsWith("https://"))

/** "just now", "5 minutes ago", "yesterday"… */
fun relativeTime(instant: Instant): String {
    val millis = instant.toEpochMilli()
    val now = System.currentTimeMillis()
    if (abs(now - millis) < DateUtils.MINUTE_IN_MILLIS) return "just now"
    return DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS).toString()
}
