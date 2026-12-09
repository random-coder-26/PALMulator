package com.randomware.palmwebosemulator.core.telephony

import com.randomware.palmwebosemulator.core.bus.LunaServiceBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class RadioTechnology(val label: String, val badge: String, val speedKbps: Int) {
    NONE("No Service", "", 0),
    GPRS("GPRS (2G)", "G", 64),
    EDGE("EDGE (2.5G)", "E", 236),
    EVDO_3G("EvDO Rev.A (3G)", "Ev", 3100),
    UMTS_3G("UMTS (3G)", "3G", 3840),
    HSPA_PLUS("HSPA+ (3.5G)", "H+", 14400);

    companion object {
        fun fromName(name: String?): RadioTechnology =
            entries.firstOrNull { it.name == name } ?: EVDO_3G
    }
}

enum class CallStatus { IDLE, INCOMING, DIALING, ALERTING, ACTIVE, ON_HOLD, ENDED }

enum class CallLogType { INCOMING, OUTGOING, MISSED }

data class ActiveCall(
    val id: String,
    val number: String,
    val contactName: String,
    val status: CallStatus,
    val isIncoming: Boolean,
    val durationSec: Int = 0,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val dtmfEntered: String = "",
)

data class CallLogEntry(
    val id: String,
    val number: String,
    val contactName: String,
    val timestampMs: Long,
    val durationSec: Int,
    val type: CallLogType,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("number", number)
        .put("contactName", contactName)
        .put("timestampMs", timestampMs)
        .put("durationSec", durationSec)
        .put("type", type.name)

    companion object {
        fun fromJson(obj: JSONObject): CallLogEntry = CallLogEntry(
            id = obj.optString("id", UUID.randomUUID().toString()),
            number = obj.optString("number", ""),
            contactName = obj.optString("contactName", "Unknown"),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
            durationSec = obj.optInt("durationSec", 0),
            type = runCatching { CallLogType.valueOf(obj.optString("type", "OUTGOING")) }
                .getOrDefault(CallLogType.OUTGOING),
        )
    }
}

enum class SmsStatus { SENDING, SENT, DELIVERED, FAILED, RECEIVED }

data class SmsMessage(
    val id: String,
    val threadNumber: String,
    val contactName: String,
    val body: String,
    val timestampMs: Long,
    val isIncoming: Boolean,
    val status: SmsStatus,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("threadNumber", threadNumber)
        .put("contactName", contactName)
        .put("body", body)
        .put("timestampMs", timestampMs)
        .put("isIncoming", isIncoming)
        .put("status", status.name)

    companion object {
        fun fromJson(obj: JSONObject): SmsMessage = SmsMessage(
            id = obj.optString("id", UUID.randomUUID().toString()),
            threadNumber = obj.optString("threadNumber", ""),
            contactName = obj.optString("contactName", "Unknown"),
            body = obj.optString("body", ""),
            timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
            isIncoming = obj.optBoolean("isIncoming", false),
            status = runCatching { SmsStatus.valueOf(obj.optString("status", "SENT")) }
                .getOrDefault(SmsStatus.SENT),
        )
    }
}

data class RadioState(
    val carrierName: String = "Sprint",
    val signalBars: Int = 4,
    val radioTech: RadioTechnology = RadioTechnology.EVDO_3G,
    val mobileDataEnabled: Boolean = true,
    val wifiEnabled: Boolean = true,
    val airplaneMode: Boolean = false,
    val roaming: Boolean = false,
    val dataTxKb: Long = 148L,
    val dataRxKb: Long = 1240L,
    val activeDataTransfer: Boolean = false,
    val ipAddress: String = "10.148.22.91",
    val imei: String = "004401950284712",
    val rssiDbm: Int = -75,
) {
    val hasCellularVoice: Boolean
        get() = !airplaneMode && signalBars > 0 && radioTech != RadioTechnology.NONE

    val hasMobileDataConnection: Boolean
        get() = hasCellularVoice && mobileDataEnabled

    val hasAnyInternet: Boolean
        get() = !airplaneMode && (wifiEnabled || hasMobileDataConnection)
}

data class TelephonyUiState(
    val radio: RadioState = RadioState(),
    val activeCall: ActiveCall? = null,
    val callLogs: List<CallLogEntry> = emptyList(),
    val smsMessages: List<SmsMessage> = emptyList(),
    val unreadSmsCount: Int = 0,
    val diagnosticOverlayVisible: Boolean = false,
)

