package dev.zen.core.common

/** Face-down capacitive shield (plan 0006 Core K). Gravity along device Z, m/s². */
object FaceDownShield {
    const val INVERT_MPS2 = -8.5
    const val LIFT_MPS2 = -5.5
    const val ENGAGE_MS = 1_500L
    const val RELEASE_MS = 250L

    fun next(shielded: Boolean, gz: Float, conditionHeldMs: Long): Boolean = when {
        !shielded && gz < INVERT_MPS2 && conditionHeldMs >= ENGAGE_MS -> true
        shielded && gz > LIFT_MPS2 && conditionHeldMs >= RELEASE_MS -> false
        else -> shielded
    }
}

/** Quarter count for the zero-photon mala whisper (plan 0006 C). */
object MalaWhisper {
    const val HOLD_MS = 520L
    const val REVEAL_MS = 1_100L
    const val LEAD_MS = 160L
    const val GAP_MS = 180L

    /** Pulses in 1..4, or 0 when the stage is finished or too short to quarter. */
    fun pulses(committed: Int, target: Int): Int {
        if (target < 4 || committed < 0 || committed >= target) return 0
        return 1 + (4 * committed) / target
    }
}

/** Packed inter-bead gaps for an unguided mala (plan 0006 Core L). */
object CadenceDrift {
    const val MAX_BEADS = 108

    fun gaps(activeMs: List<Long>): List<Int> {
        if (activeMs.size < 2) return emptyList()
        return activeMs.zipWithNext { a, b -> ((b - a) / 100L).toInt().coerceIn(0, 65_535) }
            .take(MAX_BEADS - 1)
    }

    fun pack(gaps: List<Int>): ByteArray {
        val kept = gaps.take(MAX_BEADS - 1)
        val out = ByteArray(kept.size * 2)
        kept.forEachIndexed { i, value ->
            val v = value.coerceIn(0, 65_535)
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = (v ushr 8).toByte()
        }
        return out
    }

    fun unpack(bytes: ByteArray): List<Int> = List(bytes.size / 2) { i ->
        (bytes[i * 2].toInt() and 0xFF) or ((bytes[i * 2 + 1].toInt() and 0xFF) shl 8)
    }

    data class Quartiles(val firstMedianMs: Long, val finalMedianMs: Long)

    fun quartiles(gaps: List<Int>): Quartiles? {
        if (gaps.size < 7) return null
        val quarter = gaps.size / 4
        if (quarter < 1) return null
        return Quartiles(median(gaps.take(quarter)), median(gaps.takeLast(quarter)))
    }

    fun summary(gaps: List<Int>): String? {
        val q = quartiles(gaps) ?: return null
        return "First quarter median ${q.firstMedianMs / 1000} seconds, final quarter median ${q.finalMedianMs / 1000} seconds"
    }

    private fun median(values: List<Int>): Long {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        val ds = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        return ds * 100L
    }
}

/** Largest whole repeat count that fits a time budget (plan 0006 B). */
object FitRounds {
    data class Fit(val rounds: Int, val saved: Int, val usedMs: Long, val spareMs: Long)

    fun select(fixedMs: Long, roundMs: Long, breakMs: Long, saved: Int, budgetMs: Long): Fit? {
        if (saved < 1 || roundMs < 0 || breakMs < 0 || fixedMs < 0) return null
        var best = 0
        for (n in 1..saved) {
            val used = fixedMs + n * roundMs + (n - 1) * breakMs
            if (used <= budgetMs) best = n else break
        }
        if (best < 1) return null
        val used = fixedMs + best * roundMs + (best - 1) * breakMs
        return Fit(best, saved, used, budgetMs - used)
    }
}

/** Late-REM single-chime slots with a stillness margin before cutoff (plan 0006 E). */
object LateRemSlots {
    fun marginMs(spanMs: Long, stillnessMs: Long): Long {
        if (spanMs <= 0) return 0
        val floor = maxOf(30 * 60_000L, 2 * stillnessMs)
        return minOf(spanMs / 4, floor)
    }

    fun starts(gateEndMs: Long, cutoffMs: Long, stillnessMs: Long): List<Long> {
        val span = cutoffMs - gateEndMs
        if (span <= 0) return emptyList()
        val usableEnd = cutoffMs - marginMs(span, stillnessMs)
        val usable = usableEnd - gateEndMs
        if (usable < 0) return emptyList()
        return (0..2).map { i -> gateEndMs + (i * usable) / 2 }.filter { it < cutoffMs }
    }
}

/** Eyes-shut bed coupling check (plan 0006 D). Times are milliseconds from the start of the check. */
object BedTurnCheck {
    const val TOTAL_MS = 20_400L
    const val STILL_A_START = 4_000L
    const val PING = 10_000L
    const val QUARANTINE_MS = 400L
    const val TURN_START = 10_400L
    const val TURN_END = 14_400L
    const val STILL_B_END = 20_400L

    enum class Verdict { MOVEMENT_REGISTERED, MOVEMENT_WHILE_STILL, NO_TURN, UNAVAILABLE }

