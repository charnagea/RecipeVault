package com.charnagea.recipekeeper.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.charnagea.recipekeeper.core.Urls
import com.charnagea.recipekeeper.data.AppDatabase
import com.charnagea.recipekeeper.data.LineCodec
import com.charnagea.recipekeeper.data.RecipeEntity
import com.charnagea.recipekeeper.importer.ImportException
import com.charnagea.recipekeeper.importer.RecipeImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data class Add(val url: String = "") : Screen
    data class Detail(val id: Long) : Screen
}

sealed interface ImportState {
    data object Idle : ImportState
    data class Working(val message: String) : ImportState
    data class Failed(val message: String) : ImportState
}

class RecipeViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).recipeDao()

    val recipes: StateFlow<List<RecipeEntity>> =
        dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()

    var screen by mutableStateOf<Screen>(Screen.Home)
        private set

    private var importJob: Job? = null

    fun recipe(id: Long): Flow<RecipeEntity?> = dao.observe(id)

    fun open(target: Screen) {
        if (target is Screen.Add) _importState.value = ImportState.Idle
        screen = target
    }

    /** Returns false when already on the home screen (let the system close the app). */
    fun back(): Boolean {
        if (screen is Screen.Home) return false
        cancelImport()
        screen = Screen.Home
        return true
    }

    fun importFromShare(text: String) {
        val url = Urls.find(text) ?: return
        open(Screen.Add(url))
        import(url)
    }

    fun import(input: String) {
        val url = Urls.find(input.trim())
        if (url == null) {
            _importState.value = ImportState.Failed("That doesn't look like a web link.")
            return
        }
        importJob?.cancel()
        importJob = viewModelScope.launch {
            _importState.value = ImportState.Working("Starting…")
            try {
                dao.findIdByUrl(url)?.let { existing ->
                    _importState.value = ImportState.Idle
                    screen = Screen.Detail(existing)
                    return@launch
                }
                val r = RecipeImporter.import(url) { _importState.value = ImportState.Working(it) }
                val id = dao.insert(
                    RecipeEntity(
                        title = r.title,
                        originalTitle = r.originalTitle,
                        sourceUrl = r.url,
                        language = r.language,
                        ingredients = LineCodec.encode(r.ingredients),
                        steps = LineCodec.encode(r.steps),
                        createdAt = System.currentTimeMillis(),
                    )
                )
                _importState.value = ImportState.Idle
                screen = Screen.Detail(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                _importState.value = ImportState.Failed(e.message ?: "Import failed.")
            } catch (e: Exception) {
                _importState.value = ImportState.Failed("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        _importState.value = ImportState.Idle
    }

    fun delete(id: Long) {
        viewModelScope.launch { dao.delete(id) }
        screen = Screen.Home
    }
}
