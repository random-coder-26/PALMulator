package com.randomware.palmwebosemulator.core.modem

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

enum class ModemRat(val label: String, val copsAct: Int, val speedKbps: Int) {
    NONE("No Service", 0, 0),
    GPRS("GPRS (2G)", 0, 64),
    EDGE("EDGE (2.5G)", 3, 236),
    UMTS_3G("UMTS (3G)", 2, 3840),
    HSPA_PLUS("HSPA+ (3.5G)", 6, 14400);

    companion object {
        fun fromName(name: String?): ModemRat = entries.firstOrNull { it.name == name } ?: UMTS_3G
    }
}

enum class ModemCallState { IDLE, INCOMING, DIALING, ACTIVE, HELD }

data class ModemCallRecord(
    val id: String,
    val number: String,
    val direction: String,
    val timestampMs: Long,
    val durationSec: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("number", number)
        .put("direction", direction)
        .put("timestampMs", timestampMs)
        .put("durationSec", durationSec)

    companion object {
        fun fromJson(obj: JSONObject): ModemCallRecord = ModemCallRecord(
            id = obj.optString("id", UUID.randomUUID().toString()),
            number = obj.optString("number", ""),
            direction = obj.optString("direction", "OUTGOING"),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
            durationSec = obj.optInt("durationSec", 0),
        )
    }
}

data class ModemSmsRecord(
    val id: String,
    val number: String,
    val body: String,
    val direction: String,
    val pduHex: String,
    val timestampMs: Long,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("number", number)
        .put("body", body)
        .put("direction", direction)
        .put("pduHex", pduHex)
        .put("timestampMs", timestampMs)

    companion object {
        fun fromJson(obj: JSONObject): ModemSmsRecord = ModemSmsRecord(
            id = obj.optString("id", UUID.randomUUID().toString()),
            number = obj.optString("number", ""),
            body = obj.optString("body", ""),
            direction = obj.optString("direction", "INCOMING"),
            pduHex = obj.optString("pduHex", ""),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
        )
    }
}

data class ModemUiState(
    val serverPort: Int = 0,
    val guestConnectedCount: Int = 0,
    val carrierName: String = "Palm GSM",
    val signalBars: Int = 4,
    val rat: ModemRat = ModemRat.UMTS_3G,
    val mobileDataEnabled: Boolean = true,
    val airplaneMode: Boolean = false,
    val roaming: Boolean = false,
    val callState: ModemCallState = ModemCallState.IDLE,
    val activeCallNumber: String = "",
    val activeCallDurationSec: Int = 0,
    val pduMode: Boolean = true,
    val callHistory: List<ModemCallRecord> = emptyList(),
    val smsHistory: List<ModemSmsRecord> = emptyList(),
    val atTrafficLog: List<String> = emptyList(),
) {
    val hasCellularVoice: Boolean
        get() = !airplaneMode && signalBars > 0 && rat != ModemRat.NONE

    val hasMobileData: Boolean
        get() = hasCellularVoice && mobileDataEnabled

    val csqRssi: Int
        get() = if (!hasCellularVoice) 99 else when (signalBars) {
            1 -> 6
            2 -> 12
            3 -> 18
            4 -> 24
            else -> 31
        }
}

/**
 * Real 3GPP TS 27.007 / 27.005 Virtual GSM Baseband Modem & oFono Phonesim server.
 * QEMU attaches this server directly to guest UART1 (`/dev/ttyS1`), and Open webOS
 * `ofono` phonesim can also connect over `10.0.2.2:<port>`.
 */
