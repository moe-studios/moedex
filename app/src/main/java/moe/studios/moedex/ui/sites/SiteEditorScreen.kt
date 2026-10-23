@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package moe.studios.moedex.ui.sites

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.SitePreset
import moe.studios.moedex.ui.common.appViewModel
import moe.studios.moedex.ui.common.rememberLocalNetworkGate

@Composable
fun SiteEditorScreen(onDone: () -> Unit) {
    val viewModel = appViewModel { container, handle -> SiteEditorViewModel(container, handle) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    // Sites on a home network need Android's permission before any request can reach them.
    val localNetwork = rememberLocalNetworkGate()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) "Add a site" else "Edit site") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.Rounded.Close, "Close") } },
                actions = {
                    TextButton(onClick = { localNetwork(state.url) { viewModel.save(onDone) } }, enabled = !state.busy && state.url.isNotBlank()) {
                        if (state.saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
        ) {
            if (state.isNew) {
                Label("Start from a known site")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SitePreset.all.forEach { preset ->
                        SuggestionChip(onClick = { viewModel.applyPreset(preset) }, label = { Text(preset.name) })
                    }
                }
                Spacer(Modifier.height(20.dp))
            }

            OutlinedTextField(
                value = state.url,
                onValueChange = { value -> viewModel.edit { it.copy(url = value) } },
                label = { Text("Address") },
                placeholder = { Text("booru.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                trailingIcon = {
                    if (state.detecting) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        TextButton(onClick = { localNetwork(state.url, viewModel::detect) }, enabled = state.url.isNotBlank() && !state.busy) { Text("Detect") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))

            Label("Engine")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Engine.entries.forEach { engine ->
                    FilterChip(
                        selected = state.engine == engine,
                        onClick = { viewModel.edit { it.copy(engine = engine) } },
                        label = { Text(engine.label) },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = state.name,
                onValueChange = { value -> viewModel.edit { it.copy(name = value) } },
                label = { Text("Name") },
                placeholder = { Text("Shown in the site list") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.engine.takesLogin) {
                Spacer(Modifier.height(28.dp))
                Text("Sign in", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Optional. " + state.engine.loginHelp,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                LoginFields(state, viewModel)
            }

            if (state.isInsecure) {
                Spacer(Modifier.height(12.dp))
                Notice(
                    icon = Icons.Outlined.WarningAmber,
                    text = "This address isn't HTTPS, so your login would cross the network unencrypted.",
                    container = MaterialTheme.colorScheme.errorContainer,
                    content = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                onClick = { localNetwork(state.url, viewModel::test) },
                enabled = !state.busy && state.url.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.testing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (state.testing) "Testing…" else "Test connection")
            }

            state.check?.let { check ->
                Spacer(Modifier.height(12.dp))
                when (check) {
                    is SiteEditorViewModel.Check.Passed -> Notice(
                        icon = Icons.Outlined.CheckCircle,
                        text = check.message,
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    is SiteEditorViewModel.Check.Failed -> Notice(
                        icon = Icons.Outlined.ErrorOutline,
                        text = check.message,
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            if (!state.isNew) {
                Spacer(Modifier.height(32.dp))
                TextButton(onClick = { confirmDelete = true }, enabled = !state.busy) {
                    Text("Remove this site", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove ${state.name.ifBlank { "this site" }}?") },
            text = { Text("Its login is forgotten too. Nothing changes on the site itself.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(onDone)
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LoginFields(state: SiteEditorViewModel.State, viewModel: SiteEditorViewModel) {
    val engine = state.engine
    engine.usernameLabel?.let { label ->
        OutlinedTextField(
            value = state.username,
            onValueChange = { value -> viewModel.edit { it.copy(username = value) } },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
    }
    engine.userIdLabel?.let { label ->
        OutlinedTextField(
            value = state.userId,
            onValueChange = { value -> viewModel.edit { it.copy(userId = value) } },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
    }
    engine.secretLabel?.let { label ->
        var visible by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = state.secretInput,
            onValueChange = { value -> viewModel.edit { it.copy(secretInput = value) } },
            label = { Text(label) },
            placeholder = if (state.hasSavedSecret) ({ Text("Saved") }) else null,
            supportingText = if (state.hasSavedSecret && state.secretInput.isEmpty()) {
                { Text("A login is saved. Type a new one to replace it.") }
            } else {
                null
            },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (visible) "Hide" else "Show")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.hasSavedSecret) {
            TextButton(onClick = viewModel::forgetSecret) { Text("Sign out") }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun Notice(icon: ImageVector, text: String, container: Color, content: Color) {
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
