package com.randomware.palmwebosemulator.core.vm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

data class QmpEventLog(
    val timestampMs: Long,
    val direction: String,
    val payload: String,
)

/**
 * QEMU Machine Protocol (QMP) JSON-RPC client for real hypervisor control:
 * - ACPI power button (`system_powerdown`)
 * - vCPU suspend/resume (`stop` / `cont`)
 * - Hardware reset & quit (`system_reset` / `quit`)
 * - Live NIC carrier link control (`set_link`) for mobile data simulation
 * - QCOW2 live VM snapshots (`human-monitor-command` -> `savevm` / `loadvm`)
 */
class QmpClient(
    private val scope: CoroutineScope,
    private val onVmEvent: (eventName: String, data: JSONObject?) -> Unit,
) {
    private val writeMutex = Mutex()
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var readerJob: Job? = null
    private var pendingResponse: CompletableDeferred<JSONObject>? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _events = MutableStateFlow<List<QmpEventLog>>(emptyList())
    val events: StateFlow<List<QmpEventLog>> = _events.asStateFlow()

    fun connect(host: String = "127.0.0.1", port: Int) {
        disconnect()
        readerJob = scope.launch(Dispatchers.IO) {
            var attempts = 0
            while (isActive && attempts < 40) {
                attempts++
                try {
                    val s = Socket()
                    s.connect(InetSocketAddress(host, port), 800)
                    s.soTimeout = 0
                    socket = s
                    writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))

                    // Read QMP greeting banner
                    val greeting = reader.readLine() ?: throw IllegalStateException("EOF reading QMP greeting")
                    logLine("RX", greeting)

                    // Negotiate capabilities
                    sendRaw("""{"execute":"qmp_capabilities"}""")
                    val capResp = reader.readLine() ?: throw IllegalStateException("EOF reading QMP cap response")
                    logLine("RX", capResp)
                    _connected.value = true

                    // Event & response loop
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank()) continue
                        logLine("RX", line)
                        val json = runCatching { JSONObject(line) }.getOrNull() ?: continue
                        if (json.has("event")) {
                            onVmEvent(json.optString("event"), json.optJSONObject("data"))
                        } else {
                            pendingResponse?.complete(json)
                        }
                    }
                    break
                } catch (_: Exception) {
                    closeSocketOnly()
                    delay(250L)
                }
            }
            _connected.value = false
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        closeSocketOnly()
        _connected.value = false
    }

    suspend fun execute(command: String, arguments: JSONObject? = null): JSONObject? =
        withContext(Dispatchers.IO) {
            if (!_connected.value) return@withContext null
            writeMutex.withLock {
                val req = JSONObject().put("execute", command)
                if (arguments != null) req.put("arguments", arguments)
                val deferred = CompletableDeferred<JSONObject>()
                pendingResponse = deferred
                runCatching { sendRaw(req.toString()) }.onFailure {
                    pendingResponse = null
                    return@withContext null
                }
                val result = withTimeoutOrNull(5000L) { deferred.await() }
                pendingResponse = null
                result
            }
        }

    suspend fun systemPowerdown(): Boolean = execute("system_powerdown") != null
    suspend fun systemReset(): Boolean = execute("system_reset") != null
    suspend fun quitVm(): Boolean = execute("quit") != null
    suspend fun stopVcpu(): Boolean = execute("stop") != null
    suspend fun contVcpu(): Boolean = execute("cont") != null

    suspend fun setNicLink(nicName: String, up: Boolean): Boolean =
        execute("set_link", JSONObject().put("name", nicName).put("up", up)) != null

    suspend fun sendKeyCodes(vararg qcodes: String): Boolean {
        val keys = JSONArray()
        qcodes.forEach { code ->
            keys.put(JSONObject().put("type", "qcode").put("data", code))
        }
        return execute("send-key", JSONObject().put("keys", keys)) != null
    }

    suspend fun humanMonitorCommand(cmd: String): String {
        val resp = execute("human-monitor-command", JSONObject().put("command-line", cmd))
        return resp?.optString("return", resp.toString()) ?: "(QMP disconnected)"
    }

    suspend fun saveSnapshot(tag: String): String = humanMonitorCommand("savevm $tag")
    suspend fun loadSnapshot(tag: String): String = humanMonitorCommand("loadvm $tag")
    suspend fun listSnapshots(): String = humanMonitorCommand("info snapshots")

    private fun sendRaw(line: String) {
        val w = writer ?: return
        logLine("TX", line)
        w.write(line)
        w.write("\r\n")
        w.flush()
    }

    private fun logLine(dir: String, payload: String) {
        val cur = _events.value
        val next = cur + QmpEventLog(System.currentTimeMillis(), dir, payload)
        _events.value = if (next.size > 150) next.takeLast(150) else next
    }

    private fun closeSocketOnly() {
        runCatching { writer?.close() }
        runCatching { socket?.close() }
        writer = null
        socket = null
    }
}
