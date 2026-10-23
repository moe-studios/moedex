package moe.studios.moedex.ui.search

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.studios.moedex.AppContainer
import moe.studios.moedex.core.booru.BooruClient
import moe.studios.moedex.core.model.Tag
import moe.studios.moedex.ui.navigation.SearchRoute

/** The word being typed: where it sits in the text, and what to look up for it. */
data class Word(val start: Int, val end: Int, val prefix: String, val term: String)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {

    private val route = handle.toRoute<SearchRoute>()
    val siteId = route.siteId

    val client: BooruClient? = container.sites.state.value?.byId(siteId)?.let(container::client)

    private val _text = MutableStateFlow(TextFieldValue(route.query, TextRange(route.query.length)))
    val text: StateFlow<TextFieldValue> = _text.asStateFlow()

    val history: StateFlow<List<String>> = container.settings.history(siteId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val word: StateFlow<Word?> = _text.map { wordAt(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val suggestions: StateFlow<List<Tag>> = word
        .map { it?.term.orEmpty() }
        .distinctUntilChanged()
        .debounce(200)
        .mapLatest { term ->
            val client = client
            if (term.isEmpty() || client == null || !client.capabilities.autocomplete) {
                emptyList()
            } else {
                runCatching { client.autocomplete(term) }.getOrDefault(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onTextChange(value: TextFieldValue) {
        _text.value = value
    }

    /** Puts a suggestion in place of the word being typed, keeping a "-" or "~" in front. */
    fun accept(tag: Tag) {
        val value = _text.value
        val word = wordAt(value) ?: return
        val replacement = word.prefix + tag.name + " "
        val text = value.text.replaceRange(word.start, word.end, replacement).let {
            // Don't double the space when there already is one after the word.
            if (it.length > word.start + replacement.length && it[word.start + replacement.length] == ' ') {
                it.removeRange(word.start + replacement.length, word.start + replacement.length + 1)
            } else {
                it
            }
        }
        _text.value = TextFieldValue(text, TextRange(word.start + replacement.length))
    }

    /** Appends a metatag hint to the search. */
    fun appendHint(hint: String) {
        val current = _text.value.text.trimEnd()
        val text = if (current.isEmpty()) hint else "$current $hint"
        _text.value = TextFieldValue(text, TextRange(text.length))
    }

    fun submit(): String {
        val query = _text.value.text.trim().replace(Regex("\\s+"), " ")
        viewModelScope.launch { container.settings.addHistory(siteId, query) }
        return query
    }

    fun removeHistory(query: String) {
        viewModelScope.launch { container.settings.removeHistory(siteId, query) }
    }

    fun clearHistory() {
        viewModelScope.launch { container.settings.clearHistory(siteId) }
    }

    companion object {
        /** The word around the cursor, or null for metatags and empty words, which aren't looked up. */
        fun wordAt(value: TextFieldValue): Word? {
            val text = value.text
            val cursor = value.selection.end.coerceIn(0, text.length)
            var start = cursor
            while (start > 0 && !text[start - 1].isWhitespace()) start--
            var end = cursor
            while (end < text.length && !text[end].isWhitespace()) end++
            val raw = text.substring(start, end)
            val prefix = raw.takeWhile { it == '-' || it == '~' || it == '(' }
            val term = raw.drop(prefix.length)
            if (term.isEmpty() || ':' in term || '=' in term) return null
            return Word(start, end, prefix, term)
        }
    }
}
