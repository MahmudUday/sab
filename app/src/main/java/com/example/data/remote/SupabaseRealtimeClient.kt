package com.example.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class RealtimeConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

enum class RealtimeOperation {
    INSERT,
    UPDATE,
    DELETE;

    companion object {
        fun fromString(raw: String?): RealtimeOperation? = when (raw?.trim()?.uppercase(Locale.ROOT)) {
            "INSERT" -> INSERT
            "UPDATE" -> UPDATE
            "DELETE" -> DELETE
            else -> null
        }
    }
}

data class PostgresChangeEvent(
    val table: String,
    val operation: RealtimeOperation,
    val record: Map<String, Any?> = emptyMap(),
    val oldRecord: Map<String, Any?> = emptyMap(),
    val receivedAtMs: Long = System.currentTimeMillis()
) {
    val employeeId: String?
        get() = (record["employee_id"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: (oldRecord["employee_id"] as? String)?.trim()?.takeIf { it.isNotEmpty() }

    val slotKey: String?
        get() = (record["slot_key"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: (oldRecord["slot_key"] as? String)?.trim()?.takeIf { it.isNotEmpty() }

    val updatedAtMs: Long
        get() = (record["updated_at"] as? Number)?.toLong() ?: 0L
}

sealed class RealtimeServerFrame {
    data class JoinReply(val topic: String, val status: String, val ref: String?) : RealtimeServerFrame()
    data class PostgresChange(val event: PostgresChangeEvent) : RealtimeServerFrame()
    data class SystemNotice(val message: String) : RealtimeServerFrame()
}

object SupabaseRealtimeProtocol {
    const val REALTIME_TOPIC = "realtime:public"

    fun buildWebSocketUrl(baseUrl: String, apiKey: String): String? {
        val trimmedBase = baseUrl.trim().trimEnd('/')
        val trimmedKey = apiKey.trim()
        if (!trimmedBase.startsWith("https://") || trimmedKey.isBlank()) return null
        val wsBase = "wss://" + trimmedBase.removePrefix("https://")
        val encodedKey = URLEncoder.encode(trimmedKey, Charsets.UTF_8.name())
        return "$wsBase/realtime/v1/websocket?apikey=$encodedKey&vsn=1.0.0"
    }

    fun buildJoinFrame(ref: String, accessToken: String?): String {
        val cleanToken = accessToken?.trim()?.takeIf { it.isNotBlank() }
        val accessTokenJson = cleanToken?.let { ",\"access_token\":${SupabaseEmployeeMapper.jsonQuote(it)}" } ?: ""
        return """{"topic":"$REALTIME_TOPIC","event":"phx_join","payload":{"config":{"broadcast":{"self":false},"presence":{"key":""},"postgres_changes":[{"event":"*","schema":"public","table":"employees"},{"event":"*","schema":"public","table":"employee_photos"},{"event":"*","schema":"public","table":"status_history"},{"event":"*","schema":"public","table":"section_profiles"}]}$accessTokenJson},"ref":${SupabaseEmployeeMapper.jsonQuote(ref)}}"""
    }

    fun buildHeartbeatFrame(ref: String): String {
        return """{"topic":"phoenix","event":"heartbeat","payload":{},"ref":${SupabaseEmployeeMapper.jsonQuote(ref)}}"""
    }

    fun buildAccessTokenFrame(ref: String, accessToken: String): String {
        return """{"topic":"$REALTIME_TOPIC","event":"access_token","payload":{"access_token":${SupabaseEmployeeMapper.jsonQuote(accessToken)}},"ref":${SupabaseEmployeeMapper.jsonQuote(ref)}}"""
    }

    @Suppress("UNCHECKED_CAST")
    fun parseServerFrame(jsonText: String): RealtimeServerFrame? {
        val root = runCatching { SimpleJsonReader(jsonText.trim()).parseValue() as? Map<String, Any?> }
            .getOrNull() ?: return null

        val topic = (root["topic"] as? String).orEmpty()
        val eventName = (root["event"] as? String).orEmpty()
        val ref = root["ref"] as? String
        val payload = root["payload"] as? Map<String, Any?> ?: emptyMap()

        return when (eventName) {
            "phx_reply" -> {
                val status = (payload["status"] as? String).orEmpty()
                RealtimeServerFrame.JoinReply(topic = topic, status = status, ref = ref)
            }
            "postgres_changes" -> {
                val data = payload["data"] as? Map<String, Any?> ?: return null
                val table = (data["table"] as? String)?.trim()?.lowercase(Locale.ROOT) ?: return null
                val op = RealtimeOperation.fromString(data["type"] as? String) ?: return null
                val record = data["record"] as? Map<String, Any?> ?: emptyMap()
                val oldRecord = data["old_record"] as? Map<String, Any?> ?: emptyMap()
                RealtimeServerFrame.PostgresChange(
                    PostgresChangeEvent(
                        table = table,
                        operation = op,
                        record = record,
                        oldRecord = oldRecord
                    )
                )
            }
            "system" -> {
                val msg = (payload["message"] as? String).orEmpty()
                RealtimeServerFrame.SystemNotice(msg)
            }
            else -> null
        }
    }
}

/**
 * Lightweight, zero-extra-dependency RFC 6455 TLS WebSocket client connecting to Supabase Realtime.
 * Emits live Postgres row changes across devices and automatically reconnects with backoff.
 */
class SupabaseRealtimeClient {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runnerJob: Job? = null

    private val _connectionState = MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
    val connectionState: StateFlow<RealtimeConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<PostgresChangeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<PostgresChangeEvent> = _events.asSharedFlow()

    private val refCounter = AtomicLong(1L)
    private val sendLock = Any()

    @Volatile
    private var activeSocket: SSLSocket? = null

    @Volatile
    private var activeOutput: OutputStream? = null

    @Volatile
    private var tokenProvider: () -> String? = { null }

    fun start(accessTokenProvider: () -> String?) {
        tokenProvider = accessTokenProvider
        if (runnerJob?.isActive == true) return
        if (!SupabaseConfig.isConfigured) {
            _connectionState.value = RealtimeConnectionState.DISCONNECTED
            return
        }
        runnerJob = scope.launch {
            var backoffMs = 2_000L
            while (isActive) {
                if (!SupabaseConfig.isConfigured) {
                    _connectionState.value = RealtimeConnectionState.DISCONNECTED
                    delay(10_000L)
                    continue
                }
                val wsUrl = SupabaseRealtimeProtocol.buildWebSocketUrl(
                    baseUrl = SupabaseConfig.baseUrl,
                    apiKey = SupabaseConfig.anonKey
                )
                if (wsUrl == null) {
                    _connectionState.value = RealtimeConnectionState.DISCONNECTED
                    delay(10_000L)
                    continue
                }
                val connectedDurationMs = runSession(wsUrl)
                _connectionState.value = RealtimeConnectionState.DISCONNECTED
                if (!isActive) break
                backoffMs = if (connectedDurationMs > 20_000L) 2_000L else (backoffMs * 2L).coerceAtMost(30_000L)
                delay(backoffMs)
            }
        }
    }

    fun updateAccessToken(token: String?) {
        if (token.isNullOrBlank()) return
        scope.launch {
            sendTextFrame(SupabaseRealtimeProtocol.buildAccessTokenFrame(nextRef(), token))
        }
    }

    fun stop() {
        runnerJob?.cancel()
        runnerJob = null
        closeSocketQuietly()
        _connectionState.value = RealtimeConnectionState.DISCONNECTED
    }

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun runSession(wsUrl: String): Long {
        val startedAt = System.currentTimeMillis()
        var heartbeatJob: Job? = null
        var socket: SSLSocket? = null
        return try {
            _connectionState.value = RealtimeConnectionState.CONNECTING
            val httpsUrl = URL("https://" + wsUrl.removePrefix("wss://"))
            val host = httpsUrl.host
            val port = if (httpsUrl.port > 0) httpsUrl.port else 443
            val pathWithQuery = buildString {
                append(httpsUrl.path.ifBlank { "/" })
                if (!httpsUrl.query.isNullOrBlank()) {
                    append('?').append(httpsUrl.query)
                }
            }

            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            socket = (factory.createSocket() as SSLSocket).apply {
                soTimeout = 70_000
                connect(InetSocketAddress(host, port), 10_000)
                startHandshake()
            }
            activeSocket = socket

            val input = BufferedInputStream(socket.inputStream, 8192)
            val output = socket.outputStream
            activeOutput = output

            val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val secKey = Base64.encode(keyBytes)

            val request = buildString {
                append("GET ").append(pathWithQuery).append(" HTTP/1.1\r\n")
                append("Host: ").append(host).append("\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Key: ").append(secKey).append("\r\n")
                append("Sec-WebSocket-Version: 13\r\n")
                append("User-Agent: SabDirectoryAndroid/1.0\r\n\r\n")
            }
            output.write(request.toByteArray(Charsets.UTF_8))
            output.flush()

            val statusLine = readHttpLine(input)
            if (!statusLine.startsWith("HTTP/1.1 101") && !statusLine.startsWith("HTTP/1.0 101")) {
                return 0L
            }
            while (true) {
                val line = readHttpLine(input)
                if (line.isEmpty()) break
            }

            sendTextFrame(
                SupabaseRealtimeProtocol.buildJoinFrame(
                    ref = nextRef(),
                    accessToken = tokenProvider()
                )
            )
            _connectionState.value = RealtimeConnectionState.CONNECTED

            heartbeatJob = scope.launch {
                while (isActive) {
                    delay(25_000L)
                    if (!sendTextFrame(SupabaseRealtimeProtocol.buildHeartbeatFrame(nextRef()))) {
                        break
                    }
                }
            }

            val fragmentedBuffer = ByteArrayOutputStream()
            var fragmentedOpcode = -1

            while (currentCoroutineContext().isActive) {
                val frame = readWebSocketFrame(input) ?: break
                when (frame.opcode) {
                    0x1 -> { // text frame
                        if (frame.fin) {
                            handleTextPayload(frame.payload.toString(Charsets.UTF_8))
                        } else {
                            fragmentedBuffer.reset()
                            fragmentedBuffer.write(frame.payload)
                            fragmentedOpcode = 0x1
                        }
                    }
                    0x0 -> { // continuation frame
                        if (fragmentedOpcode == 0x1) {
                            fragmentedBuffer.write(frame.payload)
                            if (frame.fin) {
                                handleTextPayload(fragmentedBuffer.toByteArray().toString(Charsets.UTF_8))
                                fragmentedBuffer.reset()
                                fragmentedOpcode = -1
                            }
                        }
                    }
                    0x8 -> { // close
                        sendControlFrame(0x8, ByteArray(0))
                        break
                    }
                    0x9 -> { // ping -> pong
                        sendControlFrame(0xA, frame.payload)
                    }
                    0xA -> { // pong
                        // keepalive acknowledged
                    }
                }
            }
            System.currentTimeMillis() - startedAt
        } catch (_: Throwable) {
            System.currentTimeMillis() - startedAt
        } finally {
            heartbeatJob?.cancel()
            activeOutput = null
            activeSocket = null
            runCatching { socket?.close() }
        }
    }

    private suspend fun handleTextPayload(text: String) {
        when (val parsed = SupabaseRealtimeProtocol.parseServerFrame(text)) {
            is RealtimeServerFrame.PostgresChange -> {
                _events.emit(parsed.event)
            }
            else -> Unit
        }
    }

    private fun nextRef(): String = refCounter.getAndIncrement().toString()

    private fun sendTextFrame(text: String): Boolean {
        return sendWsFrame(opcode = 0x1, payload = text.toByteArray(Charsets.UTF_8))
    }

    private fun sendControlFrame(opcode: Int, payload: ByteArray): Boolean {
        return sendWsFrame(opcode = opcode, payload = payload)
    }

    private fun sendWsFrame(opcode: Int, payload: ByteArray): Boolean {
        val out = activeOutput ?: return false
        return synchronized(sendLock) {
            runCatching {
                val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
                val header = ByteArrayOutputStream(14)
                header.write(0x80 or (opcode and 0x0F))
                val len = payload.size
                when {
                    len <= 125 -> header.write(0x80 or len)
                    len <= 65_535 -> {
                        header.write(0x80 or 126)
                        header.write((len ushr 8) and 0xFF)
                        header.write(len and 0xFF)
                    }
                    else -> {
                        header.write(0x80 or 127)
                        val longLen = len.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            header.write(((longLen ushr shift) and 0xFFL).toInt())
                        }
                    }
                }
                header.write(mask)
                val maskedPayload = ByteArray(len)
                for (i in 0 until len) {
                    maskedPayload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
                out.write(header.toByteArray())
                out.write(maskedPayload)
                out.flush()
                true
            }.getOrDefault(false)
        }
    }

    private fun closeSocketQuietly() {
        runCatching { sendControlFrame(0x8, ByteArray(0)) }
        runCatching { activeSocket?.close() }
        activeSocket = null
        activeOutput = null
    }

    private data class WsFrame(val fin: Boolean, val opcode: Int, val payload: ByteArray)

    private fun readWebSocketFrame(input: BufferedInputStream): WsFrame? {
        val b0 = input.read()
        if (b0 < 0) return null
        val b1 = input.read()
        if (b1 < 0) return null

        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        val lenCode = b1 and 0x7F

        val payloadLen: Long = when (lenCode) {
            in 0..125 -> lenCode.toLong()
            126 -> {
                val hi = readByteOrThrow(input)
                val lo = readByteOrThrow(input)
                ((hi shl 8) or lo).toLong()
            }
            127 -> {
                var value = 0L
                repeat(8) {
                    value = (value shl 8) or readByteOrThrow(input).toLong()
                }
                value
            }
            else -> 0L
        }
        if (payloadLen < 0L || payloadLen > 4L * 1024L * 1024L) {
            return null
        }

        val maskKey = if (masked) readExactly(input, 4) else null
        val payload = readExactly(input, payloadLen.toInt())
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }
        return WsFrame(fin = fin, opcode = opcode, payload = payload)
    }

    private fun readHttpLine(input: BufferedInputStream): String {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b < 0) break
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toByteArray().toString(Charsets.UTF_8)
    }

    private fun readByteOrThrow(input: BufferedInputStream): Int {
        val b = input.read()
        if (b < 0) throw EOFException("Unexpected end of stream")
        return b
    }

    private fun readExactly(input: BufferedInputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buf, offset, length - offset)
            if (read < 0) throw EOFException("Unexpected EOF reading WebSocket frame")
            offset += read
        }
        return buf
    }
}
