package moe.studios.moedex.data

import android.app.DownloadManager
import android.content.Context
import android.os.Environment
import androidx.core.net.toUri
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Site

/** Saves posts' files with the system's download manager, into Pictures/Moedex or Movies/Moedex. */
class Downloader(context: Context, private val userAgent: String) {

    private val manager = context.getSystemService(DownloadManager::class.java)

    /** Queues the post's original file; returns the file name, or null when there's nothing to save. */
    fun download(site: Site, post: Post): String? {
        val url = (if (post.kind == MediaKind.Video) post.displayUrl(preferOriginal = true) else null)
            ?: post.fileUrl
            ?: post.sampleUrl
            ?: return null
        val ext = Post.extensionOf(url) ?: post.fileExt ?: "jpg"
        val name = "${site.host}-${post.id}.$ext"
        val directory = if (post.kind == MediaKind.Video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val request = DownloadManager.Request(url.toUri())
            .setTitle(name)
            .setDescription(site.name)
            .addRequestHeader("User-Agent", userAgent)
            .addRequestHeader("Referer", "${site.url}/")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(directory, "Moedex/$name")
        manager.enqueue(request)
        return name
    }
}
