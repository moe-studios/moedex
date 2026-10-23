package moe.studios.moedex.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import moe.studios.moedex.AppContainer
import moe.studios.moedex.MoedexApp
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.MediaKind
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.ui.theme.LocalBooruColors

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as MoedexApp).container

/** A ViewModel made with the app's container and its screen's saved state (navigation arguments included). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer, SavedStateHandle) -> VM,
): VM = viewModel(key = key) {
    create((this[APPLICATION_KEY] as MoedexApp).container, createSavedStateHandle())
}

/** An image request that tells the site's servers where it's shown, which some hotlink checks want. */
@Composable
fun siteImageRequest(url: String?, site: Site, cacheKey: String? = url): ImageRequest {
    val context = LocalContext.current
    return remember(url, site.url) {
        ImageRequest.Builder(context)
            .data(url)
            .httpHeaders(NetworkHeaders.Builder().set("Referer", "${site.url}/").build())
            .apply { cacheKey?.let { memoryCacheKey(it) } }
            .build()
    }
}

@Composable
fun PostThumbnail(
    post: Post,
    site: Site,
    square: Boolean,
    showBorder: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalBooruColors.current
    val border = if (showBorder) colors.border(post.status, post.parentId != null, post.hasChildren) else null
    val shape = MaterialTheme.shapes.small
    var failed by remember(post.id) { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(if (square) 1f else post.aspectRatio.coerceIn(0.45f, 2.2f))
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (border != null) Modifier.border(2.dp, border, shape) else Modifier),
    ) {
        if (post.previewUrl == null || failed) {
            Icon(
                Icons.Outlined.BrokenImage,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AsyncImage(
                model = siteImageRequest(post.previewUrl, site),
                contentDescription = "Post ${post.id}",
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (border != null) Modifier.padding(2.dp) else Modifier),
            )
        }
        val badge: ImageVector? = when (post.kind) {
            MediaKind.Video -> Icons.Rounded.PlayArrow
            MediaKind.Animated -> Icons.Rounded.GifBox
            else -> null
        }
        if (badge != null) {
            Icon(
                badge,
                contentDescription = if (post.kind == MediaKind.Video) "Video" else "Animated",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(20.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(2.dp),
            )
        }
    }
}

/** A site's favicon, or its initial on a tint picked from its engine when there's none. */
@Composable
fun SiteAvatar(site: Site, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    var failed by remember(site.url) { mutableStateOf(false) }
    val tint = engineTint(site.engine)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            site.name.trim().firstOrNull()?.uppercase() ?: "?",
            color = tint,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.45f).sp,
        )
        if (!failed) {
            AsyncImage(
                model = siteImageRequest("${site.url}/favicon.ico", site),
                contentDescription = null,
                onError = { failed = true },
                modifier = Modifier
                    .size(size * 0.62f)
                    .clip(RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
fun engineTint(engine: Engine): Color {
    val colors = LocalBooruColors.current
    return when (engine) {
        Engine.Danbooru -> colors.general
        Engine.Gelbooru -> colors.character
        Engine.Moebooru -> colors.artist
        Engine.Shimmie2 -> colors.meta
        Engine.Szurubooru -> colors.copyright
        Engine.Moekura -> MaterialTheme.colorScheme.primary
    }
}

/** A centred message for empty and failed screens. */
@Composable
fun StateMessage(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(16.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp),
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorMessage(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    StateMessage(
        title = "Couldn't load",
        message = message,
        icon = Icons.Outlined.ErrorOutline,
        actionLabel = "Try again",
        onAction = onRetry,
        modifier = modifier,
    )
}

/** A small inline row: label on the left, value on the right, as in the post facts list. */
@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 96.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor)
    }
}
