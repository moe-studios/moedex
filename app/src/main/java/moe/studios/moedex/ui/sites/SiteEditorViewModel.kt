package moe.studios.moedex.ui.sites

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.studios.moedex.AppContainer
import moe.studios.moedex.core.booru.BooruClient
import moe.studios.moedex.core.model.Engine
import moe.studios.moedex.core.model.Site
import moe.studios.moedex.core.model.SitePreset
import moe.studios.moedex.core.net.BooruException
import moe.studios.moedex.ui.navigation.SiteEditorRoute
import java.util.UUID

class SiteEditorViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {

    sealed interface Check {
        data class Passed(val message: String) : Check
        data class Failed(val message: String) : Check
    }

    data class State(
        val isNew: Boolean,
        val name: String = "",
        val url: String = "",
        val engine: Engine = Engine.Danbooru,
        val username: String = "",
        val secretInput: String = "",
        val userId: String = "",
        /** A secret is stored and will be kept unless a new one is typed or it's removed. */
        val hasSavedSecret: Boolean = false,
        val detecting: Boolean = false,
        val testing: Boolean = false,
        val saving: Boolean = false,
        val check: Check? = null,
    ) {
        val busy: Boolean get() = detecting || testing || saving
        val isInsecure: Boolean get() = url.trim().startsWith("http://") && (secretInput.isNotBlank() || hasSavedSecret)
    }

    private val route = handle.toRoute<SiteEditorRoute>()
    private val existing: Site? = route.siteId?.let { id -> container.sites.state.value?.sites?.find { it.id == id } }

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The last login turned into a stored secret, so testing and then saving doesn't make two tokens. */
    private var prepared: Pair<List<String>, Site>? = null

    private fun initialState(): State {
        existing?.let { site ->
            return State(
                isNew = false,
                name = site.name,
                url = site.url,
                engine = site.engine,
                username = site.username,
                userId = site.userId,
                hasSavedSecret = site.secret.isNotBlank(),
            )
        }
        val preset = SitePreset.all.find { it.url == route.presetUrl }
        return if (preset != null) {
            State(isNew = true, name = preset.name, url = preset.url, engine = preset.engine)
        } else {
            State(isNew = true)
        }
    }

    fun edit(change: (State) -> State) {
        _state.update { change(it).copy(check = null) }
    }

    fun applyPreset(preset: SitePreset) = edit { it.copy(name = preset.name, url = preset.url, engine = preset.engine) }

    fun forgetSecret() = edit { it.copy(hasSavedSecret = false, secretInput = "") }

    fun detect() {
        val url = Site.normalizeUrl(_state.value.url) ?: return fail("That doesn't look like a web address.")
        _state.update { it.copy(detecting = true, check = null, url = url) }
        viewModelScope.launch {
            val engine = container.engineDetector.detect(url)
            _state.update {
                if (engine == null) {
                    it.copy(detecting = false, check = Check.Failed("Couldn't tell which engine runs there. Pick it yourself."))
                } else {
                    it.copy(
                        detecting = false,
                        engine = engine,
                        name = it.name.ifBlank { url.substringAfter("://").substringBefore('/') },
                        check = Check.Passed("Looks like ${engine.label}."),
                    )
                }
            }
        }
    }

    fun test() {
        _state.update { it.copy(testing = true, check = null) }
        viewModelScope.launch {
            val check = try {
                Check.Passed(container.client(buildSite()).verify())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Check.Failed(e.message ?: "Couldn't connect.")
            }
            _state.update { it.copy(testing = false, check = check) }
        }
    }

    fun save(onSaved: () -> Unit) {
        _state.update { it.copy(saving = true, check = null) }
        viewModelScope.launch {
            try {
                container.sites.save(buildSite(), makeActive = _state.value.isNew)
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, check = Check.Failed(e.message ?: "Couldn't save.")) }
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val site = existing ?: return
        viewModelScope.launch {
            container.sites.delete(site.id)
            onDeleted()
        }
    }

    private suspend fun buildSite(): Site {
        val s = _state.value
        val url = Site.normalizeUrl(s.url) ?: throw BooruException("That doesn't look like a web address.")
        val sameSite = existing != null && existing.engine == s.engine && existing.url == url
        val base = Site(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = s.name.trim().ifEmpty { url.substringAfter("://").substringBefore('/') },
            engine = s.engine,
            url = url,
        )
        if (!s.engine.takesLogin) return base
        if (s.secretInput.isBlank()) {
            // Keep the stored secret only for the same site; a new address shouldn't get the old key.
            return if (s.hasSavedSecret && sameSite) {
                base.copy(username = s.username.trim(), secret = existing.secret, userId = s.userId.trim())
            } else {
                base.copy(username = s.username.trim(), userId = s.userId.trim())
            }
        }
        val key = listOf(s.engine.name, url, s.username.trim(), s.secretInput, s.userId.trim())
        prepared?.let { (preparedKey, site) -> if (preparedKey == key) return site.copy(id = base.id, name = base.name) }
        val site = BooruClient.create(base, container.http).prepareLogin(s.username, s.secretInput, s.userId)
        prepared = key to site
        return site
    }

    private fun fail(message: String) {
        _state.update { it.copy(check = Check.Failed(message)) }
    }
}
