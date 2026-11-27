package dev.bondarenko.fujirecipes.ui.lab

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.bondarenko.fujirecipes.camera.CameraController
import dev.bondarenko.fujirecipes.camera.CameraState
import dev.bondarenko.fujirecipes.camera.raw.DEFAULT_RAW_SUPPORTED_FIELD_IDS
import dev.bondarenko.fujirecipes.camera.raw.rawSupportedFieldIds
import dev.bondarenko.fujirecipes.camera.raw.readXt5CaptureDynamicRange
import dev.bondarenko.fujirecipes.camera.usb.RawProfileCalibrationRequired
import dev.bondarenko.fujirecipes.camera.usb.RawRenderQuality
import dev.bondarenko.fujirecipes.core.AppContainer
import dev.bondarenko.fujirecipes.core.store.RawDevelopmentCache
import dev.bondarenko.fujirecipes.data.lab.RawLabCalibration
import dev.bondarenko.fujirecipes.data.lab.RawLabState
import dev.bondarenko.fujirecipes.data.lab.RawLabWorkspace
import dev.bondarenko.fujirecipes.data.model.Recipe
import dev.bondarenko.fujirecipes.data.repo.RecipeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The lab's state plus what only the ViewModel can know: the camera, and the library. */
data class RawLabUiState(
    val lab: RawLabState = RawLabState(),
    val camera: CameraState = CameraState.Disconnected,
    val recipes: List<Recipe> = emptyList(),
    val isLibraryLoaded: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    /**
     * Bumped when a full-resolution file is ready to be written somewhere.
     *
     * A ticket rather than a flag, so asking to save twice opens the document picker twice.
     */
    val saveTicket: Int? = null,
    /** The render running now is the full-resolution one Save asked for. */
    val isRenderingForSave: Boolean = false,
) {
    val cameraModel: String?
        get() = (camera as? CameraState.Connected)?.identity?.model
            ?: "X-T5".takeIf { lab.captureDynamicRange != null }

    val supportedFieldIds: Set<String>
        get() = rawSupportedFieldIds(cameraModel).takeIf { it.isNotEmpty() }
            ?: DEFAULT_RAW_SUPPORTED_FIELD_IDS
}

/**
 * The lab — FEAT-016.
 *
 * Holds almost nothing itself. The work in progress lives in [RawLabWorkspace] above the nav
 * graph, so switching to another bottom-bar page and back does not throw away a RAF the camera
 * is already holding; this owns the *jobs* — importing, rendering, saving — and the rule for
 * when an automatic render may start.
 */