class VirtualGsmModemServer(
    private val scope: CoroutineScope,
    private val onWakeGuestForEvent: () -> Unit,
    private val onStateChangedForPersist: () -> Unit,
) {
    private val _state = MutableStateFlow(ModemUiState())
    val state: StateFlow<ModemUiState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var ringJob: Job? = null
    private var callTimerJob: Job? = null
    private val clients = CopyOnWriteArrayList<ClientSession>()
    private val smsRefCounter = AtomicInteger(1)

    private class ClientSession(
        val socket: Socket,
        val output: OutputStream,
        var echoEnabled: Boolean = false,
        var awaitingSmsPayload: Boolean = false,
        var pendingTextDestination: String? = null,
    )

    fun start(preferredPort: Int = 0): Int {
        stop()
        val ss = ServerSocket(preferredPort, 4, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        val boundPort = ss.localPort
        _state.update { it.copy(serverPort = boundPort) }
        logTraffic("MODEM", "Virtual 3GPP Baseband listening on 127.0.0.1:$boundPort (guest /dev/ttyS1 & 10.0.2.2:$boundPort)")

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val clientSocket = runCatching { ss.accept() }.getOrNull() ?: break
                val session = ClientSession(clientSocket, clientSocket.getOutputStream())
                clients.add(session)
                _state.update { it.copy(guestConnectedCount = clients.size) }
                logTraffic("MODEM", "Guest baseband channel attached (${clients.size} active)")
                launch(Dispatchers.IO) {
                    handleClient(session, clientSocket.getInputStream())
                }
            }
        }
        return boundPort
    }

    fun stop() {
        ringJob?.cancel()
        callTimerJob?.cancel()
        acceptJob?.cancel()
        clients.forEach { runCatching { it.socket.close() } }
        clients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update { it.copy(guestConnectedCount = 0) }
    }

    fun loadPersistedState(
        carrierName: String,
        signalBars: Int,
        rat: ModemRat,
        mobileDataEnabled: Boolean,
        airplaneMode: Boolean,
        roaming: Boolean,
        calls: List<ModemCallRecord>,
        sms: List<ModemSmsRecord>,
    ) {
        _state.update {
            it.copy(
                carrierName = carrierName,
                signalBars = signalBars.coerceIn(0, 5),
                rat = rat,
                mobileDataEnabled = mobileDataEnabled,
                airplaneMode = airplaneMode,
                roaming = roaming,
                callHistory = calls,
                smsHistory = sms,
            )
        }
    }

    fun updateRadio(transform: (ModemUiState) -> ModemUiState) {
        _state.update { cur ->
            val next = transform(cur)
            next.copy(signalBars = next.signalBars.coerceIn(0, 5))
        }
        val s = _state.value
        val regStat = when {
            !s.hasCellularVoice -> 0
            s.roaming -> 5
            else -> 1
        }
        broadcastUnsolicited("+CREG: $regStat")
        broadcastUnsolicited("+CGREG: ${if (s.hasMobileData) regStat else 0}")
        broadcastUnsolicited("+CSQ: ${s.csqRssi},99")
        if (!s.hasCellularVoice && s.callState != ModemCallState.IDLE) {
            endCallInternal(reason = "NO CARRIER")
        }
        onStateChangedForPersist()
    }

    fun injectIncomingCall(number: String, callerName: String = "Incoming Caller") {
        val s = _state.value
        if (!s.hasCellularVoice) {
            logTraffic("HOST", "Ignored incoming call from $number (radio offline / Airplane Mode)")
            return
        }
        if (s.callState != ModemCallState.IDLE) return

        val cleaned = number.trim().ifEmpty { "4085550199" }
        _state.update {
            it.copy(
                callState = ModemCallState.INCOMING,
                activeCallNumber = cleaned,
                activeCallDurationSec = 0,
            )
        }
        onWakeGuestForEvent()
        logTraffic("HOST->GUEST", "Injecting incoming call RING from $cleaned ($callerName)")

        ringJob?.cancel()
        ringJob = scope.launch(Dispatchers.IO) {
            repeat(10) {
                if (_state.value.callState != ModemCallState.INCOMING) return@launch
                broadcastUnsolicited("RING")
                broadcastUnsolicited("+CLIP: \"$cleaned\",129,\"\",,\"$callerName\",0")
                delay(2800L)
            }
            if (_state.value.callState == ModemCallState.INCOMING) {
                endCallInternal(reason = "NO ANSWER", directionOverride = "MISSED")
            }
        }
    }

    fun injectIncomingSms(senderNumber: String, body: String) {
        val s = _state.value
        if (!s.hasCellularVoice) {
            logTraffic("HOST", "Deferred incoming SMS from $senderNumber (radio offline)")
            return
        }
        val cleaned = senderNumber.trim().ifEmpty { "4085550142" }
        val pdu = GsmPduCodec.encodeSmsDeliver(cleaned, body)
        val record = ModemSmsRecord(
            id = UUID.randomUUID().toString(),
            number = cleaned,
            body = body,
            direction = "INCOMING",
            pduHex = pdu.pduHex,
            timestampMs = System.currentTimeMillis(),
        )
        _state.update { it.copy(smsHistory = (listOf(record) + it.smsHistory).take(100)) }
        onWakeGuestForEvent()

        if (_state.value.pduMode) {
            broadcastUnsolicited("+CMT: ,${pdu.tpduLengthBytes}\r\n${pdu.pduHex}")
        } else {
            broadcastUnsolicited("+CMT: \"$cleaned\",,\"26/12/09,11:30:00-32\"\r\n$body")
        }
        logTraffic("HOST->GUEST", "Delivered SMS from $cleaned (PDU ${pdu.tpduLengthBytes}B): $body")
        onStateChangedForPersist()
    }

    fun hangupFromHost() {
        if (_state.value.callState != ModemCallState.IDLE) {
            endCallInternal(reason = "NO CARRIER")
        }
    }

    fun processAtCommandForTest(command: String): String {
        val buf = StringBuilder()
        val dummySocket = Socket()
        val out = object : OutputStream() {
            override fun write(b: Int) { buf.append(b.toChar()) }
        }
        val session = ClientSession(dummySocket, out)
        handleAtLine(session, command)
        return buf.toString()
    }

    private fun handleClient(session: ClientSession, input: InputStream) {
        val sb = StringBuilder()
        val buf = ByteArray(1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                for (i in 0 until n) {
                    val byteVal = buf[i].toInt() and 0xFF
                    if (session.awaitingSmsPayload) {
                        when (byteVal) {
                            0x1A -> { // Ctrl+Z finishes AT+CMGS payload
                                val payload = sb.toString().trim()
                                sb.setLength(0)
                                session.awaitingSmsPayload = false
                                handleOutgoingSmsPayload(session, payload)
                            }
                            0x1B -> { // ESC cancels SMS send
                                sb.setLength(0)
                                session.awaitingSmsPayload = false
                                session.pendingTextDestination = null
                                sendToClient(session, "\r\nOK\r\n")
                            }
                            else -> sb.append(byteVal.toChar())
                        }
                    } else {
                        val ch = byteVal.toChar()
                        if (session.echoEnabled) {
                            runCatching { session.output.write(byteVal) }
                        }
                        if (ch == '\r' || ch == '\n') {
                            val line = sb.toString().trim()
                            sb.setLength(0)
                            if (line.isNotEmpty()) {
                                handleAtLine(session, line)
                            }
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            clients.remove(session)
            runCatching { session.socket.close() }
            _state.update { it.copy(guestConnectedCount = clients.size) }
        }
    }

    private fun handleAtLine(session: ClientSession, rawLine: String) {
        val cmd = rawLine.trim()
        val upper = cmd.uppercase()
        logTraffic("GUEST->MODEM", cmd)
        val s = _state.value

        when {
            upper == "AT" -> sendOk(session)
            upper == "ATZ" -> {
                session.echoEnabled = false
                sendOk(session)
            }
            upper == "ATE0" -> {
                session.echoEnabled = false
                sendOk(session)
            }
            upper == "ATE1" -> {
                session.echoEnabled = true
                sendOk(session)
            }
            upper.startsWith("AT+CMEE") -> sendOk(session)
            upper == "AT+CGMI" -> sendResponse(session, "PALMulator Virtual Baseband")
            upper == "AT+CGMM" -> sendResponse(session, "QEMU-3GPP-HSPA-Modem")
            upper == "AT+CGMR" -> sendResponse(session, "1.0.0-webos-ril")
            upper == "AT+CGSN" -> sendResponse(session, "004401950284712")
            upper == "AT+CPIN?" -> sendResponse(session, "+CPIN: READY")
            upper == "AT+CSQ" -> sendResponse(session, "+CSQ: ${s.csqRssi},99")
            upper == "AT+COPS?" -> {
                if (s.hasCellularVoice) {
                    sendResponse(session, "+COPS: 0,0,\"${s.carrierName}\",${s.rat.copsAct}")
                } else {
                    sendResponse(session, "+COPS: 0")
                }
            }
            upper.startsWith("AT+COPS=") -> sendOk(session)
            upper == "AT+CREG?" -> {
                val stat = when {
                    !s.hasCellularVoice -> 0
                    s.roaming -> 5
                    else -> 1
                }
                sendResponse(session, "+CREG: 2,$stat,\"002A\",\"0010F1\",${s.rat.copsAct}")
            }
            upper.startsWith("AT+CREG=") -> sendOk(session)
            upper == "AT+CGREG?" -> {
                val stat = when {
                    !s.hasMobileData -> 0
                    s.roaming -> 5
                    else -> 1
                }
                sendResponse(session, "+CGREG: 2,$stat,\"002A\",\"0010F1\",${s.rat.copsAct}")
            }
            upper.startsWith("AT+CGREG=") -> sendOk(session)
            upper.startsWith("AT+CGDCONT") || upper.startsWith("AT+CGACT") -> {
                if (s.hasMobileData) sendOk(session) else sendError(session, "+CME ERROR: 30")
            }
            upper.startsWith("AT+CLIP") || upper.startsWith("AT+CNMI") || upper.startsWith("AT+CSCS") -> sendOk(session)
            upper == "AT+CMGF=0" -> {
                _state.update { it.copy(pduMode = true) }
                sendOk(session)
            }
            upper == "AT+CMGF=1" -> {
                _state.update { it.copy(pduMode = false) }
                sendOk(session)
            }
            upper == "AT+CMGF?" -> sendResponse(session, "+CMGF: ${if (s.pduMode) 0 else 1}")
            upper.startsWith("AT+CMGS=") -> {
                val arg = cmd.substringAfter("AT+CMGS=", "").trim()
                session.awaitingSmsPayload = true
                session.pendingTextDestination = if (arg.startsWith("\"")) arg.trim('"') else null
                sendToClient(session, "\r\n> ")
            }
            upper.startsWith("ATD") -> {
                val num = cmd.substring(3).trimEnd(';').trim()
                if (!s.hasCellularVoice) {
                    sendError(session, "NO CARRIER")
                } else {
                    _state.update {
                        it.copy(
                            callState = ModemCallState.ACTIVE,
                            activeCallNumber = num,
                            activeCallDurationSec = 0,
                        )
                    }
                    sendOk(session)
                    startCallTimer()
                    logTraffic("MODEM", "Guest initiated voice call to $num (CONNECTED)")
                }
            }
            upper == "ATA" -> {
                if (s.callState == ModemCallState.INCOMING) {
                    ringJob?.cancel()
                    _state.update { it.copy(callState = ModemCallState.ACTIVE, activeCallDurationSec = 0) }
                    sendOk(session)
                    startCallTimer()
                    logTraffic("MODEM", "Guest answered incoming call (${s.activeCallNumber})")
                } else {
                    sendError(session, "NO CARRIER")
                }
            }
            upper == "ATH" || upper == "AT+CHUP" -> {
                endCallInternal(reason = null)
                sendOk(session)
            }
            upper.startsWith("AT+CHLD=") -> {
                val code = upper.substringAfter("=")
                if (code == "2" && s.callState == ModemCallState.ACTIVE) {
                    _state.update { it.copy(callState = ModemCallState.HELD) }
                } else if (code == "2" && s.callState == ModemCallState.HELD) {
                    _state.update { it.copy(callState = ModemCallState.ACTIVE) }
                } else if (code == "0" || code == "1") {
                    endCallInternal(reason = null)
                }
                sendOk(session)
            }
            upper.startsWith("AT+VTS=") -> {
                logTraffic("MODEM", "Guest DTMF tone: ${cmd.substringAfter("=")}")
                sendOk(session)
            }
            upper == "AT+CLCC" -> {
                if (s.callState != ModemCallState.IDLE) {
                    val dir = if (s.callState == ModemCallState.INCOMING) 1 else 0
                    val stat = when (s.callState) {
                        ModemCallState.ACTIVE -> 0
                        ModemCallState.HELD -> 1
                        ModemCallState.DIALING -> 2
                        ModemCallState.INCOMING -> 4
                        ModemCallState.IDLE -> 0
                    }
                    sendResponse(session, "+CLCC: 1,$dir,$stat,0,0,\"${s.activeCallNumber}\",129")
                } else {
                    sendOk(session)
                }
            }
            else -> sendOk(session)
        }
    }

    private fun handleOutgoingSmsPayload(session: ClientSession, payload: String) {
        val s = _state.value
        if (!s.hasCellularVoice) {
            sendError(session, "+CMS ERROR: 30")
            logTraffic("MODEM", "Rejected guest SMS (No network service / Airplane Mode)")
            return
        }

        val (dest, body) = if (session.pendingTextDestination != null) {
            session.pendingTextDestination!! to payload
        } else {
            val decoded = GsmPduCodec.decodeSmsSubmit(payload)
            if (decoded != null) decoded.destinationNumber to decoded.body
            else "Unknown" to payload
        }
        session.pendingTextDestination = null

        val ref = smsRefCounter.getAndIncrement() % 255
        val record = ModemSmsRecord(
            id = UUID.randomUUID().toString(),
            number = dest,
            body = body,
            direction = "OUTGOING",
            pduHex = payload,
            timestampMs = System.currentTimeMillis(),
        )
        _state.update { it.copy(smsHistory = (listOf(record) + it.smsHistory).take(100)) }
        sendResponse(session, "+CMGS: $ref")
        logTraffic("GUEST->HOST", "Guest sent SMS to $dest: $body")
        onStateChangedForPersist()
    }

    private fun startCallTimer() {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                if (_state.value.callState == ModemCallState.ACTIVE) {
                    _state.update { it.copy(activeCallDurationSec = it.activeCallDurationSec + 1) }
                } else if (_state.value.callState == ModemCallState.IDLE) {
                    break
                }
            }
        }
    }

    private fun endCallInternal(reason: String?, directionOverride: String? = null) {
        ringJob?.cancel()
        callTimerJob?.cancel()
        val s = _state.value
        if (s.callState != ModemCallState.IDLE) {
            val rec = ModemCallRecord(
                id = UUID.randomUUID().toString(),
                number = s.activeCallNumber,
                direction = directionOverride ?: if (s.callState == ModemCallState.INCOMING) "MISSED" else "CALL",
                timestampMs = System.currentTimeMillis(),
                durationSec = s.activeCallDurationSec,
            )
            _state.update {
                it.copy(
                    callState = ModemCallState.IDLE,
                    activeCallNumber = "",
                    activeCallDurationSec = 0,
                    callHistory = (listOf(rec) + it.callHistory).take(60),
                )
            }
            onStateChangedForPersist()
        }
        if (reason != null) {
            broadcastUnsolicited(reason)
        }
    }

    private fun sendOk(session: ClientSession) = sendToClient(session, "\r\nOK\r\n")
    private fun sendError(session: ClientSession, err: String) = sendToClient(session, "\r\n$err\r\n")
    private fun sendResponse(session: ClientSession, line: String) = sendToClient(session, "\r\n$line\r\n\r\nOK\r\n")

    private fun sendToClient(session: ClientSession, text: String) {
        runCatching {
            synchronized(session.output) {
                session.output.write(text.toByteArray(Charsets.US_ASCII))
                session.output.flush()
            }
        }
    }

    private fun broadcastUnsolicited(line: String) {
        val bytes = "\r\n$line\r\n".toByteArray(Charsets.US_ASCII)
        clients.forEach { session ->
            runCatching {
                synchronized(session.output) {
                    session.output.write(bytes)
                    session.output.flush()
                }
            }
        }
    }

    private fun logTraffic(tag: String, line: String) {
        _state.update { cur ->
            val next = cur.atTrafficLog + "[$tag] $line"
            cur.copy(atTrafficLog = if (next.size > 160) next.takeLast(160) else next)
        }
    }

    companion object {
        fun encodeCallsJson(list: List<ModemCallRecord>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeCallsJson(json: String): List<ModemCallRecord> = runCatching {
            val arr = JSONArray(json)
            buildList { for (i in 0 until arr.length()) add(ModemCallRecord.fromJson(arr.getJSONObject(i))) }
        }.getOrDefault(emptyList())

        fun encodeSmsJson(list: List<ModemSmsRecord>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeSmsJson(json: String): List<ModemSmsRecord> = runCatching {
            val arr = JSONArray(json)
            buildList { for (i in 0 until arr.length()) add(ModemSmsRecord.fromJson(arr.getJSONObject(i))) }
        }.getOrDefault(emptyList())
    }
}
