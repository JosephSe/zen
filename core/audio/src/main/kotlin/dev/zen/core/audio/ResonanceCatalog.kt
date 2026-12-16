package dev.zen.core.audio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest

@Serializable
data class ResonanceDescriptor(
    val version: Int,
    val sourceSoundId: String,
    val fundamentalHz: Double,
    val partialRatios: List<Double>,
    val partialGains: List<Double>,
    val envelopeId: String,
    val synthVersion: Int,
) {
    // Ordered, locale-independent encoding. Never trust a hash supplied by a restored payload.
    val contentHash: String by lazy {
        val bytes = encode().toByteArray()
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    val soundId get() = "carry_v${synthVersion}_$sourceSoundId"

    fun encode(): String = Json.encodeToString(serializer(), this)
}

object ResonanceCatalog {
    const val LAST_OPEN = "last_open"
    const val PREFIX = "carry_"

    private fun bowl(id: String, hz: Double) = ResonanceDescriptor(
        1,
        id,
        hz,
        listOf(1.0, 2.77, 5.15, 8.08, 11.7),
        listOf(1.0, 0.38, 0.14, 0.05, 0.02),
        "cosine-800-400-1600",
        1,
    )

    val bowls = listOf(
        bowl(BellCatalog.BOWL_C3, 130.8),
        bowl(BellCatalog.BOWL_EB3, 155.6),
        bowl(BellCatalog.BOWL_G3, 196.0),
        bowl(BellCatalog.BOWL_BB3, 233.1),
    )

    private val resources = listOf(R.raw.carry_v1_bowl_c3, R.raw.carry_v1_bowl_eb3, R.raw.carry_v1_bowl_g3, R.raw.carry_v1_bowl_bb3)
    val sounds = bowls.mapIndexed { index, bowl -> BellSound(bowl.soundId, "Strike-free ${pitch(bowl)}", resources[index]) }

    fun pitch(bowl: ResonanceDescriptor) = bowl.sourceSoundId.removePrefix("bowl_").uppercase().replace("B3", "♭3")

    fun decode(raw: String): ResonanceDescriptor? = bowls.firstOrNull { it.encode() == raw }
}