class RawLabViewModel(
    private val workspace: RawLabWorkspace,
    private val repository: RecipeRepository,
    private val controller: CameraController,
    private val cache: RawDevelopmentCache,
    private val contentResolver: ContentResolver,
) : ViewModel() {

    private val transient = MutableStateFlow(TransientState())

    val state: StateFlow<RawLabUiState> = combine(
        workspace.state,
        controller.state,
        repository.library,
        transient,
    ) { lab, camera, library, extra ->
        RawLabUiState(
            lab = lab,
            camera = camera,
            recipes = library.recipes,
            isLibraryLoaded = library.hasLoaded,
            isSaving = extra.isSaving,
            message = extra.message,
            saveTicket = extra.saveTicket,
            isRenderingForSave = extra.saveWhenRendered,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RawLabUiState())

    private var renderJob: Job? = null

    /** Set while a full render is running only because someone asked to save the result. */
    private var saveWhenRendered: Boolean
        get() = transient.value.saveWhenRendered
        set(value) = transient.update { it.copy(saveWhenRendered = value) }

    init {
        viewModelScope.launch { repository.load() }
        watchForAutomaticRenders()
    }

    /**
     * Automatic preview, for people who would rather not press a button after every nudge.
     *
     * Debounced rather than immediate: a stepper held down would otherwise queue a camera
     * round trip per press. Only the settled value renders, and only one render runs at a
     * time — the check after each render picks up anything that changed while it ran, so the
     * newest settings win and the intermediate ones are dropped rather than queued.
     */
    @OptIn(FlowPreview::class)
    private fun watchForAutomaticRenders() {
        viewModelScope.launch {
            workspace.state
                .map { it.settings }
                .distinctUntilChanged()
                .debounce(AUTO_PREVIEW_DELAY_MS)
                .collect { maybeAutoRender() }
        }
        // A camera arriving after the RAF is what lets the first picture render.
        viewModelScope.launch {
            controller.state
                .map { it is CameraState.Connected && it.transport == dev.bondarenko.fujirecipes.camera.CameraTransport.USB }
                .distinctUntilChanged()
                .collect { connected -> if (connected) maybeAutoRender() }
        }
    }

    private fun maybeAutoRender() {
        // No camera, no attempt: a render that cannot start would only count as a failure.
        if ((controller.state.value as? CameraState.Connected)?.transport == dev.bondarenko.fujirecipes.camera.CameraTransport.USB && workspace.current.shouldAutoRender()) {
            render(RawRenderQuality.PREVIEW)
        }
    }

    fun connect() = controller.connect()

    // ─── Choosing what to develop ───────────────────────────────────────────

    fun selectRaf(uriText: String) {
        viewModelScope.launch {
            val uri = uriText.toUri()
            val metadata = readMetadata(uri)
            workspace.update { it.importing(metadata.length) }
            val (imported, captureDynamicRange) = runCatching {
                withContext(Dispatchers.IO) {
                    val input = contentResolver.openInputStream(uri)
                        ?: error("The selected file could not be opened.")
                    val raf = input.use {
                        // Reported in steps, not per buffer: the cache calls back every 8 KB,
                        // which for a 40 MB RAF is several thousand recompositions of a bar
                        // that moves a pixel.
                        var reported = 0L
                        cache.importRaf(metadata.name, it, metadata.length) { written, total ->
                            if (written - reported >= IMPORT_PROGRESS_STEP_BYTES || written == total) {
                                reported = written
                                workspace.update { state -> state.importProgress(written, total) }
                            }
                        }
                    }
                    raf to readXt5CaptureDynamicRange(raf)
                }
            }.getOrElse { error ->
                workspace.update {
                    it.copy(importing = null)
                        .withError(error.message ?: "The selected RAF could not be read.")
                }
                return@launch
            }
            cache.clearRenders()
            workspace.update { it.withRaf(imported, metadata.name, captureDynamicRange) }
            maybeAutoRender()
        }
    }

    fun chooseAnotherRaf() {
        saveWhenRendered = false
        renderJob?.cancel()
        cache.clear()
        workspace.update { it.withoutRaf() }
    }

    /** Everything goes: the RAF, the settings, the picture. */
    fun discard() {
        saveWhenRendered = false
        renderJob?.cancel()
        cache.clear()
        workspace.reset()
        transient.value = TransientState()
    }

    // ─── Editing ────────────────────────────────────────────────────────────

    fun onSettingChange(fieldId: String, value: JsonElement?) {
        workspace.update { it.withSetting(fieldId, value) }
    }

    fun applyRecipe(recipe: Recipe) {
        workspace.update { it.applying(recipe) }
    }

    /** Loads a recipe by id — the way the lab opens when it was reached from one. */
    fun applyRecipeById(recipeId: String) {
        viewModelScope.launch {
            val recipe = repository.library.first { it.hasLoaded }.recipes
                .firstOrNull { it.id == recipeId }
            if (recipe == null) {
                transient.update { it.copy(message = "That recipe is no longer in your library.") }
            } else {
                workspace.update { it.applying(recipe) }
            }
        }
    }

    fun startFromDefaults() {
        workspace.update { it.fromDefaults() }
    }

    // ─── Rendering ──────────────────────────────────────────────────────────

    /** The retry after automatic rendering gave up: switch it back on and render now. */
    fun retryPreview() {
        workspace.update { it.withAutoPreview(true) }
        render(RawRenderQuality.PREVIEW)
    }

    /**
     * Asking for the file is what asks for the full render.
     *
     * There is no separate Render full button: a full-resolution render exists to be saved,
     * so Save renders one when the picture on screen is not already full size, and the
     * document picker opens when it lands. A render that fails or is cancelled cancels the
     * save with it rather than handing over a preview under a full file's name.
     */
    fun requestJpegSave() {
        val current = workspace.current
        if (current.hasFullResolutionPreview) {
            issueSaveTicket()
            return
        }
        if (!current.canRender) {
            transient.update {
                it.copy(message = "Connect the camera to render a full-resolution JPEG.")
            }
            return
        }
        saveWhenRendered = true
        render(RawRenderQuality.FULL)
    }

    private fun issueSaveTicket() {
        transient.update { it.copy(saveTicket = (it.saveTicket ?: 0) + 1) }
    }

    fun clearSaveTicket() {
        transient.update { it.copy(saveTicket = null) }
    }

    fun render(quality: RawRenderQuality) {
        val current = workspace.current
        val raf = current.raf ?: return
        if (!current.canRender) {
            saveWhenRendered = false
            return
        }

        renderJob = viewModelScope.launch {
            workspace.update { it.renderStarted() }
            // Snapshotted after the transition, so the picture is labelled with exactly the
            // settings that produced it however much they change while the camera works.
            val rendered = workspace.current.settings
            val output = cache.renderFile(raf, workspace.current.serial)
            try {
                val result = controller.renderRawInLab(raf, rendered, output, quality) { stage ->
                    workspace.update { it.stage(stage) }
                }
                cache.clearRenders(keep = result.jpeg)
                workspace.update { it.renderSucceeded(result, rendered) }
                if (saveWhenRendered) {
                    saveWhenRendered = false
                    if (result.quality == RawRenderQuality.FULL && !result.fromThumbnail) {
                        issueSaveTicket()
                    }
                }
            } catch (error: CancellationException) {
                output.delete()
                saveWhenRendered = false
                throw error
            } catch (error: RawProfileCalibrationRequired) {
                output.delete()
                saveWhenRendered = false
                workspace.update {
                    it.calibrationRequired(
                        RawLabCalibration(
                            cameraModel = error.cameraModel,
                            profile = error.profile,
                            message = error.message
                                ?: "This camera model needs a verified RAW profile mapping.",
                        ),
                    )
                }
            } catch (error: Exception) {
                output.delete()
                saveWhenRendered = false
                workspace.update {
                    it.renderFailed(
                        error.message ?: "The camera stopped before it returned a JPEG.",
                    )
                }
            }
            maybeAutoRender()
        }
    }

    // ─── Saving ─────────────────────────────────────────────────────────────

    /** Writes the rendered file to wherever the document picker pointed. */
    fun saveJpeg(destination: Uri) {
        val preview = workspace.current.preview ?: return
        val source = preview.file
        viewModelScope.launch {
            transient.update { it.copy(isSaving = true, message = null) }
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(destination)?.use { sink ->
                        source.inputStream().use { it.copyTo(sink) }
                    } ?: error("That location could not be written to.")
                }
            }
            if (saved.isSuccess) workspace.update { it.jpegSaved(preview.settings) }
            transient.update {
                it.copy(
                    isSaving = false,
                    message = if (saved.isSuccess) {
                        "JPEG saved"
                    } else {
                        saved.exceptionOrNull()?.message ?: "The JPEG could not be saved."
                    },
                )
            }
        }
    }

    fun clearMessage() {
        transient.update { it.copy(message = null) }
    }

    // ─── Plumbing ───────────────────────────────────────────────────────────

    private data class TransientState(
        val isSaving: Boolean = false,
        val message: String? = null,
        val saveTicket: Int? = null,
        val saveWhenRendered: Boolean = false,
    )

    private fun readMetadata(uri: Uri): RafMetadata {
        var name = "selected.raf"
        var length: Long? = null
        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let {
                    name = cursor.getString(it) ?: name
                }
                cursor.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let {
                    if (!cursor.isNull(it)) length = cursor.getLong(it).takeIf { size -> size >= 0 }
                }
            }
        }
        return RafMetadata(name, length)
    }

    private data class RafMetadata(val name: String, val length: Long?)

    companion object {
        /** Long enough that a held stepper settles first; short enough to feel like an answer. */
        const val AUTO_PREVIEW_DELAY_MS = 900L

        /** How much of a RAF has to land before the progress bar is told again. */
        private const val IMPORT_PROGRESS_STEP_BYTES = 512L * 1024

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                RawLabViewModel(
                    workspace = container.rawLabWorkspace,
                    repository = container.recipeRepository,
                    controller = container.cameraController,
                    cache = container.rawDevelopmentCache,
                    contentResolver = container.applicationContext.contentResolver,
                )
            }
        }
    }
}
