package dev.zen.core.common

/** Face-down capacitive shield (plan 0006 Core K). Gravity along device Z, m/s². */
object FaceDownShield {
    const val INVERT_MPS2 = -8.5
    const val LIFT_MPS2 = -5.5
    const val ENGAGE_MS = 1_500L
    const val RELEASE_MS = 250L

    fun next(shielded: Boolean, gz: Float, conditionHeldMs: Long): Boolean = when {
        !shielded && gz < INVERT_MPS2 && conditionHeldMs >= ENGAGE_MS -> true

        // Release on the sample that clears the lift line. At 5 Hz that sample is within 250 ms.
        shielded && gz > LIFT_MPS2 -> false

        else -> shielded
    }
}

/**
 * Low-pass gravity for the face-down shield. Engage needs 1.5 s below −8.5 m/s².
 * A lift above −5.5 m/s² releases on the next sample so a 5 Hz stream stays inside 250 ms.
 */
class FaceDownTracker(private val alpha: Float = 0.85f) {
    var shielded: Boolean = false
        private set
    private var invertSince: Long? = null
    private var filtered = 0f
    private var primed = false

    fun reset() {
        shielded = false
        invertSince = null
        primed = false
    }

    fun sample(rawGz: Float, atMs: Long): Boolean {
        filtered = if (!primed) {
            primed = true
            rawGz
        } else {
            filtered + alpha * (rawGz - filtered)
        }
        val gz = filtered
        if (!shielded) {
            if (gz < FaceDownShield.INVERT_MPS2) {
                val since = invertSince ?: atMs.also { invertSince = it }
                if (atMs - since >= FaceDownShield.ENGAGE_MS) shielded = true
            } else {
                invertSince = null
            }
        } else if (gz > FaceDownShield.LIFT_MPS2) {
            shielded = false
            invertSince = null
        }
        return shielded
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

    /** First, Middle, Last. A null entry is past the cutoff or the span has already closed. */
    fun candidates(gateEndMs: Long, cutoffMs: Long, stillnessMs: Long): List<Long?> {
        val span = cutoffMs - gateEndMs
        if (span <= 0) return listOf(null, null, null)
        val usableEnd = cutoffMs - marginMs(span, stillnessMs)
        val usable = usableEnd - gateEndMs
        if (usable < 0) return listOf(null, null, null)
        return (0..2).map { i ->
            val at = gateEndMs + (i * usable) / 2
            if (at < cutoffMs) at else null
        }
    }

    fun starts(gateEndMs: Long, cutoffMs: Long, stillnessMs: Long): List<Long> = candidates(gateEndMs, cutoffMs, stillnessMs).filterNotNull()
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

    fun guidance(atMs: Long): String = when {
        atMs < STILL_A_START -> "Lie down and settle"
        atMs < PING -> "Stay still"
        atMs < TURN_START -> "Turn once now"
        atMs < TURN_END -> "Roll once, then be still"
        else -> "Stay still again"
    }

    fun evaluate(samples: List<Pair<Long, Float>>, threshold: Float): Verdict {
        if (samples.size < 2) return Verdict.UNAVAILABLE
        val gaps = samples.zipWithNext { a, b -> b.first - a.first }
        if (gaps.any { it >= 1_000L } || samples.last().first < TOTAL_MS - 1_000L) return Verdict.UNAVAILABLE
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

    sealed class RoomReading {
        data object Unavailable : RoomReading()

        data class NeedsBaseline(val nowDb: Double) : RoomReading()

        data class Compared(val deltaDb: Double, val advice: Advice) : RoomReading()
    }

    fun reading(nowDb: Double?, calibratedDb: Double?): RoomReading = when {
        nowDb == null -> RoomReading.Unavailable
        calibratedDb == null -> RoomReading.NeedsBaseline(nowDb)
        else -> RoomReading.Compared(nowDb - calibratedDb, advice(nowDb - calibratedDb))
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

    /** Partial band around a totem fundamental. Energy below 80 Hz is left out. */
    fun bandHz(fundamentalHz: Double): Pair<Double, Double> {
        val low = fundamentalHz.coerceAtLeast(80.0)
        val high = (fundamentalHz * (792.0 / 174.0)).coerceAtLeast(low + 1.0)
        return low to high
    }
}

/**
 * Version 2 passphrase archive (plan 0006 Core M).
 *
 * `ZENC | version=2 | salt(16) | iv(12) | AES-256-GCM(manifest)`.
 * The manifest is a big-endian stream: entry count as `u32`, then each name (`u16` length),
 * body length (`u32`), SHA-256, and body. Lengths are bounded. The plaintext must be consumed
 * exactly. Version 1 counted entries in one byte and is rejected.
 */
object ZenCapsule {
    const val VERSION: Int = 2
    const val MAX_ENTRIES = 4_096
    const val MAX_NAME_BYTES = 1_024
    const val MAX_ENTRY_BYTES = 32 * 1024 * 1024
    private val magic = byteArrayOf('Z'.code.toByte(), 'E'.code.toByte(), 'N'.code.toByte(), 'C'.code.toByte())

    fun seal(passphrase: CharArray, entries: Map<String, ByteArray>): ByteArray = sealNamed(passphrase, entries.map { it.key to it.value })

    fun sealNamed(passphrase: CharArray, entries: List<Pair<String, ByteArray>>): ByteArray {
        require(entries.size <= MAX_ENTRIES) { "too many entries" }
        require(entries.map { it.first }.distinct().size == entries.size) { "duplicate name" }
        val plain = pack(entries)
        return encryptFramed(passphrase, plain).also { plain.fill(0) }
    }

    fun sealTo(passphrase: CharArray, entries: Map<String, ByteArray>, out: java.io.OutputStream) {
        val sealed = seal(passphrase, entries)
        out.write(sealed)
        sealed.fill(0)
    }

    /**
     * Encrypts named files without holding their bytes in one array.
     * The plaintext layout matches [seal], so [open] can read the result.
     */
    fun sealFiles(passphrase: CharArray, files: List<Pair<String, java.io.File>>, out: java.io.OutputStream) {
        require(files.size <= MAX_ENTRIES) { "too many entries" }
        require(files.map { it.first }.distinct().size == files.size) { "duplicate name" }
        val ordered = files.sortedBy { it.first.encodeToByteArray().decodeToString() }
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        out.write(magic)
        out.write(VERSION)
        out.write(salt)
        out.write(iv)
        val cipher = newCipher(passphrase, salt, iv, decrypt = false)
        val chunk = ByteArray(64 * 1024)
        fun emit(bytes: ByteArray, length: Int = bytes.size) {
            val encoded = cipher.update(bytes, 0, length)
            if (encoded != null && encoded.isNotEmpty()) out.write(encoded)
        }
        emit(intBytes(ordered.size))
        for ((name, file) in ordered) {
            val nameBytes = name.encodeToByteArray()
            require(nameBytes.isNotEmpty() && nameBytes.size <= MAX_NAME_BYTES) { "bad name" }
            val size = file.length()
            require(size in 0..MAX_ENTRY_BYTES.toLong()) { "entry too large" }
            emit(shortBytes(nameBytes.size))
            emit(nameBytes)
            emit(intBytes(size.toInt()))
            emit(sha256(file))
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    emit(chunk, read)
                }
            }
        }
        val tail = cipher.doFinal()
        if (tail != null && tail.isNotEmpty()) out.write(tail)
        salt.fill(0)
        iv.fill(0)
    }

    /** Decrypts a capsule onto [plain] in chunks. The caller deletes [plain]. */
    fun decryptTo(passphrase: CharArray, input: java.io.InputStream, plain: java.io.OutputStream) {
        val header = ByteArray(33)
        readFully(input, header)
        require(header.copyOfRange(0, 4).contentEquals(magic)) { "not a capsule" }
        require((header[4].toInt() and 0xFF) == VERSION) { "unsupported version" }
        val salt = header.copyOfRange(5, 21)
        val iv = header.copyOfRange(21, 33)
        val cipher = newCipher(passphrase, salt, iv, decrypt = true)
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            val decoded = cipher.update(chunk, 0, read)
            if (decoded != null && decoded.isNotEmpty()) plain.write(decoded)
        }
        val tail = cipher.doFinal()
        if (tail != null && tail.isNotEmpty()) plain.write(tail)
        salt.fill(0)
        iv.fill(0)
    }

