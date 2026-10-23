@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package moe.studios.moedex.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.ui.common.appViewModel
import moe.studios.moedex.ui.theme.LocalBooruColors
import java.text.NumberFormat

@Composable
fun SearchScreen(onBack: () -> Unit, onSubmit: (siteId: String, query: String) -> Unit) {
    val viewModel = appViewModel { container, handle -> SearchViewModel(container, handle) }
    val text by viewModel.text.collectAsStateWithLifecycle()
    val word by viewModel.word.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val submit = { onSubmit(viewModel.siteId, viewModel.submit()) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = {
                    SearchField(
                        value = text,
                        onValueChange = viewModel::onTextChange,
                        placeholder = "Tags, like cat -dog",
                        onSearch = submit,
                        modifier = Modifier.focusRequester(focus),
                    )
                },
                actions = {
                    if (text.text.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onTextChange(TextFieldValue("")) }) { Icon(Icons.Rounded.Close, "Clear") }
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp),
            modifier = Modifier.imePadding(),
        ) {
            if (word != null && suggestions.isNotEmpty()) {
                items(suggestions, key = { "s:" + it.name }) { tag ->
                    SuggestionRow(tag, onClick = { viewModel.accept(tag) })
                }
            } else {
                val hints = viewModel.client?.metatagHints.orEmpty()
                if (hints.isNotEmpty()) {
                    item {
                        Text(
                            "Search tips",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        ) {
                            hints.forEach { hint ->
                                AssistChip(
                                    onClick = { viewModel.appendHint(hint) },
                                    label = { Text(hint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium) },
                                )
                            }
                        }
                    }
                }
                if (history.isNotEmpty()) {
                    item {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 4.dp, top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Recent",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = viewModel::clearHistory) { Text("Clear") }
                        }
                    }
                    items(history, key = { "h:$it" }) { query ->
                        HistoryRow(
                            query = query,
                            onClick = { onSubmit(viewModel.siteId, query) },
                            onFill = { viewModel.onTextChange(TextFieldValue("$query ", androidx.compose.ui.text.TextRange(query.length + 1))) },
                            onRemove = { viewModel.removeHistory(query) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun SuggestionRow(tag: Tag, onClick: () -> Unit) {
    val color = LocalBooruColors.current.tag(tag.category)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tag.displayName, color = color, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            tag.antecedent?.let {
                Text(
                    "from ${it.replace('_', ' ')}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        tag.count?.let {
            Spacer(Modifier.width(12.dp))
            Text(
                compactCount(it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HistoryRow(query: String, onClick: () -> Unit, onFill: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(query.ifBlank { "(everything)" }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        IconButton(onClick = onFill) { Icon(Icons.Rounded.NorthWest, "Edit this search", Modifier.size(20.dp)) }
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Remove", Modifier.size(18.dp)) }
    }
}

private val countFormat: NumberFormat = NumberFormat.getIntegerInstance()

/** 1234 → "1.2k", as tag counts are glanced at, not read. */
fun compactCount(count: Int): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000f)
    count >= 10_000 -> "${count / 1000}k"
    count >= 1_000 -> "%.1fk".format(count / 1000f)
    else -> countFormat.format(count)
}
