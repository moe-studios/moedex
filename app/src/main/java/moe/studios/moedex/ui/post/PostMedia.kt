package moe.studios.moedex.ui.post

import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.size.Precision
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.zoomable.Viewport
import me.saket.telephoto.zoomable.ZoomableContentLocation
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.zoomable
import me.saket.telephoto.zoomable.spatial.CoordinateSpace
import me.saket.telephoto.zoomable.spatial.isSpecified
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.ZoomSpec
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.ui.common.appContainer
import moe.studios.moedex.ui.common.siteImageRequest

/** One post's file, filling the page: zoomable images, looping videos, or a way out for the rest. */
@Composable
fun PostMedia(
    post: Post,
    site: Site,
    isCurrent: Boolean,
    preferOriginal: Boolean,
    autoplay: Boolean,
    muted: Boolean,
    notes: List<Note>?,
    showNotes: Boolean,
    onTap: () -> Unit,
    onControllerVisibility: (Boolean) -> Unit,
    onOpenInBrowser: () -> Unit,
    onNoteSelected: (Note) -> Unit,
) {
    val url = post.displayUrl(preferOriginal)
    when {
        url == null -> Unavailable(
            post,
            site,
            "This post's file isn't available here. The site may hide it from visitors or from apps.",
            onOpenInBrowser,
        )
        post.kind == MediaKind.Video -> VideoPlayer(
            url = url,
            previewUrl = post.previewUrl,
            site = site,
            isActive = isCurrent,
            autoplay = autoplay,
            muted = muted,
            onControllerVisibility = onControllerVisibility,
            onOpenInBrowser = onOpenInBrowser,
        )
        post.kind == MediaKind.Unsupported && url == post.previewUrl -> Unavailable(
            post,
            site,
            "Moedex can't show ${post.fileExt?.uppercase() ?: "this kind of"} files.",
            onOpenInBrowser,
        )
        else -> Picture(post, site, url, notes, showNotes, onTap, onOpenInBrowser, onNoteSelected)
    }
}

/**
 * A zoomable image. Coil decodes it whole, up to [MAX_SIDE] pixels a side: telephoto's tiled
 * decoding mis-renders progressive JPEGs, which many boorus serve as samples.
 */
@Composable
private fun Picture(
    post: Post,
    site: Site,
    url: String,
    notes: List<Note>?,
    showNotes: Boolean,
    onTap: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onNoteSelected: (Note) -> Unit,
) {
    val context = LocalContext.current
    val zoomState = rememberZoomableState(ZoomSpec(maxZoomFactor = 4f))
    var attempt by remember(url) { mutableIntStateOf(0) }
    val request = remember(url, site.url, attempt) {
        ImageRequest.Builder(context)
            .data(url)
            .httpHeaders(NetworkHeaders.Builder().set("Referer", "${site.url}/").build())
            // The grid's thumbnail stands in until the full image arrives.
            .placeholderMemoryCacheKey(post.previewUrl)
            .size(MAX_SIDE, MAX_SIDE)
            .precision(Precision.INEXACT)
            .build()
    }
    val painter = rememberAsyncImagePainter(request)
    val state by painter.state.collectAsState()

    // The post's own size places the content before it loads, so the placeholder sits where the image will.
    LaunchedEffect(zoomState, post.width, post.height, state) {
        val size = if (post.width > 0 && post.height > 0) {
            Size(post.width.toFloat(), post.height.toFloat())
        } else {
            painter.intrinsicSize.takeIf { it.isSpecified }
        }
        zoomState.setContentLocation(ZoomableContentLocation.scaledInsideAndCenterAligned(size))
    }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painter,
            contentDescription = "Post ${post.id}",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .zoomable(zoomState, onClick = { onTap() }),
        )
        when (state) {
            is AsyncImagePainter.State.Loading, AsyncImagePainter.State.Empty -> CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.7f),
                strokeWidth = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(20.dp)
                    .size(20.dp),
            )
            is AsyncImagePainter.State.Error -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            ) {
                Text("Couldn't load the image.", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { attempt++ }) { Text("Try again") }
                    FilledTonalButton(onClick = onOpenInBrowser) { Text("Open on ${site.name}") }
                }
            }
            is AsyncImagePainter.State.Success -> if (showNotes && notes != null) {
                NotesLayer(notes = notes, post = post, bounds = zoomedImageBounds(zoomState), onNoteSelected = onNoteSelected)
            }
        }
    }
}

