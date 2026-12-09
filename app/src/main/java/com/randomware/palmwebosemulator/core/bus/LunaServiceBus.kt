package com.randomware.palmwebosemulator.core.bus

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class LunaMessage(
    val id: Long,
    val timestampMs: Long,
    val sender: String,
    val uri: String,
    val payload: String,
    val response: String,
    val isError: Boolean = false,
)

typealias LunaServiceHandler = (method: String, params: JSONObject) -> JSONObject

/**
 * Simulated webOS Luna Service Bus (ls2 / ls-hubd) supporting `luna://com.palm.*` calls,
 * live `ls-monitor` traffic inspection, and `luna-send` CLI invocations.
 */
class LunaServiceBus {
    private val nextId = AtomicLong(1L)
    private val handlers = ConcurrentHashMap<String, LunaServiceHandler>()

    private val _messages = MutableStateFlow<List<LunaMessage>>(emptyList())
    val messages: StateFlow<List<LunaMessage>> = _messages.asStateFlow()

    fun registerService(serviceName: String, handler: LunaServiceHandler) {
        handlers[serviceName.trim().lowercase()] = handler
    }

    fun registeredServices(): List<String> = handlers.keys.sorted()

    fun clearLog() {
        _messages.value = emptyList()
    }

    fun emitSignal(sender: String, uri: String, payload: JSONObject) {
        val msg = LunaMessage(
            id = nextId.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            sender = sender,
            uri = uri,
            payload = payload.toString(),
            response = """{"returnValue":true,"signal":true}""",
            isError = false,
        )
        appendMessage(msg)
    }

    fun call(
        uri: String,
        payloadJson: String = "{}",
        sender: String = "com.palm.lunasysmgr",
    ): JSONObject {
        val normalized = uri.trim()
        val parsed = parseLunaUri(normalized)
        if (parsed == null) {
            val err = JSONObject()
                .put("returnValue", false)
                .put("errorCode", -1)
                .put("errorText", "Invalid Luna URI: $uri (expected luna://service/method)")
            appendMessage(
                LunaMessage(
                    id = nextId.getAndIncrement(),
                    timestampMs = System.currentTimeMillis(),
                    sender = sender,
                    uri = normalized,
                    payload = payloadJson,
                    response = err.toString(),
                    isError = true,
                )
            )
            return err
        }

        val (service, method) = parsed
        val params = runCatching {
            if (payloadJson.isBlank()) JSONObject() else JSONObject(payloadJson)
        }.getOrElse { JSONObject() }

        val handler = handlers[service.lowercase()]
        val response = if (handler == null) {
            JSONObject()
                .put("returnValue", false)
                .put("errorCode", -2)
                .put("errorText", "Service does not exist: $service")
        } else {
            runCatching { handler(method, params) }.getOrElse { ex ->
                JSONObject()
                    .put("returnValue", false)
                    .put("errorCode", -500)
                    .put("errorText", ex.message ?: "Internal service exception")
            }
        }

        val isError = !response.optBoolean("returnValue", true)
        appendMessage(
            LunaMessage(
                id = nextId.getAndIncrement(),
                timestampMs = System.currentTimeMillis(),
                sender = sender,
                uri = normalized,
                payload = params.toString(),
                response = response.toString(),
                isError = isError,
            )
        )
        return response
    }

    private fun parseLunaUri(uri: String): Pair<String, String>? {
        val withoutScheme = when {
            uri.startsWith("luna://") -> uri.removePrefix("luna://")
            uri.startsWith("palm://") -> uri.removePrefix("palm://")
            else -> return null
        }
        val slashIndex = withoutScheme.indexOf('/')
        if (slashIndex <= 0) return null
        val service = withoutScheme.substring(0, slashIndex)
        val method = withoutScheme.substring(slashIndex + 1).trimStart('/')
        return service to method
    }

    private fun appendMessage(msg: LunaMessage) {
        _messages.update { current ->
            val next = current + msg
            if (next.size > MAX_LOG_SIZE) next.takeLast(MAX_LOG_SIZE) else next
        }
    }

    companion object {
        private const val MAX_LOG_SIZE = 350
    }
}