    fun evaluate(samples: List<Pair<Long, Float>>, threshold: Float): Verdict {
        if (samples.size < 2) return Verdict.UNAVAILABLE
        val gaps = samples.zipWithNext { a, b -> b.first - a.first }
        if (gaps.any { it > 1_000L } || samples.last().first < TOTAL_MS - 1_000L) return Verdict.UNAVAILABLE
        fun crossed(from: Long, until: Long) = samples.any { (t, v) -> t in from until until && v >= threshold }
        val stillA = crossed(STILL_A_START, PING)
        val turn = crossed(TURN_START, TURN_END)
        val stillB = crossed(TURN_END, STILL_B_END)
        val quarantinedOnly = samples.any { (t, v) -> t in PING until TURN_START && v >= threshold }
        return when {
            stillA || stillB -> Verdict.MOVEMENT_WHILE_STILL
            turn -> Verdict.MOVEMENT_REGISTERED
            quarantinedOnly -> Verdict.NO_TURN
            else -> Verdict.NO_TURN
        }
    }
}

/** Band-limited room delta against a calibration RMS (plan 0006 G). */
object AcousticHorizon {
    enum class Advice { MASKED, STARTLE, UNCHANGED }

    fun advice(deltaDb: Double): Advice = when {
        deltaDb > 6.0 -> Advice.MASKED
        deltaDb < -8.0 -> Advice.STARTLE
        else -> Advice.UNCHANGED
    }

    /**
     * High-passed RMS in dBFS. Energy below [lowHz] (room hum) is rejected.
     * [highHz] is recorded with the profile; this check does not keep a spectrum.
     */
    fun bandRmsDbfs(pcm: ShortArray, sampleRate: Int, lowHz: Double, highHz: Double): Double {
        if (pcm.isEmpty() || highHz <= lowHz) return -120.0
        val dt = 1.0 / sampleRate
        val rc = 1.0 / (2.0 * kotlin.math.PI * lowHz)
        val alpha = rc / (rc + dt)
        var prev = 0.0
        var hp = 0.0
        var energy = 0.0
        for (sample in pcm) {
            val x = sample / 32768.0
            hp = alpha * (hp + x - prev)
            prev = x
            energy += hp * hp
        }
        val rms = kotlin.math.sqrt(energy / pcm.size)
        return 20.0 * kotlin.math.log10(rms.coerceAtLeast(1e-8))
    }

    fun wipe(buffer: ShortArray) {
        buffer.fill(0)
    }
}

/** Passphrase-sealed archive bytes (plan 0006 Core M). No network and no storage permission. */
object ZenCapsule {
    private val magic = byteArrayOf('Z'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte())

    fun seal(passphrase: CharArray, entries: Map<String, ByteArray>): ByteArray {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val plain = pack(entries)
        val cipher = encrypt(passphrase, salt, iv, plain)
        plain.fill(0)
        return magic + byteArrayOf(1) + salt + iv + cipher
    }

    fun open(passphrase: CharArray, sealed: ByteArray): Map<String, ByteArray> {
        require(sealed.size > 4 + 1 + 16 + 12) { "truncated" }
        require(sealed.copyOfRange(0, 4).contentEquals(magic)) { "not a capsule" }
        val salt = sealed.copyOfRange(5, 21)
        val iv = sealed.copyOfRange(21, 33)
        val body = sealed.copyOfRange(33, sealed.size)
        val plain = encrypt(passphrase, salt, iv, body, decrypt = true)
        return unpack(plain).also { plain.fill(0) }
    }

    private fun pack(entries: Map<String, ByteArray>): ByteArray {
        val names = entries.keys.sorted()
        val out = java.io.ByteArrayOutputStream()
        out.write(names.size)
        for (name in names) {
            val bytes = name.encodeToByteArray()
            out.write(bytes.size)
            out.write(bytes)
            val body = entries.getValue(name)
            out.write((body.size ushr 24) and 0xFF)
            out.write((body.size ushr 16) and 0xFF)
            out.write((body.size ushr 8) and 0xFF)
            out.write(body.size and 0xFF)
            out.write(body)
        }
        return out.toByteArray()
    }

    private fun unpack(plain: ByteArray): Map<String, ByteArray> {
        val input = java.io.ByteArrayInputStream(plain)
        val count = input.read()
        require(count >= 0) { "truncated" }
        val out = LinkedHashMap<String, ByteArray>()
        repeat(count) {
            val nameLen = input.read()
            require(nameLen > 0) { "truncated" }
            val name = ByteArray(nameLen).also { require(input.read(it) == nameLen) }
            val size = (input.read() shl 24) or (input.read() shl 16) or (input.read() shl 8) or input.read()
            require(size >= 0) { "truncated" }
            val body = ByteArray(size).also { require(input.read(it) == size) }
            out[name.decodeToString()] = body
        }
        return out
    }

    private fun encrypt(passphrase: CharArray, salt: ByteArray, iv: ByteArray, body: ByteArray, decrypt: Boolean = false): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(passphrase, salt, 600_000, 256)
        val key = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        spec.clearPassword()
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        val secret = javax.crypto.spec.SecretKeySpec(key.encoded, "AES")
        cipher.init(if (decrypt) javax.crypto.Cipher.DECRYPT_MODE else javax.crypto.Cipher.ENCRYPT_MODE, secret, javax.crypto.spec.GCMParameterSpec(128, iv))
        return cipher.doFinal(body)
    }
}