    /**
     * Writes each unpacked entry through [openEntry]. The stream is closed by this function.
     * A hash mismatch throws before the next entry starts.
     */
    fun unpackTo(plain: java.io.File, openEntry: (String) -> java.io.OutputStream) {
        java.io.DataInputStream(plain.inputStream().buffered()).use { input ->
            val count = input.readInt()
            require(count in 0..MAX_ENTRIES) { "bad count" }
            val seen = HashSet<String>(count)
            repeat(count) {
                val nameLen = input.readUnsignedShort()
                require(nameLen in 1..MAX_NAME_BYTES) { "bad name" }
                val nameBytes = ByteArray(nameLen)
                input.readFully(nameBytes)
                val size = input.readInt()
                require(size in 0..MAX_ENTRY_BYTES) { "bad length" }
                val digest = ByteArray(32)
                input.readFully(digest)
                val name = nameBytes.decodeToString()
                require(seen.add(name)) { "duplicate name" }
                val hash = java.security.MessageDigest.getInstance("SHA-256")
                openEntry(name).use { output ->
                    val chunk = ByteArray(64 * 1024)
                    var left = size
                    while (left > 0) {
                        val read = input.read(chunk, 0, minOf(chunk.size, left))
                        require(read > 0) { "truncated" }
                        hash.update(chunk, 0, read)
                        output.write(chunk, 0, read)
                        left -= read
                    }
                }
                require(digest.contentEquals(hash.digest())) { "manifest mismatch" }
            }
            require(input.read() == -1) { "trailing manifest" }
        }
    }