/** Where the whole image sits in the viewer right now, zoomed and panned, even the parts off screen. */
@kotlin.OptIn(ExperimentalTelephotoApi::class)
private fun zoomedImageBounds(state: ZoomableState): Rect = with(state.coordinateSystem) {
    val bounds = contentBounds(clipToViewport = false)
    if (bounds.isSpecified) bounds.rectIn(CoordinateSpace.Viewport) else Rect.Zero
}

/** Note boxes drawn over the image where it is right now, zoomed or not. */
@Composable
private fun NotesLayer(notes: List<Note>, post: Post, bounds: Rect, onNoteSelected: (Note) -> Unit) {
    if (post.width <= 0 || post.height <= 0 || bounds.isEmpty) return
    val density = LocalDensity.current
    val scaleX = bounds.width / post.width
    val scaleY = bounds.height / post.height
    Box(Modifier.fillMaxSize()) {
        notes.forEach { note ->
            val width = with(density) { (note.width * scaleX).toDp() }
            val height = with(density) { (note.height * scaleY).toDp() }
            Box(
                Modifier
                    .offset { IntOffset((bounds.left + note.x * scaleX).toInt(), (bounds.top + note.y * scaleY).toInt()) }
                    .size(width, height)
                    .background(Color(0x33FFFFEE))
                    .border(1.dp, Color.Black.copy(alpha = 0.7f))
                    .clickable { onNoteSelected(note) },
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayer(
    url: String,
    previewUrl: String?,
    site: Site,
    isActive: Boolean,
    autoplay: Boolean,
    muted: Boolean,
    onControllerVisibility: (Boolean) -> Unit,
    onOpenInBrowser: () -> Unit,
) {
    if (!isActive) {
        // Only the page in view holds a player; neighbours show their poster.
        AsyncImage(
            model = siteImageRequest(previewUrl, site),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val context = LocalContext.current
    val okHttp = appContainer().okHttp
    val player = remember(url) {
        val dataSource = OkHttpDataSource.Factory(okHttp).setDefaultRequestProperties(mapOf("Referer" to "${site.url}/"))
        // If a device's preferred decoder can't handle a file, the next one gets a turn.
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(url))
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = autoplay
                prepare()
            }
    }
    var failed by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }

    val visibility by rememberUpdatedState(onControllerVisibility)
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setShowNextButton(false)
                    setShowPreviousButton(false)
                    controllerShowTimeoutMs = 2500
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { visibility(it == View.VISIBLE) })
                }
            },
            update = { it.player = player },
            // The player's own controls sit between the viewer's top and bottom bars.
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(top = 64.dp, bottom = 72.dp),
        )
        if (failed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.8f), MaterialTheme.shapes.medium)
                    .padding(24.dp),
            ) {
                Text("This video won't play on this device.", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        failed = false
                        player.prepare()
                        player.play()
                    }) { Text("Try again") }
                    FilledTonalButton(onClick = onOpenInBrowser) { Text("Open on ${site.name}") }
                }
            }
        }
    }
}

private const val MAX_SIDE = 4096

@Composable
private fun Unavailable(post: Post, site: Site, message: String, onOpenInBrowser: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (post.previewUrl != null) {
            AsyncImage(
                model = siteImageRequest(post.previewUrl, site),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alpha = 0.25f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp),
        ) {
            Text(
                message,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp),
            )
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onOpenInBrowser) { Text("Open on ${site.name}") }
        }
    }
}
