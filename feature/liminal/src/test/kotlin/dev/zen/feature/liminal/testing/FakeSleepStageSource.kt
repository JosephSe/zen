package dev.zen.feature.liminal.testing

import dev.zen.feature.liminal.data.HealthAccess
import dev.zen.feature.liminal.data.SleepStageSource
import dev.zen.feature.liminal.domain.SleepStageInterval

class FakeSleepStageSource(
    var access: HealthAccess = HealthAccess.NOT_GRANTED,
    var stages: List<SleepStageInterval> = emptyList(),
) : SleepStageSource {
    val reads = mutableListOf<Pair<Long, Long>>()

    override fun access(): HealthAccess = access

    override suspend fun stages(fromWall: Long, toWall: Long): List<SleepStageInterval> {
        reads += fromWall to toWall
        if (access != HealthAccess.GRANTED) return emptyList()
        return stages.filter { it.endWall > fromWall && it.startWall < toWall }
    }
}