class TelephonyManagerService(
    private val scope: CoroutineScope,
    private val bus: LunaServiceBus,
    private val onIncomingCallEvent: (ActiveCall) -> Unit,
    private val onIncomingSmsEvent: (SmsMessage) -> Unit,
    private val onModemLog: (String) -> Unit,
    private val onStatePersistedChange: () -> Unit,
) {
    private val _state = MutableStateFlow(TelephonyUiState())
    val state: StateFlow<TelephonyUiState> = _state.asStateFlow()

    private var callTimerJob: Job? = null
    private var dialSequenceJob: Job? = null

    val directoryContacts = mapOf(
        "408-555-0199" to "Jon Rubinstein",
        "408-555-0142" to "Matias Duarte",
        "800-555-7256" to "Palm Support",
        "650-555-0188" to "HP Synergy Bot",
    )

    init {
        registerLunaEndpoints()
    }

    fun loadPersistedState(
        radio: RadioState,
        callLogs: List<CallLogEntry>,
        smsMessages: List<SmsMessage>,
    ) {
        val initialMessages = smsMessages.ifEmpty { defaultSeedMessages() }
        val initialCalls = callLogs.ifEmpty { defaultSeedCallLogs() }
        _state.update {
            it.copy(
                radio = radio.copy(rssiDbm = signalBarsToDbm(radio.signalBars)),
                callLogs = initialCalls,
                smsMessages = initialMessages,
            )
        }
    }

    fun lookupContact(number: String): String {
        val digits = number.filter { it.isDigit() }
        directoryContacts.forEach { (k, v) ->
            if (k.filter { it.isDigit() } == digits) return v
        }
        return number.ifBlank { "Unknown" }
    }

    // --- Radio & Mobile Data controls ---

    fun updateRadio(transform: (RadioState) -> RadioState) {
        _state.update { cur ->
            val updated = transform(cur.radio)
            val normalized = updated.copy(
                signalBars = updated.signalBars.coerceIn(0, 5),
                rssiDbm = if (updated.airplaneMode || updated.signalBars == 0) -120 else signalBarsToDbm(updated.signalBars),
            )
            cur.copy(radio = normalized)
        }
        val r = _state.value.radio
        onModemLog(
            if (r.airplaneMode) {
                "Airplane Mode ON — RF transceiver powered down"
            } else {
                "Radio update: ${r.carrierName} ${r.radioTech.label} (${r.signalBars}/5, ${r.rssiDbm} dBm, Data=${r.mobileDataEnabled})"
            }
        )
        bus.emitSignal("PmWanDaemon", "luna://com.palm.wan/status", wanStatusJson())
        if (!r.hasCellularVoice && _state.value.activeCall != null) {
            endCall(dropped = true)
        }
        onStatePersistedChange()
    }

    fun recordDataTransfer(txKb: Long, rxKb: Long) {
        if (!_state.value.radio.hasAnyInternet) return
        _state.update { cur ->
            cur.copy(
                radio = cur.radio.copy(
                    dataTxKb = cur.radio.dataTxKb + txKb,
                    dataRxKb = cur.radio.dataRxKb + rxKb,
                    activeDataTransfer = true,
                )
            )
        }
        scope.launch {
            delay(1400L)
            _state.update { it.copy(radio = it.radio.copy(activeDataTransfer = false)) }
        }
    }

    fun setDiagnosticOverlayVisible(visible: Boolean) {
        _state.update { it.copy(diagnosticOverlayVisible = visible) }
    }

    // --- Voice Calls ---

    fun placeOutgoingCall(rawNumber: String): Boolean {
        val number = rawNumber.trim()
        if (number.isEmpty()) return false

        // Authentic Palm/webOS diagnostic dialer codes
        if (number == "##33284#" || number.equals("##DEBUG#", ignoreCase = true) || number == "*#06#") {
            setDiagnosticOverlayVisible(true)
            onModemLog("Dialer intercepted diagnostic code: $number")
            return true
        }

        if (!_state.value.radio.hasCellularVoice) {
            onModemLog("Outgoing call to $number failed: No cellular service / Airplane mode")
            bus.emitSignal(
                "com.palm.telephony",
                "luna://com.palm.telephony/callError",
                JSONObject().put("number", number).put("reason", "NO_SERVICE"),
            )
            return false
        }

        if (_state.value.activeCall != null) return false

        val call = ActiveCall(
            id = UUID.randomUUID().toString(),
            number = number,
            contactName = lookupContact(number),
            status = CallStatus.DIALING,
            isIncoming = false,
        )
        _state.update { it.copy(activeCall = call) }
        onModemLog("Dialing $number via ${_state.value.radio.carrierName} (${_state.value.radio.radioTech.label})")
        bus.emitSignal("com.palm.telephony", "luna://com.palm.telephony/dial", JSONObject().put("number", number))

        dialSequenceJob?.cancel()
        dialSequenceJob = scope.launch {
            delay(1100L)
            if (_state.value.activeCall?.id != call.id) return@launch
            _state.update { it.copy(activeCall = it.activeCall?.copy(status = CallStatus.ALERTING)) }
            delay(1800L)
            if (_state.value.activeCall?.id != call.id) return@launch
            _state.update { it.copy(activeCall = it.activeCall?.copy(status = CallStatus.ACTIVE)) }
            onModemLog("Voice circuit established with ${call.contactName} ($number)")
            startCallTimer(call.id)
        }
        return true
    }

    fun injectIncomingCall(number: String, customName: String? = null) {
        if (_state.value.radio.airplaneMode || _state.value.radio.signalBars == 0) {
            onModemLog("Incoming call from $number ignored (device unreachable / Airplane Mode)")
            return
        }
        if (_state.value.activeCall != null) return

        val resolvedName = customName?.takeIf { it.isNotBlank() } ?: lookupContact(number)
        val call = ActiveCall(
            id = UUID.randomUUID().toString(),
            number = number,
            contactName = resolvedName,
            status = CallStatus.INCOMING,
            isIncoming = true,
        )
        _state.update { it.copy(activeCall = call) }
        onModemLog("RING: Incoming voice call from $resolvedName ($number)")
        bus.emitSignal(
            "com.palm.telephony",
            "luna://com.palm.telephony/incomingCall",
            JSONObject().put("number", number).put("contactName", resolvedName),
        )
        onIncomingCallEvent(call)
    }

    fun answerIncomingCall() {
        val call = _state.value.activeCall ?: return
        if (call.status != CallStatus.INCOMING) return
        _state.update { it.copy(activeCall = call.copy(status = CallStatus.ACTIVE)) }
        onModemLog("Call answered: ${call.contactName}")
        bus.emitSignal("com.palm.telephony", "luna://com.palm.telephony/answer", JSONObject().put("id", call.id))
        startCallTimer(call.id)
    }

    fun ignoreIncomingCall(replyWithSmsText: String? = null) {
        val call = _state.value.activeCall ?: return
        val log = CallLogEntry(
            id = UUID.randomUUID().toString(),
            number = call.number,
            contactName = call.contactName,
            timestampMs = System.currentTimeMillis(),
            durationSec = 0,
            type = CallLogType.MISSED,
        )
        _state.update {
            it.copy(
                activeCall = null,
                callLogs = (listOf(log) + it.callLogs).take(MAX_CALL_LOGS),
            )
        }
        onModemLog("Incoming call declined: ${call.contactName}")
        if (!replyWithSmsText.isNullOrBlank()) {
            sendSms(call.number, replyWithSmsText)
        }
        onStatePersistedChange()
    }

    fun endCall(dropped: Boolean = false) {
        val call = _state.value.activeCall ?: return
        callTimerJob?.cancel()
        dialSequenceJob?.cancel()
        val type = when {
            call.isIncoming && call.durationSec == 0 -> CallLogType.MISSED
            call.isIncoming -> CallLogType.INCOMING
            else -> CallLogType.OUTGOING
        }
        val log = CallLogEntry(
            id = UUID.randomUUID().toString(),
            number = call.number,
            contactName = call.contactName,
            timestampMs = System.currentTimeMillis(),
            durationSec = call.durationSec,
            type = type,
        )
        _state.update {
            it.copy(
                activeCall = null,
                callLogs = (listOf(log) + it.callLogs).take(MAX_CALL_LOGS),
            )
        }
        onModemLog(
            if (dropped) "Call DROPPED (${call.contactName}) due to RF signal loss"
            else "Call ended (${call.contactName}, ${call.durationSec}s)"
        )
        bus.emitSignal(
            "com.palm.telephony",
            "luna://com.palm.telephony/hangup",
            JSONObject().put("durationSec", call.durationSec).put("dropped", dropped),
        )
        onStatePersistedChange()
    }

    fun toggleMute() {
        _state.update { cur ->
            cur.copy(activeCall = cur.activeCall?.copy(isMuted = !cur.activeCall.isMuted))
        }
    }

    fun toggleSpeaker() {
        _state.update { cur ->
            cur.copy(activeCall = cur.activeCall?.copy(isSpeakerOn = !cur.activeCall.isSpeakerOn))
        }
    }

    fun toggleHold() {
        _state.update { cur ->
            val call = cur.activeCall ?: return@update cur
            val nextStatus = when (call.status) {
                CallStatus.ACTIVE -> CallStatus.ON_HOLD
                CallStatus.ON_HOLD -> CallStatus.ACTIVE
                else -> call.status
            }
            cur.copy(activeCall = call.copy(status = nextStatus))
        }
    }

    fun sendDtmfTone(digit: Char) {
        _state.update { cur ->
            val call = cur.activeCall ?: return@update cur
            cur.copy(activeCall = call.copy(dtmfEntered = (call.dtmfEntered + digit).takeLast(16)))
        }
    }

    private fun startCallTimer(callId: String) {
        callTimerJob?.cancel()
        callTimerJob = scope.launch {
            while (true) {
                delay(1000L)
                val call = _state.value.activeCall
                if (call == null || call.id != callId) break
                if (call.status == CallStatus.ACTIVE) {
                    _state.update { it.copy(activeCall = call.copy(durationSec = call.durationSec + 1)) }
                }
            }
        }
    }

    // --- SMS Messaging ---

    fun sendSms(toNumber: String, body: String, autoReplyEnabled: Boolean = true): SmsMessage {
        val cleanedNumber = toNumber.trim().ifBlank { "408-555-0199" }
        val contact = lookupContact(cleanedNumber)
        val hasNetwork = _state.value.radio.hasCellularVoice
        val messageId = UUID.randomUUID().toString()
        val msg = SmsMessage(
            id = messageId,
            threadNumber = cleanedNumber,
            contactName = contact,
            body = body.trim(),
            timestampMs = System.currentTimeMillis(),
            isIncoming = false,
            status = if (hasNetwork) SmsStatus.SENDING else SmsStatus.FAILED,
        )
        _state.update { cur ->
            cur.copy(smsMessages = (cur.smsMessages + msg).takeLast(MAX_SMS))
        }
        onModemLog(
            if (hasNetwork) "SMS PDU queued to $cleanedNumber (${body.length} chars)"
            else "SMS send FAILED to $cleanedNumber (No Service / Airplane Mode)"
        )
        bus.emitSignal(
            "com.palm.messaging",
            "luna://com.palm.messaging/sendMessage",
            JSONObject().put("to", cleanedNumber).put("status", msg.status.name),
        )
        onStatePersistedChange()

        if (hasNetwork) {
            scope.launch {
                delay(750L)
                val stillConnected = _state.value.radio.hasCellularVoice
                val finalStatus = if (stillConnected) SmsStatus.DELIVERED else SmsStatus.FAILED
                _state.update { cur ->
                    cur.copy(
                        smsMessages = cur.smsMessages.map {
                            if (it.id == messageId) it.copy(status = finalStatus) else it
                        }
                    )
                }
                recordDataTransfer(txKb = 2L, rxKb = 1L)
                onStatePersistedChange()

                if (stillConnected && autoReplyEnabled) {
                    delay(2100L)
                    if (_state.value.radio.hasCellularVoice) {
                        val reply = generateSimulatedReply(contact, body)
                        injectIncomingSms(cleanedNumber, reply, contact)
                    }
                }
            }
        }
        return msg
    }

    fun retrySms(messageId: String) {
        val original = _state.value.smsMessages.firstOrNull { it.id == messageId } ?: return
        if (!_state.value.radio.hasCellularVoice) return
        _state.update { cur ->
            cur.copy(
                smsMessages = cur.smsMessages.map {
                    if (it.id == messageId) it.copy(status = SmsStatus.SENDING) else it
                }
            )
        }
        scope.launch {
            delay(700L)
            val ok = _state.value.radio.hasCellularVoice
            _state.update { cur ->
                cur.copy(
                    smsMessages = cur.smsMessages.map {
                        if (it.id == messageId) it.copy(status = if (ok) SmsStatus.DELIVERED else SmsStatus.FAILED) else it
                    }
                )
            }
            onStatePersistedChange()
        }
    }

    fun injectIncomingSms(fromNumber: String, body: String, customName: String? = null) {
        if (!_state.value.radio.hasCellularVoice) {
            onModemLog("Incoming SMS from $fromNumber deferred (radio offline)")
            return
        }
        val cleaned = fromNumber.trim().ifBlank { "408-555-0199" }
        val contact = customName?.takeIf { it.isNotBlank() } ?: lookupContact(cleaned)
        val msg = SmsMessage(
            id = UUID.randomUUID().toString(),
            threadNumber = cleaned,
            contactName = contact,
            body = body.trim(),
            timestampMs = System.currentTimeMillis(),
            isIncoming = true,
            status = SmsStatus.RECEIVED,
        )
        _state.update { cur ->
            cur.copy(
                smsMessages = (cur.smsMessages + msg).takeLast(MAX_SMS),
                unreadSmsCount = cur.unreadSmsCount + 1,
            )
        }
        onModemLog("Incoming SMS received from $contact ($cleaned)")
        bus.emitSignal(
            "com.palm.messaging",
            "luna://com.palm.messaging/incomingMessage",
            JSONObject().put("from", cleaned).put("contact", contact).put("preview", body.take(40)),
        )
        onIncomingSmsEvent(msg)
        onStatePersistedChange()
    }

    fun markAllSmsRead() {
        _state.update { it.copy(unreadSmsCount = 0) }
    }

    fun clearHistoryToDefaults() {
        _state.update {
            it.copy(
                callLogs = defaultSeedCallLogs(),
                smsMessages = defaultSeedMessages(),
                unreadSmsCount = 0,
            )
        }
    }

    private fun generateSimulatedReply(contact: String, incomingText: String): String {
        val lower = incomingText.lowercase()
        return when {
            "battery" in lower || "power" in lower || "touchstone" in lower ->
                "Touchstone inductive charging still feels like magic on webOS! Dock it for Exhibition Mode."
            "call" in lower || "ring" in lower ->
                "Got your text — feel free to dial me from the Phone card or inject a call in Host Controls."
            "synergy" in lower || "card" in lower || "webos" in lower ->
                "Cards and Synergy were years ahead of their time. Swipe up on the gesture bar anytime!"
            contact == "Jon Rubinstein" ->
                "Good to hear from you! Keep testing the Palm webOS stack — let me know how boot logs look."
            contact == "Matias Duarte" ->
                "Love the smooth gesture transitions. Try flicking cards away or stacking them on webOS 2.1/3.0!"
            contact == "Palm Support" ->
                "Palm Support: Your simulated baseband & Synergy messaging services are operating normally."
            else ->
                "Auto-reply from $contact: Received \"${incomingText.take(36)}\" over ${_state.value.radio.radioTech.label}."
        }
    }

    fun wanStatusJson(): JSONObject {
        val r = _state.value.radio
        return JSONObject()
            .put("returnValue", true)
            .put("carrier", r.carrierName)
            .put("signalBars", r.signalBars)
            .put("rssiDbm", r.rssiDbm)
            .put("radioTech", r.radioTech.label)
            .put("mobileDataEnabled", r.mobileDataEnabled)
            .put("wifiEnabled", r.wifiEnabled)
            .put("airplaneMode", r.airplaneMode)
            .put("roaming", r.roaming)
            .put("connected", r.hasAnyInternet)
            .put("ipAddress", if (r.hasAnyInternet) r.ipAddress else "0.0.0.0")
            .put("dataTxKb", r.dataTxKb)
            .put("dataRxKb", r.dataRxKb)
    }

    private fun registerLunaEndpoints() {
        bus.registerService("com.palm.wan") { method, params ->
            when (method.lowercase().substringAfterLast('/')) {
                "status", "getstatus" -> wanStatusJson()
                "setdataenabled" -> {
                    val enabled = params.optBoolean("enabled", true)
                    updateRadio { it.copy(mobileDataEnabled = enabled) }
                    wanStatusJson()
                }
                "setairplanemode" -> {
                    val enabled = params.optBoolean("enabled", false)
                    updateRadio { it.copy(airplaneMode = enabled) }
                    wanStatusJson()
                }
                else -> JSONObject()
                    .put("returnValue", false)
                    .put("errorText", "Unknown com.palm.wan method: $method")
            }
        }

        bus.registerService("com.palm.telephony") { method, params ->
            when (method.lowercase().substringAfterLast('/')) {
                "status", "networkstatus" -> wanStatusJson()
                    .put("activeCall", _state.value.activeCall?.status?.name ?: "IDLE")
                    .put("imei", _state.value.radio.imei)
                "dial" -> {
                    val num = params.optString("number", "408-555-0199")
                    val ok = placeOutgoingCall(num)
                    JSONObject().put("returnValue", ok).put("number", num)
                }
                "hangup" -> {
                    endCall()
                    JSONObject().put("returnValue", true)
                }
                "calllogs" -> {
                    val arr = JSONArray()
                    _state.value.callLogs.take(10).forEach { arr.put(it.toJson()) }
                    JSONObject().put("returnValue", true).put("logs", arr)
                }
                else -> JSONObject()
                    .put("returnValue", false)
                    .put("errorText", "Unknown com.palm.telephony method: $method")
            }
        }

        bus.registerService("com.palm.messaging") { method, params ->
            when (method.lowercase().substringAfterLast('/')) {
                "sendmessage" -> {
                    val to = params.optString("to", "408-555-0199")
                    val text = params.optString("text", "Hello from luna-send!")
                    val msg = sendSms(to, text)
                    JSONObject().put("returnValue", msg.status != SmsStatus.FAILED).put("id", msg.id)
                }
                "listmessages" -> {
                    val arr = JSONArray()
                    _state.value.smsMessages.takeLast(15).forEach { arr.put(it.toJson()) }
                    JSONObject().put("returnValue", true).put("count", _state.value.smsMessages.size).put("messages", arr)
                }
                else -> JSONObject()
                    .put("returnValue", false)
                    .put("errorText", "Unknown com.palm.messaging method: $method")
            }
        }
    }

    private fun signalBarsToDbm(bars: Int): Int = when (bars) {
        0 -> -120
        1 -> -108
        2 -> -97
        3 -> -86
        4 -> -75
        else -> -63
    }

    companion object {
        private const val MAX_CALL_LOGS = 60
        private const val MAX_SMS = 200

        fun defaultSeedMessages(): List<SmsMessage> {
            val now = System.currentTimeMillis()
            return listOf(
                SmsMessage(
                    id = "seed_sms_1",
                    threadNumber = "408-555-0199",
                    contactName = "Jon Rubinstein",
                    body = "Welcome to PALMulator! Try switching between Palm webOS 1.4.5, 2.1, HP webOS 3.0.5, and Open webOS 1.0.",
                    timestampMs = now - 3600_000L,
                    isIncoming = true,
                    status = SmsStatus.RECEIVED,
                ),
                SmsMessage(
                    id = "seed_sms_2",
                    threadNumber = "408-555-0142",
                    contactName = "Matias Duarte",
                    body = "Swipe up on the bottom gesture bar for Card View, swipe left for Back, or open Host Controls (wrench) to inject calls & Touchstone docking!",
                    timestampMs = now - 1800_000L,
                    isIncoming = true,
                    status = SmsStatus.RECEIVED,
                ),
            )
        }

        fun defaultSeedCallLogs(): List<CallLogEntry> {
            val now = System.currentTimeMillis()
            return listOf(
                CallLogEntry(
                    id = "seed_call_1",
                    number = "408-555-0199",
                    contactName = "Jon Rubinstein",
                    timestampMs = now - 7200_000L,
                    durationSec = 142,
                    type = CallLogType.INCOMING,
                ),
                CallLogEntry(
                    id = "seed_call_2",
                    number = "800-555-7256",
                    contactName = "Palm Support",
                    timestampMs = now - 2400_000L,
                    durationSec = 65,
                    type = CallLogType.OUTGOING,
                ),
            )
        }
    }
}
