package dev.zen.feature.liminal.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.audio.StreamStep
import dev.zen.core.audio.StreamVolumes
import dev.zen.core.common.ApplicationScope
import dev.zen.core.common.AudioOutput
import dev.zen.feature.liminal.data.AcousticProfileRepository
import dev.zen.feature.liminal.data.TotemAudition
import dev.zen.feature.liminal.domain.AcousticLevels
import dev.zen.feature.liminal.domain.AcousticProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AcousticProfileUiState(
    val loading: Boolean = true,
    /** `null` once loaded means the profile no longer exists (deleted elsewhere). */
    val profile: AcousticProfile? = null,
    /** What the name field shows; saved after a short pause in typing. */
    val nameInput: String = "",
    val streamStep: StreamStep = StreamStep(0, 0),
    /** At least one profile must remain. */
    val canDelete: Boolean = false,
) {
    /** The system stream sits at a different step than the one the floor was measured at. */
    val streamChangedSinceCalibration: Boolean
        get() = profile != null && streamStep.max > 0 && streamStep.current != profile.calibratedStreamStep
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AcousticProfileViewModel
@Inject
constructor(
    savedStateHandle: SavedStateHandle,
    private val profiles: AcousticProfileRepository,
    private val audition: TotemAudition,
    private val streamVolumes: StreamVolumes,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val profileId: Long = savedStateHandle.get<Long>(ARG_PROFILE_ID) ?: 0L

    private val loaded: StateFlow<Loaded?> =
        profiles
            .observeProfile(profileId)
            .map { Loaded(it) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val nameDraft = MutableStateFlow<String?>(null)

    /** The live step of the stream this profile plays on, once Room has said which stream that is. */
    private val streamStep: Flow<StreamStep> =
        loaded
            .map { it?.profile?.audioOutput }
            .distinctUntilChanged()
            .flatMapLatest { output -> output?.let(streamVolumes::observe) ?: flowOf(StreamStep(0, 0)) }
    private var nameSaveJob: Job? = null
    private var previewJob: Job? = null

    val uiState: StateFlow<AcousticProfileUiState> =
        combine(loaded, profiles.observeProfiles().map { it.size }, nameDraft, streamStep) { loaded, count, draft, step ->
            if (loaded == null) {
                AcousticProfileUiState()
            } else {
                AcousticProfileUiState(
                    loading = false,
                    profile = loaded.profile,
                    nameInput = draft ?: loaded.profile?.name.orEmpty(),
                    streamStep = step,
                    canDelete = count > 1,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), AcousticProfileUiState())

    fun onNameChange(name: String) {
        nameDraft.value = name
        nameSaveJob?.cancel()
        nameSaveJob =
            viewModelScope.launch {
                delay(NAME_SAVE_DELAY_MS)
                flushName()
            }
    }

    fun onTotemSelected(totemSoundId: String) {
        val updated = edit { it.copy(totemSoundId = totemSoundId) } ?: return
        preview(updated)
    }

    fun onOutputSelected(output: AudioOutput) {
        edit { it.copy(audioOutput = output) }
    }

    /** Persists the cue boost when the slider is released. */
    fun onBoostCommitted(boostDb: Float) {
        edit { it.copy(cueBoostDb = AcousticLevels.clampBoost(boostDb)) }
    }

    /** "Test next to pillow": one totem at the Ghost Chime level. */
    fun testNextToPillow() {
        currentProfile()?.let(::preview)
    }

    fun delete(onDeleted: () -> Unit) {
        if (!uiState.value.canDelete) return
        nameSaveJob?.cancel()
        nameDraft.value = null
        previewJob?.cancel()
        appScope.launch { profiles.delete(profileId) }
        onDeleted()
    }

    /** Cancels only this screen's own test totem (e.g. before entering silent calibration). */
    fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
    }

    override fun onCleared() {
        stopPreview()
        // Keep a name typed in the last moment before leaving.
        if (nameSaveJob?.isActive == true) {
            nameSaveJob?.cancel()
            appScope.launch { flushName() }
        }
    }

    private fun preview(profile: AcousticProfile) {
        previewJob?.cancel()
        previewJob = audition.play(profile.totemSoundId, profile.audioOutput, profile.cueLevelDb)
    }

    private suspend fun flushName() {
        val name = nameDraft.value?.trim().orEmpty()
        val current = currentProfile() ?: return
        if (name.isNotEmpty() && name != current.name) profiles.update(current.copy(name = name))
    }

    /** Applies [change] to the latest saved profile (with the pending name) and persists it. */
    private fun edit(change: (AcousticProfile) -> AcousticProfile): AcousticProfile? {
        val current = currentProfile() ?: return null
        val draftName = nameDraft.value?.trim().orEmpty()
        val updated = change(if (draftName.isNotEmpty()) current.copy(name = draftName) else current)
        nameSaveJob?.cancel()
        appScope.launch { profiles.update(updated) }
        return updated
    }

    private fun currentProfile(): AcousticProfile? = loaded.value?.profile

    private data class Loaded(val profile: AcousticProfile?)

    companion object {
        /** Matches the property name of `AcousticProfileRoute.profileId`. */
        const val ARG_PROFILE_ID = "profileId"
        const val NAME_SAVE_DELAY_MS = 500L
    }
}
