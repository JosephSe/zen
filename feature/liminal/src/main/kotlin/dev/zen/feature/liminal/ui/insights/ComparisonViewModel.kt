package dev.zen.feature.liminal.ui.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.zen.core.datastore.RecallDraftStore
import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.NightHistoryRepository
import dev.zen.feature.liminal.data.PracticeLogRepository
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.domain.ComparisonQuestions
import dev.zen.feature.liminal.domain.ComparisonReport
import dev.zen.feature.liminal.domain.LiminalMode
import dev.zen.feature.liminal.domain.NightRecord
import dev.zen.feature.liminal.domain.SleepBand
import dev.zen.feature.liminal.domain.SleepTraceAssembler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ComparisonUiState(
    val loading: Boolean = true,
    val report: ComparisonReport? = null,
    val protocol: LiminalMode? = null,
    val nightsNeedingSourceChoice: Int = 0,
    val sleepRead: Boolean = false,
)

/**
 * Denominator-backed comparison (plan 0004 §6.5, U4.3).
 * A night with more than one sleep source contributes no spliced stages.
 */
@HiltViewModel
class ComparisonViewModel
@Inject
constructor(
    history: NightHistoryRepository,
    practiceLog: PracticeLogRepository,
    private val sleep: SleepStageSource,
    private val drafts: RecallDraftStore,
) : ViewModel() {
    private val protocol = MutableStateFlow<LiminalMode?>(null)
    private val healthReads = MutableStateFlow(0)
    private val nights = history.observeNightsWithEvents()
    private val sits = practiceLog.observeSits()
    private val assembled = MutableStateFlow(Assembled(emptyMap(), 0, sleepRead = false))

    val uiState: StateFlow<ComparisonUiState> =
        combine(nights, sits, protocol, assembled) { list, sitList, chosen, sleepBands ->
            ComparisonUiState(
                loading = false,
                report =
                ComparisonQuestions.recollections(
                    nights = list,
                    sits = sitList,
                    protocol = chosen,
                    sleepByNightId = sleepBands.bands,
                    sleepRead = sleepBands.sleepRead,
                ),
                protocol = chosen,
                nightsNeedingSourceChoice = sleepBands.choices,
                sleepRead = sleepBands.sleepRead,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ComparisonUiState())

    init {
        viewModelScope.launch {
            combine(nights, drafts.observePreferredOrigins(), healthReads) { list, origins, _ -> list to origins }
                .collect { (list, origins) -> assembled.value = readSleep(list, origins) }
        }
    }

    fun setProtocol(mode: LiminalMode?) {
        protocol.value = mode
    }

    /**
     * Re-reads sleep when the owner returns from Health Connect.
     * A new grant reads the stages. A revoked grant clears them instead of keeping the last read.
     */
    fun refreshHealth() {
        healthReads.update { it + 1 }
    }

    private suspend fun readSleep(list: List<NightRecord>, origins: Map<Long, String>): Assembled {
        if (sleep.access() != HealthAccess.GRANTED || list.isEmpty()) return Assembled(emptyMap(), 0, sleepRead = false)
        val from = list.minOf { it.startedWall }
        val to = list.maxOf { it.endedWall }
        val intervals = sleep.stages(from, to)
        var choices = 0
        val bands =
            list.associate { night ->
                val built =
                    SleepTraceAssembler.assemble(
                        intervals,
                        night.startedWall,
                        night.endedWall,
                        preferredOriginId = origins[night.id],
                    )
                if (built.needsChoice) choices += 1
                night.id to if (built.needsChoice) emptyList() else built.bands
            }
        return Assembled(bands, choices, sleepRead = true)
    }

    private data class Assembled(
        val bands: Map<Long, List<SleepBand>>,
        val choices: Int,
        val sleepRead: Boolean,
    )
}
