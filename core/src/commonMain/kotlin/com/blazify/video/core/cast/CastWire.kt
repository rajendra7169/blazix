package com.blazify.video.core.cast

/** One message to or from a cast device: from whom, to whom, about what, and its JSON text. */
internal data class CastMessage(val source: String, val destination: String, val namespace: String, val payload: String)

/**
 * How cast devices frame their messages: each is a small protocol-buffer record, written by hand
 * here as it has only a few fields, after four bytes giving its length.
 */
internal object CastWire {

    fun encode(message: CastMessage): ByteArray {
        val body = Writer().apply {
            varintField(1, 0) // protocol version 1.0
            textField(2, message.source)
            textField(3, message.destination)
            textField(4, message.namespace)
            varintField(5, 0) // the payload is text
            textField(6, message.payload)
        }.bytes()
        val size = body.size
        return byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte()) + body
    }

    /** Reads one record, without its length; null when it isn't one or carries no text. */
    fun decode(body: ByteArray): CastMessage? {
        var source: String? = null
        var destination: String? = null
        var namespace: String? = null
        var payload: String? = null
        var at = 0
        fun varint(): Long? {
            var value = 0L
            var shift = 0
            while (at < body.size && shift < 64) {
                val byte = body[at++].toInt()
                value = value or ((byte and 0x7f).toLong() shl shift)
                if (byte and 0x80 == 0) return value
                shift += 7
            }
            return null
        }
        while (at < body.size) {
            val key = varint() ?: return null
            val field = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> varint() ?: return null
                1 -> at += 8
                2 -> {
                    val length = varint()?.toInt() ?: return null
                    if (length < 0 || at + length > body.size) return null
                    val text = body.decodeToString(at, at + length)
                    at += length
                    when (field) {
                        2 -> source = text
                        3 -> destination = text
                        4 -> namespace = text
                        6 -> payload = text
                    }
                }
                5 -> at += 4
                else -> return null
            }
        }
        return CastMessage(source ?: return null, destination ?: return null, namespace ?: return null, payload ?: return null)
    }

    private class Writer {
        private val out = ArrayList<Byte>()

        fun varint(value: Long) {
            var rest = value
            while (true) {
                if (rest and 0x7fL.inv() == 0L) {
                    out += rest.toByte()
                    return
                }
                out += ((rest and 0x7f) or 0x80).toByte()
                rest = rest ushr 7
            }
        }

        fun varintField(field: Int, value: Long) {
            varint((field shl 3).toLong())
            varint(value)
        }

        fun textField(field: Int, text: String) {
            val bytes = text.encodeToByteArray()
            varint(((field shl 3) or 2).toLong())
            varint(bytes.size.toLong())
            bytes.forEach { out += it }
        }

        fun bytes(): ByteArray = out.toByteArray()
    }
}

/** Gathers the bytes a cast device sends, which come in pieces of any size, into whole messages. */
internal class CastFramer {
    private var pending = ByteArray(0)

    fun feed(bytes: ByteArray): List<CastMessage> {
        pending += bytes
        val messages = mutableListOf<CastMessage>()
        while (pending.size >= 4) {
            val size = ((pending[0].toInt() and 0xff) shl 24) or ((pending[1].toInt() and 0xff) shl 16) or
                ((pending[2].toInt() and 0xff) shl 8) or (pending[3].toInt() and 0xff)
            if (size < 0 || size > MAX_MESSAGE) {
                // Not a cast device, or lost in its stream: nothing more can be read from it.
                pending = ByteArray(0)
                break
            }
            if (pending.size < 4 + size) break
            CastWire.decode(pending.copyOfRange(4, 4 + size))?.let { messages += it }
            pending = pending.copyOfRange(4 + size, pending.size)
        }
        return messages
    }

    private companion object {
        /** Cast devices never send a message near this size. */
        const val MAX_MESSAGE = 1 shl 20
    }
}
