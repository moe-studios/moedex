package moe.studios.moedex.ui.post

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Note
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.data.ImageQuality
import moe.studios.moedex.ui.common.StateMessage
import moe.studios.moedex.ui.common.appViewModel
import moe.studios.moedex.ui.common.copyText
import moe.studios.moedex.ui.common.isWebLink
import moe.studios.moedex.ui.common.openUrl
import moe.studios.moedex.ui.common.shareText
import moe.studios.moedex.ui.theme.ViewerTheme

private enum class Sheet { Info, Comments }

@Composable
fun ViewerScreen(onBack: (index: Int) -> Unit, onSearch: (siteId: String, query: String) -> Unit) {
    val viewModel = appViewModel { container, handle -> ViewerViewModel(container, handle) }
    val lightBarsOnExit = MaterialTheme.colorScheme.background.luminance() > 0.5f
    ViewerTheme {
        val feed = viewModel.feed
        if (feed == null) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                StateMessage(
                    title = "This list has closed",
                    message = "Go back and open the post again.",
                    actionLabel = "Back",
                    onAction = { onBack(viewModel.startIndex) },
                )
            }
            return@ViewerTheme
        }
        val state by feed.state.collectAsStateWithLifecycle()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val extras by viewModel.extras.collectAsStateWithLifecycle()
        val posts = state.posts
        val site = feed.client.site
        val capabilities = feed.client.capabilities
        val context = LocalContext.current
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()

        if (posts.isEmpty()) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@ViewerTheme
        }

        val pagerState = rememberPagerState(initialPage = viewModel.startIndex.coerceIn(0, posts.lastIndex)) { posts.size }
        BackHandler { onBack(pagerState.currentPage) }

        var overlay by rememberSaveable { mutableStateOf(true) }
        var showNotes by rememberSaveable { mutableStateOf(false) }
        var muted by rememberSaveable { mutableStateOf(settings.muteVideo) }
        var originals by remember { mutableStateOf(emptySet<Long>()) }
        var sheet by remember { mutableStateOf<Sheet?>(null) }
        var selectedNote by remember { mutableStateOf<Note?>(null) }
        val snackbar = remember { SnackbarHostState() }

        LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
        ImmersiveSystemBars(visible = overlay, lightBarsOnExit = lightBarsOnExit)

        LaunchedEffect(pagerState, feed) {
            snapshotFlow { pagerState.settledPage }.collect { page ->
                selectedNote = null
                feed.state.value.posts.getOrNull(page)?.let(viewModel::onPostShown)
                if (page >= feed.state.value.posts.size - LOAD_AHEAD) feed.loadMore()
            }
        }

        val rawPost = posts.getOrNull(pagerState.currentPage) ?: posts.last()
        val post = viewModel.withExtras(rawPost, extras[rawPost.id])

        LaunchedEffect(showNotes, post.id) {
            if (showNotes) viewModel.loadNotes(post)
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                key = { posts.getOrNull(it)?.id ?: it },
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pagePost = posts[page]
                PostMedia(
                    post = pagePost,
                    site = site,
                    isCurrent = page == pagerState.settledPage,
                    preferOriginal = settings.quality == ImageQuality.Original || pagePost.id in originals,
                    autoplay = settings.autoplayVideo,
                    muted = muted,
                    notes = extras[pagePost.id]?.notes,
                    showNotes = showNotes,
                    onTap = { overlay = !overlay },
                    onControllerVisibility = { overlay = it },
                    onOpenInBrowser = { openUrl(context, feed.client.postUrl(pagePost)) },
                    onNoteSelected = { selectedNote = it },
                )
            }

            AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
                TopBar(
                    post = post,
                    position = "${pagerState.currentPage + 1} of ${posts.size}${if (state.endReached) "" else "+"}",
                    muted = muted,
                    canLoadOriginal = settings.quality == ImageQuality.Sample &&
                        post.kind == MediaKind.Image &&
                        post.sampleUrl != null &&
                        post.fileUrl != null &&
                        post.id !in originals,
                    onBack = { onBack(pagerState.currentPage) },
                    onToggleMute = { muted = !muted },
                    onDownload = { viewModel.download(post) },
                    onShare = { shareText(context, feed.client.postUrl(post)) },
                    onOpenInBrowser = { openUrl(context, feed.client.postUrl(post)) },
                    onOpenSource = post.source?.takeIf(::isWebLink)?.let { source -> { openUrl(context, source) } },
                    onCopyLink = { scope.launch { clipboard.copyText("Post link", feed.client.postUrl(post)) } },
                    onLoadOriginal = { originals = originals + post.id },
                )
            }

            AnimatedVisibility(overlay, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                BottomBar(
                    post = post,
                    canFavorite = capabilities.favorite,
                    canVote = capabilities.vote,
                    hasComments = capabilities.comments,
                    hasNotes = capabilities.notes && post.hasNotes != false && post.kind != MediaKind.Video,
                    showNotes = showNotes,
                    onFavorite = { viewModel.toggleFavorite(post) },
                    onVote = { viewModel.vote(post, it) },
                    onComments = {
                        viewModel.loadComments(post)
                        sheet = Sheet.Comments
                    },
                    onToggleNotes = { showNotes = !showNotes },
                    onInfo = { sheet = Sheet.Info },
                )
            }

            selectedNote?.let { note ->
                NoteCard(note, onDismiss = { selectedNote = null }, modifier = Modifier.align(Alignment.Center))
            }

            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 72.dp),
            )
        }

        when (sheet) {
            Sheet.Info -> PostInfoSheet(
                post = post,
                site = site,
                extras = extras[post.id],
                currentQuery = feed.query,
                onDismiss = { sheet = null },
                onLoadTagDetails = { viewModel.loadTagDetails(post) },
                onSearch = { query ->
                    sheet = null
                    onSearch(site.id, query)
                },
                onBlacklist = viewModel::blacklist,
            )
            Sheet.Comments -> CommentsSheet(
                extras = extras[post.id],
                canWrite = capabilities.writeComments,
                onDismiss = { sheet = null },
                onRetry = { viewModel.loadComments(post, force = true) },
                onSend = { body, onSent -> viewModel.sendComment(post, body, onSent) },
            )
            null -> Unit
        }
    }
}