    fun open(passphrase: CharArray, sealed: ByteArray): Map<String, ByteArray> {
        require(sealed.size > 4 + 1 + 16 + 12) { "truncated" }
        require(sealed.copyOfRange(0, 4).contentEquals(magic)) { "not a capsule" }
        val version = sealed[4].toInt() and 0xFF
        require(version == VERSION) { "unsupported version $version" }
        val salt = sealed.copyOfRange(5, 21)
        val iv = sealed.copyOfRange(21, 33)
        val body = sealed.copyOfRange(33, sealed.size)
        val plain = crypt(passphrase, salt, iv, body, decrypt = true)
        return unpack(plain).also { plain.fill(0) }
    }

    fun openFully(passphrase: CharArray, input: java.io.InputStream): Map<String, ByteArray> {
        val sealed = input.readBytes()
        require(input.read() == -1) { "trailing input" }
        return open(passphrase, sealed)
    }

    private fun pack(entries: List<Pair<String, ByteArray>>): ByteArray {
        val ordered = entries.sortedBy { it.first.encodeToByteArray().decodeToString() }
        val out = java.io.ByteArrayOutputStream()
        val data = java.io.DataOutputStream(out)
        data.writeInt(ordered.size)
        for ((name, body) in ordered) {
            val bytes = name.encodeToByteArray()
            require(bytes.isNotEmpty() && bytes.size <= MAX_NAME_BYTES) { "bad name" }
            require(body.size <= MAX_ENTRY_BYTES) { "entry too large" }
            data.writeShort(bytes.size)
            data.write(bytes)
            data.writeInt(body.size)
            data.write(sha256(body))
            data.write(body)
        }
        data.flush()
        return out.toByteArray()
    }

    internal fun unpack(plain: ByteArray): Map<String, ByteArray> {
        val input = java.io.DataInputStream(java.io.ByteArrayInputStream(plain))
        val count = input.readInt()
        require(count in 0..MAX_ENTRIES) { "bad count" }
        val out = LinkedHashMap<String, ByteArray>(count)
        var seen = 0
        repeat(count) {
            val nameLen = input.readUnsignedShort()
            require(nameLen in 1..MAX_NAME_BYTES) { "bad name" }
            val nameBytes = ByteArray(nameLen)
            input.readFully(nameBytes)
            val size = input.readInt()
            require(size in 0..MAX_ENTRY_BYTES) { "bad length" }
            val digest = ByteArray(32)
            input.readFully(digest)
            val body = ByteArray(size)
            input.readFully(body)
            require(digest.contentEquals(sha256(body))) { "manifest mismatch" }
            val name = nameBytes.decodeToString()
            require(out.put(name, body) == null) { "duplicate name" }
            seen++
        }
        require(seen == count) { "truncated" }
        require(input.read() == -1) { "trailing manifest" }
        return out
    }

    private fun encryptFramed(passphrase: CharArray, plain: ByteArray): ByteArray {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = crypt(passphrase, salt, iv, plain, decrypt = false)
        return magic + byteArrayOf(VERSION.toByte()) + salt + iv + cipher
    }

    private fun sha256(body: ByteArray): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(body)

    private fun sha256(file: java.io.File): ByteArray {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        val chunk = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                hash.update(chunk, 0, read)
            }
        }
        return hash.digest()
    }

    private fun intBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun shortBytes(value: Int): ByteArray = byteArrayOf((value ushr 8).toByte(), value.toByte())

    private fun readFully(input: java.io.InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            require(read > 0) { "truncated" }
            offset += read
        }
    }

    private fun newCipher(passphrase: CharArray, salt: ByteArray, iv: ByteArray, decrypt: Boolean): javax.crypto.Cipher {
        val spec = javax.crypto.spec.PBEKeySpec(passphrase, salt, 600_000, 256)
        val key = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
        spec.clearPassword()
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        val secret = javax.crypto.spec.SecretKeySpec(key.encoded, "AES")
        key.encoded?.fill(0)
        cipher.init(
            if (decrypt) javax.crypto.Cipher.DECRYPT_MODE else javax.crypto.Cipher.ENCRYPT_MODE,
            secret,
            javax.crypto.spec.GCMParameterSpec(128, iv),
        )
        return cipher
    }

    private fun crypt(passphrase: CharArray, salt: ByteArray, iv: ByteArray, body: ByteArray, decrypt: Boolean): ByteArray = newCipher(passphrase, salt, iv, decrypt).doFinal(body)
}
