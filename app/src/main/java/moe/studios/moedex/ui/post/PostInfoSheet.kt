@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package moe.studios.moedex.ui.post

import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.studios.moedex.ui.common.relativeTime
import kotlinx.coroutines.launch
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.Post
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.core.model.TagCategory
import moe.studios.moedex.ui.common.copyText
import moe.studios.moedex.ui.common.isWebLink
import moe.studios.moedex.ui.common.openUrl
import moe.studios.moedex.ui.search.compactCount
import moe.studios.moedex.ui.theme.LocalBooruColors
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun PostInfoSheet(
    post: Post,
    site: Site,
    extras: PostExtras?,
    currentQuery: String,
    onDismiss: () -> Unit,
    onLoadTagDetails: () -> Unit,
    onSearch: (String) -> Unit,
    onBlacklist: (String) -> Unit,
) {
    LaunchedEffect(post.id) { onLoadTagDetails() }
    val details = extras?.tagDetails.orEmpty()
    val groups = remember(post.tags, details) {
        post.tags
            .map { tag -> if (tag.category == TagCategory.Unknown) details[tag.name.lowercase()] ?: tag else tag }
            .groupBy { it.category }
            .toSortedMap(compareBy { it.ordinal })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item { Summary(post) }
            groups.forEach { (category, tags) ->
                item(key = category.name) {
                    Text(
                        category.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = LocalBooruColors.current.tag(category),
                        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tags.forEach { tag ->
                            TagChip(
                                tag = tag,
                                onSearch = { onSearch(tag.name) },
                                onAdd = { onSearch("$currentQuery ${tag.name}".trim()) },
                                onExclude = { onSearch("$currentQuery -${tag.name}".trim()) },
                                onBlacklist = { onBlacklist(tag.name) },
                            )
                        }
                    }
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                Facts(post, site, onSearch)
            }
        }
    }
}

@Composable
private fun Summary(post: Post) {
    val context = LocalContext.current
    val parts = buildList {
        if (post.width > 0 && post.height > 0) add("${post.width} × ${post.height}")
        post.fileExt?.let { add(it.uppercase()) }
        post.fileSize?.let { add(Formatter.formatShortFileSize(context, it)) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RatingBadge(post.rating)
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun RatingBadge(rating: Rating) {
    val colors = LocalBooruColors.current
    val color = when (rating) {
        Rating.General -> colors.character
        Rating.Sensitive -> colors.meta
        Rating.Questionable -> colors.copyright
        Rating.Explicit -> colors.artist
        Rating.Unknown -> colors.other
    }
    Surface(shape = MaterialTheme.shapes.extraSmall, color = color.copy(alpha = 0.16f), contentColor = color) {
        Text(rating.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun TagChip(tag: Tag, onSearch: () -> Unit, onAdd: () -> Unit, onExclude: () -> Unit, onBlacklist: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Box {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.combinedClickable(onClick = onSearch, onLongClick = { menu = true }),
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    tag.displayName,
                    color = LocalBooruColors.current.tag(tag.category),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                tag.count?.let {
                    Text(
                        " ${compactCount(it)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Search for this tag") }, onClick = { menu = false; onSearch() })
            DropdownMenuItem(text = { Text("Add to this search") }, onClick = { menu = false; onAdd() })
            DropdownMenuItem(text = { Text("Exclude from this search") }, onClick = { menu = false; onExclude() })
            DropdownMenuItem(text = { Text("Copy") }, onClick = {
                menu = false
                scope.launch { clipboard.copyText("Tag", tag.name) }
            })
            DropdownMenuItem(text = { Text("Hide posts with this tag") }, onClick = { menu = false; onBlacklist() })
        }
    }
}

private val dateFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())

@Composable
private fun Facts(post: Post, site: Site, onSearch: (String) -> Unit) {
    val context = LocalContext.current
    val rows = buildList<Triple<String, String, (() -> Unit)?>> {
        add(Triple("Post", "#${post.id}", null))
        post.createdAt?.let {
            val relative = relativeTime(it)
            add(Triple("Posted", "$relative · ${dateFormat.format(it)}", null))
        }
        post.uploader?.let { add(Triple("Uploader", it, null)) }
        post.score?.let { add(Triple("Score", it.toString(), null)) }
        post.favCount?.let { add(Triple("Favorites", it.toString(), null)) }
        post.source?.let { source -> add(Triple("Source", source, if (isWebLink(source)) ({ openUrl(context, source) }) else null)) }
        post.parentId?.let { parent -> add(Triple("Parent", "#$parent", { onSearch(parentQuery(site, parent)) })) }
        if (post.hasChildren) add(Triple("Children", "Show", { onSearch(parentQuery(site, post.id)) }))
        post.md5?.let { add(Triple("MD5", it, null)) }
    }
    rows.forEach { (label, value, action) ->
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (action != null) Modifier.clickable(onClick = action) else Modifier)
                .padding(vertical = 5.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(0.3f),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (action != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontFamily = if (label == "MD5") FontFamily.Monospace else null,
                fontWeight = if (label == "Post") FontWeight.SemiBold else null,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.7f),
            )
        }
    }
}

/** A search for a post and its children, in the site's own syntax. */
private fun parentQuery(site: Site, id: Long): String = when (site.engine) {
    Engine.Szurubooru -> "id:$id"
    else -> "parent:$id"
}