/** Hides the system bars with the overlay, and puts them back the way they were on the way out. */
@Composable
private fun ImmersiveSystemBars(visible: Boolean, lightBarsOnExit: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(controller) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = lightBarsOnExit
            controller.isAppearanceLightNavigationBars = lightBarsOnExit
        }
    }
    LaunchedEffect(visible) {
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

private val topScrim = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))
private val bottomScrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f)))

@Composable
private fun TopBar(
    post: Post,
    position: String,
    muted: Boolean,
    canLoadOriginal: Boolean,
    onBack: () -> Unit,
    onToggleMute: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onOpenSource: (() -> Unit)?,
    onCopyLink: () -> Unit,
    onLoadOriginal: () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(topScrim)
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("#${post.id}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(position, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
            }
            if (post.kind == MediaKind.Video) {
                IconButton(onClick = onToggleMute) {
                    Icon(
                        if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        if (muted) "Unmute" else "Mute",
                    )
                }
            }
            IconButton(onClick = onDownload) { Icon(Icons.Outlined.Download, "Save to device") }
            IconButton(onClick = onShare) { Icon(Icons.Rounded.Share, "Share link") }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (canLoadOriginal) {
                        DropdownMenuItem(text = { Text("Load original") }, onClick = {
                            menu = false
                            onLoadOriginal()
                        })
                    }
                    DropdownMenuItem(text = { Text("Open in browser") }, onClick = {
                        menu = false
                        onOpenInBrowser()
                    })
                    if (onOpenSource != null) {
                        DropdownMenuItem(text = { Text("Open source") }, onClick = {
                            menu = false
                            onOpenSource()
                        })
                    }
                    DropdownMenuItem(text = { Text("Copy link") }, onClick = {
                        menu = false
                        onCopyLink()
                    })
                }
            }
        }
    }
}

@Composable
private fun BottomBar(
    post: Post,
    canFavorite: Boolean,
    canVote: Boolean,
    hasComments: Boolean,
    hasNotes: Boolean,
    showNotes: Boolean,
    onFavorite: () -> Unit,
    onVote: (Int) -> Unit,
    onComments: () -> Unit,
    onToggleNotes: () -> Unit,
    onInfo: () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(bottomScrim)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canFavorite || post.favCount != null) {
                Action(
                    icon = if (post.favorited == true) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    label = post.favCount?.toString() ?: "Favorite",
                    description = if (post.favorited == true) "Unfavorite" else "Favorite",
                    tint = if (post.favorited == true) Color(0xFFFF6B81) else Color.White,
                    enabled = canFavorite,
                    onClick = onFavorite,
                )
            }
            if (canVote) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onVote(1) }) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            "Vote up",
                            tint = if (post.ownVote == 1) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                    Text(post.score?.toString() ?: "–", style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { onVote(-1) }) {
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            "Vote down",
                            tint = if (post.ownVote == -1) MaterialTheme.colorScheme.error else Color.White,
                        )
                    }
                }
            } else if (post.score != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 56.dp)) {
                    Text(post.score.toString(), style = MaterialTheme.typography.titleMedium)
                    Text("Score", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                }
            }
            if (hasComments) {
                Action(
                    icon = Icons.AutoMirrored.Outlined.Comment,
                    label = post.commentCount?.toString() ?: "Comments",
                    description = "Comments",
                    onClick = onComments,
                )
            }
            if (hasNotes) {
                Action(
                    icon = if (showNotes) Icons.AutoMirrored.Rounded.StickyNote2 else Icons.AutoMirrored.Outlined.StickyNote2,
                    label = if (showNotes) "Hide notes" else "Notes",
                    description = if (showNotes) "Hide notes" else "Show notes",
                    tint = if (showNotes) MaterialTheme.colorScheme.primary else Color.White,
                    onClick = onToggleNotes,
                )
            }
            Action(icon = Icons.Outlined.Info, label = "Details", description = "Tags and details", onClick = onInfo)
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.White,
    enabled: Boolean = true,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Icon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.7f))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
    }
}

@Composable
private fun NoteCard(note: Note, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.medium,
        color = Color(0xFFFFFFEE),
        contentColor = Color.Black,
        shadowElevation = 6.dp,
        modifier = modifier
            .padding(24.dp)
            .widthIn(max = 420.dp)
            .heightIn(max = 360.dp),
    ) {
        val text = remember(note) { if (note.isHtml) AnnotatedString.fromHtml(note.body) else AnnotatedString(note.body) }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        )
    }
}

private const val LOAD_AHEAD = 5
