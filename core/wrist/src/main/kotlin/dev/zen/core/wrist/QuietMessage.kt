package dev.zen.core.wrist

/** Only relative aggregate times cross devices. The request wall stamp rejects delayed starts. */
object QuietMessage {
    const val START = "/zen/quiet/start"
    const val STOP = "/zen/quiet/stop"
    const val RESULT = "/zen/quiet/result"

    data class Request(val id: String, val wall: Long) {
        fun encode() = "$id|$wall".encodeToByteArray()
    }

    data class Result(val id: String, val startOffset: Long, val endOffset: Long, val count: Int, val settling: Boolean) {
        fun encode() = "$id|$startOffset|$endOffset|$count|$settling".encodeToByteArray()
    }

    fun request(bytes: ByteArray, now: Long): Request? = runCatching {
        require(bytes.size <= 96)
        val fields = bytes.decodeToString().split('|')
        require(fields.size == 2 && fields[0].matches(Regex("[a-f0-9-]{36}:[0-9]{1,6}")))
        Request(fields[0], fields[1].toLong()).also { require(it.wall in (now - 5000)..now) }
    }.getOrNull()

    fun result(bytes: ByteArray): Result? = runCatching {
        require(bytes.size <= 128)
        val f = bytes.decodeToString().split('|')
        require(f.size == 5)
        Result(f[0], f[1].toLong(), f[2].toLong(), f[3].toInt(), f[4].toBooleanStrict()).also {
            require(it.startOffset in 30_000..60_000 && it.endOffset in (it.startOffset + 120_000)..QuietMotion.BLOCK)
            require(it.count in 540..901)
        }
    }.getOrNull()
}
