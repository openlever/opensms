package io.github.smsbridge.access

import java.io.ByteArrayOutputStream

/** Minimal bounded codec for the official pbbp2 Frame wire schema; no Android/server SDK dependency. */
internal data class FeishuFrame(
    val seqId: Long = 0, val logId: Long = 0, val service: Int = 0, val method: Int = 0,
    val headers: List<Pair<String, String>> = emptyList(),
    val encoding: String? = null, val payloadType: String? = null,
    val payload: ByteArray? = null, val logIdNew: String? = null,
) {
    fun header(key: String) = headers.firstOrNull { it.first == key }?.second
    fun encode(): ByteArray = ProtoWriter().apply {
        number(1, seqId); number(2, logId); number(3, service.toLong()); number(4, method.toLong())
        headers.forEach { (key, value) -> bytes(5, ProtoWriter().apply { string(1, key); string(2, value) }.result()) }
        encoding?.let { string(6, it) }; payloadType?.let { string(7, it) }
        payload?.let { bytes(8, it) }; logIdNew?.let { string(9, it) }
    }.result()

    companion object {
        const val MAX_BYTES = 1_048_576
        fun ping(service: Int) = FeishuFrame(service = service, headers = listOf("type" to "ping"))
        fun decode(bytes: ByteArray): FeishuFrame {
            require(bytes.size <= MAX_BYTES) { "长连接帧过大" }
            val input = ProtoReader(bytes)
            var seq = 0L; var log = 0L; var service = 0; var method = 0
            val headers = mutableListOf<Pair<String, String>>()
            var encoding: String? = null; var type: String? = null; var payload: ByteArray? = null; var logNew: String? = null
            val required = mutableSetOf<Int>()
            while (!input.done()) {
                val tag = input.tag()
                when (tag.first) {
                    in 1..4 -> {
                        require(tag.second == 0); val value = input.number(); required += tag.first
                        when (tag.first) { 1 -> seq = value; 2 -> log = value; 3 -> service = value.toInt(); 4 -> method = value.toInt() }
                    }
                    5 -> {
                        require(tag.second == 2 && headers.size < 128)
                        val nested = ProtoReader(input.bytes()); var key: String? = null; var value: String? = null
                        while (!nested.done()) {
                            val field = nested.tag()
                            when (field.first) {
                                1 -> { require(field.second == 2); key = nested.string() }
                                2 -> { require(field.second == 2); value = nested.string() }
                                else -> nested.skip(field.second)
                            }
                        }
                        require(key != null && value != null); headers += key to value
                    }
                    in 6..9 -> {
                        require(tag.second == 2)
                        when (tag.first) { 6 -> encoding = input.string(); 7 -> type = input.string(); 8 -> payload = input.bytes(); 9 -> logNew = input.string() }
                    }
                    else -> input.skip(tag.second)
                }
            }
            require(required.size == 4) { "长连接帧缺少必填字段" }
            return FeishuFrame(seq, log, service, method, headers, encoding, type, payload, logNew)
        }
    }
}

private class ProtoWriter {
    private val output = ByteArrayOutputStream()
    private fun varint(value: Long) {
        var n = value
        while (n and -128L != 0L) { output.write((n.toInt() and 127) or 128); n = n ushr 7 }
        output.write(n.toInt())
    }
    fun number(field: Int, value: Long) { varint((field shl 3).toLong()); varint(value) }
    fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))
    fun bytes(field: Int, value: ByteArray) { varint(((field shl 3) or 2).toLong()); varint(value.size.toLong()); output.write(value) }
    fun result(): ByteArray = output.toByteArray()
}

private class ProtoReader(private val input: ByteArray) {
    private var position = 0
    fun done() = position == input.size
    fun number(): Long {
        var value = 0L
        for (index in 0..9) {
            require(position < input.size) { "长连接帧截断" }
            val byte = input[position++].toInt() and 255
            if (index == 9) require(byte <= 1) { "长连接整数溢出" }
            value = value or ((byte and 127).toLong() shl (index * 7))
            if (byte < 128) return value
        }
        error("长连接整数溢出")
    }
    fun tag(): Pair<Int, Int> {
        val value = number(); require(value in 8..0xFFFFFFFFL)
        return (value ushr 3).toInt() to (value and 7).toInt()
    }
    fun bytes(): ByteArray {
        val length = number(); require(length in 0..(input.size - position).toLong())
        val end = position + length.toInt(); return input.copyOfRange(position, end).also { position = end }
    }
    fun string() = bytes().toString(Charsets.UTF_8)
    fun skip(wire: Int) {
        when (wire) {
            0 -> number()
            1 -> { require(input.size - position >= 8); position += 8 }
            2 -> bytes()
            5 -> { require(input.size - position >= 4); position += 4 }
            else -> error("不支持的长连接字段类型")
        }
    }
}

/** SDK fragments are indexed from zero and expire after five seconds. Bounds prevent unbounded buffering. */
internal class FeishuFragments(private val clock: () -> Long = System::currentTimeMillis) {
    private data class Parts(val count: Int, val until: Long, val values: MutableMap<Int, ByteArray> = mutableMapOf())
    private val pending = mutableMapOf<String, Parts>()
    fun combine(frame: FeishuFrame): ByteArray? {
        val payload = frame.payload ?: return null
        require(frame.encoding.isNullOrEmpty() || frame.encoding == "json") { "不支持的事件编码" }
        val count = frame.header("sum")?.toIntOrNull() ?: error("缺少事件分片数量")
        val seq = frame.header("seq")?.toIntOrNull() ?: error("缺少事件分片序号")
        require(count in 1..256 && seq in 0 until count)
        if (count == 1) return payload
        val id = frame.header("message_id") ?: error("缺少事件ID")
        require(id.length in 1..200)
        pending.entries.removeAll { it.value.until < clock() }
        require(pending.size < 32 || id in pending)
        val parts = pending.getOrPut(id) { Parts(count, clock() + 5_000) }
        require(parts.count == count)
        parts.values[seq]?.let { require(it.contentEquals(payload)) }
        parts.values[seq] = payload
        if (parts.values.values.sumOf { it.size } > FeishuFrame.MAX_BYTES) {
            pending.remove(id); error("事件合包过大")
        }
        if (parts.values.size != count) return null
        pending.remove(id)
        return ByteArrayOutputStream().apply { repeat(count) { write(parts.values.getValue(it)) } }.toByteArray()
    }
}
