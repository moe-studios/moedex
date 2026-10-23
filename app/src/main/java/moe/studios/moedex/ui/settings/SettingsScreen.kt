@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, FlowPreview::class)

package moe.studios.moedex.ui.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.studios.moedex.BuildConfig
import moe.studios.moedex.core.model.Rating
import moe.studios.moedex.data.AppSettings
import moe.studios.moedex.data.GridStyle
import moe.studios.moedex.data.ImageQuality
import moe.studios.moedex.data.ThemeMode
import moe.studios.moedex.ui.common.appContainer
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val stored by container.settings.settings.collectAsStateWithLifecycle()
    val settings = stored ?: AppSettings()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val update: ((AppSettings) -> AppSettings) -> Unit = { change -> scope.launch { container.settings.update(change) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Section("Appearance", first = true)
            Choice("Theme", ThemeMode.entries, settings.themeMode, { it.name }) { mode -> update { it.copy(themeMode = mode) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle(
                    title = "Wallpaper colours",
                    summary = "Use your wallpaper's colours instead of Moedex's blue.",
                    checked = settings.dynamicColor,
                ) { on -> update { it.copy(dynamicColor = on) } }
            }

            Section("Browsing")
            Choice("Grid", GridStyle.entries, settings.gridStyle, { if (it == GridStyle.Staggered) "Natural shape" else "Squares" }) { style ->
                update { it.copy(gridStyle = style) }
            }
            Stepper(
                title = "Columns",
                value = settings.gridColumns,
                range = 2..6,
            ) { columns -> update { it.copy(gridColumns = columns) } }
            Stepper(
                title = "Posts per page",
                value = settings.pageSize,
                range = 20..100,
                step = 10,
            ) { size -> update { it.copy(pageSize = size) } }
            Choice("Image quality", ImageQuality.entries, settings.quality, {
                if (it == ImageQuality.Sample) "Sample" else "Original"
            }) { quality -> update { it.copy(quality = quality) } }
            Hint("Samples are smaller and load faster; originals are full size. The viewer's menu loads an original when you want one.")
            Toggle(
                title = "Status borders",
                summary = "Outline pending, flagged and deleted posts, parents and children, in Danbooru's colours.",
                checked = settings.statusBorders,
            ) { on -> update { it.copy(statusBorders = on) } }

            Section("Videos")
            Toggle("Play automatically", null, settings.autoplayVideo) { on -> update { it.copy(autoplayVideo = on) } }
            Toggle("Start muted", null, settings.muteVideo) { on -> update { it.copy(muteVideo = on) } }

            Section("Filters")
            Text(
                "Show ratings",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
            ) {
                Rating.entries.forEach { rating ->
                    val shown = rating !in settings.hiddenRatings
                    FilterChip(
                        selected = shown,
                        onClick = {
                            update { s -> s.copy(hiddenRatings = if (shown) s.hiddenRatings + rating else s.hiddenRatings - rating) }
                        },
                        label = { Text(rating.label) },
                    )
                }
            }
            Hint("Filters work on this device, for every site. Searching for rating:g on the site itself finds more safe posts per page.")
            BlacklistEditor(settings.blacklist) { text -> update { it.copy(blacklist = text) } }

            Section("Storage")
            Action("Clear image cache", "Frees space; images download again when shown.") {
                scope.launch {
                    val loader = SingletonImageLoader.get(context)
                    withContext(Dispatchers.IO) { loader.diskCache?.clear() }
                    loader.memoryCache?.clear()
                    Toast.makeText(context, "Image cache cleared", Toast.LENGTH_SHORT).show()
                }
            }
            Hint("Saved posts go to Pictures/Moedex, videos to Movies/Moedex.")

            Section("About")
            Action("Moedex ${BuildConfig.VERSION_NAME}", "A booru client for Danbooru, Gelbooru, Moebooru, Shimmie2, Szurubooru and Moekura.") {}
        }
    }
}

@Composable
private fun Section(title: String, first: Boolean = false) {
    if (!first) HorizontalDivider(Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

@Composable
private fun Toggle(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            summary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(label(option)) }
            }
        }
    }
}

@Composable
private fun Stepper(title: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    var dragging by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(dragging.roundToInt().toString(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = dragging,
            onValueChange = { dragging = (it / step).roundToInt() * step.toFloat() },
            onValueChangeFinished = { onChange(dragging.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
        )
    }
}

@Composable
private fun Action(title: String, summary: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** The blacklist saves itself a moment after typing stops. */
@Composable
private fun BlacklistEditor(saved: String, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(saved) }
    LaunchedEffect(Unit) {
        snapshotFlow { text }.drop(1).debounce(600).collect { onSave(it) }
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("Blacklist", style = MaterialTheme.typography.bodyLarge)
        Text(
            "One rule a line. Posts with every tag on a line are hidden; “-tag” excludes, and rating:e works too.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("spoilers\nrating:e -solo", fontFamily = FontFamily.Monospace) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp),
        )
    }
}
