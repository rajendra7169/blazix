package com.blazify.video.core.together

/*
 * The few parts of protocol buffers the watch-together server speaks: numbers as varints,
 * true or false, text and nested messages as length-prefixed bytes, and the volume as a
 * four-byte float. Written by hand, as the messages are small and few, so no generated
 * code or extra library is needed on either platform.
 */

/** Builds one message, field by field. Empty and zero values are left out, as protocol buffers do. */
internal class WireWriter {
    private val out = ArrayList<Byte>()

    private fun varint(value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out += v.toByte()
                return
            }
            out += ((v and 0x7F) or 0x80).toByte()
            v = v ushr 7
        }
    }

    private fun key(field: Int, wireType: Int) = varint((field.toLong() shl 3) or wireType.toLong())

    fun long(field: Int, value: Long) = apply { if (value != 0L) { key(field, VARINT); varint(value) } }

    fun bool(field: Int, value: Boolean) = apply { if (value) { key(field, VARINT); varint(1) } }

    fun bytes(field: Int, value: ByteArray) = apply {
        if (value.isEmpty()) return@apply
        key(field, LENGTH)
        varint(value.size.toLong())
        value.forEach { out += it }
    }

    fun string(field: Int, value: String) = bytes(field, value.encodeToByteArray())

    fun message(field: Int, value: WireWriter) = apply {
        val inner = value.toBytes()
        key(field, LENGTH)
        varint(inner.size.toLong())
        inner.forEach { out += it }
    }

    fun float(field: Int, value: Float) = apply {
        if (value == 0f) return@apply
        key(field, FIXED32)
        val bits = value.toRawBits()
        for (i in 0 until 4) out += (bits ushr (8 * i)).toByte()
    }

    fun toBytes(): ByteArray = out.toByteArray()
}

/** Reads one message: every field by number, the last value winning, and repeated ones all kept. */
internal class WireReader(bytes: ByteArray) {
    private val values = mutableMapOf<Int, MutableList<Any>>()

    init {
        var at = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (at < bytes.size) {
                val b = bytes[at++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            return result
        }
        while (at < bytes.size) {
            val key = varint()
            val field = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                VARINT -> values.getOrPut(field) { mutableListOf() } += varint()
                LENGTH -> {
                    val size = varint().toInt().coerceIn(0, bytes.size - at)
                    values.getOrPut(field) { mutableListOf() } += bytes.copyOfRange(at, at + size)
                    at += size
                }
                FIXED32 -> {
                    var bits = 0
                    for (i in 0 until 4) bits = bits or ((bytes.getOrElse(at + i) { 0 }.toInt() and 0xFF) shl (8 * i))
                    at += 4
                    values.getOrPut(field) { mutableListOf() } += bits
                }
                FIXED64 -> at += 8
                else -> at = bytes.size
            }
        }
    }

    fun long(field: Int): Long = values[field]?.lastOrNull() as? Long ?: 0L

    fun bool(field: Int): Boolean = long(field) != 0L

    fun string(field: Int): String = (values[field]?.lastOrNull() as? ByteArray)?.decodeToString() ?: ""

    fun bytes(field: Int): ByteArray = values[field]?.lastOrNull() as? ByteArray ?: ByteArray(0)

    fun message(field: Int): WireReader? = (values[field]?.lastOrNull() as? ByteArray)?.let(::WireReader)

    fun messages(field: Int): List<WireReader> = values[field].orEmpty().filterIsInstance<ByteArray>().map(::WireReader)

    fun strings(field: Int): List<String> = values[field].orEmpty().filterIsInstance<ByteArray>().map { it.decodeToString() }

    fun float(field: Int): Float = (values[field]?.lastOrNull() as? Int)?.let(Float::fromBits) ?: 0f
}

private const val VARINT = 0
private const val FIXED64 = 1
private const val LENGTH = 2
private const val FIXED32 = 5
