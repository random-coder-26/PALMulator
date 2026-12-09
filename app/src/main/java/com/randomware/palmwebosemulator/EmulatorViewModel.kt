package com.randomware.palmwebosemulator

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.randomware.palmwebosemulator.core.apps.CustomWebOsApp
import com.randomware.palmwebosemulator.core.boot.BootLogLevel
import com.randomware.palmwebosemulator.core.boot.BootSequenceEngine
import com.randomware.palmwebosemulator.core.boot.BootState
import com.randomware.palmwebosemulator.core.boot.BootViewMode
import com.randomware.palmwebosemulator.core.bus.LunaMessage
import com.randomware.palmwebosemulator.core.bus.LunaServiceBus
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.power.PowerManagerService
import com.randomware.palmwebosemulator.core.power.PowerState
import com.randomware.palmwebosemulator.core.power.PowerUiState
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.storage.EmulatorPersistence
import com.randomware.palmwebosemulator.core.storage.PersistedEmulatorSnapshot
import com.randomware.palmwebosemulator.core.telephony.CallStatus
import com.randomware.palmwebosemulator.core.telephony.RadioState
import com.randomware.palmwebosemulator.core.telephony.TelephonyManagerService
import com.randomware.palmwebosemulator.core.telephony.TelephonyUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

sealed class CardType(val stackKey: String) {
    data object Phone : CardType("communications")
    data object Messaging : CardType("communications")
    data object Browser : CardType("web")
    data object DevicePower : CardType("system")
    data object Terminal : CardType("developer")
    data object AppStudio : CardType("developer")
    data class CustomWebApp(val customAppId: String) : CardType("custom_$customAppId")
}

data class WebOsCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val type: CardType,
    val accentHex: Long,
)

enum class NotificationKind { SMS, CALL, BATTERY, SYSTEM, WEBAPP }

data class WebOsNotification(
    val id: String,
    val title: String,
    val body: String,
    val timestampMs: Long,
    val kind: NotificationKind,
    val actionCardType: CardType? = null,
)

data class ShellUiState(
    val profile: WebOsProfile = WebOsProfile.PALM_WEBOS_1_4_5,
    val openCards: List<WebOsCard> = emptyList(),
    val focusedCardId: String? = null,
    val launcherOpen: Boolean = false,
    val statusPopoverOpen: Boolean = false,
    val dashboardExpanded: Boolean = false,
    val hostSheetOpen: Boolean = false,
    val justTypeQuery: String = "",
    val activeBanner: WebOsNotification? = null,
    val notifications: List<WebOsNotification> = emptyList(),
    val customApps: List<CustomWebOsApp> = CustomWebOsApp.defaultSampleApps(),
    val activeSmsThreadNumber: String? = null,
    val terminalOutputLines: List<String> = listOf(
        "PALMulator Luna Shell (novaterm) ready.",
        "Type 'help', 'dmesg', 'uname -a', or 'luna-send luna://com.palm.power/batteryStatus {}'",
    ),
    val ringerMuted: Boolean = false,
) {
    val hasUnreadNotifications: Boolean get() = notifications.isNotEmpty()
    val focusedCard: WebOsCard? get() = openCards.firstOrNull { it.id == focusedCardId }
}

class EmulatorViewModel(application: Application) : AndroidViewModel(application) {

    private val persistence = EmulatorPersistence(application.applicationContext)
    val bus = LunaServiceBus()
    val bootEngine = BootSequenceEngine(viewModelScope, bus)

    private val _shell = MutableStateFlow(ShellUiState())
    val shell: StateFlow<ShellUiState> = _shell.asStateFlow()

    val bootState: StateFlow<BootState> = bootEngine.state
    val lunaMessages: StateFlow<List<LunaMessage>> = bus.messages

    private var bannerDismissJob: Job? = null
    private var persistJob: Job? = null

    val powerService: PowerManagerService = PowerManagerService(
        scope = viewModelScope,
        bus = bus,
        onLowBatteryAlert = { pct ->
            pushNotification(
                title = "Low Battery ($pct%)",
                body = "Connect USB, AC charger, or place on Touchstone Dock.",
                kind = NotificationKind.BATTERY,
                actionCardType = CardType.DevicePower,
            )
            bootEngine.appendRuntimeLog("powerd", "Low battery warning triggered ($pct%)", BootLogLevel.WARN)
        },
        onCriticalShutdown = {
            initiateShutdown("Critical battery level (<= 2%)")
        },
        onPowerLog = { msg ->
            bootEngine.appendRuntimeLog("powerd", msg, BootLogLevel.DAEMON)
        },
        onRequestReboot = {
            rebootDevice()
        },
        onRequestShutdown = {
            initiateShutdown("User requested power off")
        },
        isActiveCallOrData = {
            val t = telephonyService.state.value
            val inCall = t.activeCall != null && t.activeCall.status != CallStatus.IDLE
            val dataOn = t.radio.hasMobileDataConnection
            inCall to dataOn
        },
    )

    val telephonyService: TelephonyManagerService = TelephonyManagerService(
        scope = viewModelScope,
        bus = bus,
        onIncomingCallEvent = { call ->
            powerService.wakeDevice(exitExhibition = true)
            pushNotification(
                title = "Incoming Call",
                body = "${call.contactName} (${call.number})",
                kind = NotificationKind.CALL,
                actionCardType = CardType.Phone,
            )
        },
        onIncomingSmsEvent = { msg ->
            pushNotification(
                title = msg.contactName,
                body = msg.body,
                kind = NotificationKind.SMS,
                actionCardType = CardType.Messaging,
            )
            if (powerService.state.value.powerState == PowerState.DIMMED) {
                powerService.recordUserActivity()
            }
        },
        onModemLog = { msg ->
            bootEngine.appendRuntimeLog(_shell.value.profile.modemDaemon, msg, BootLogLevel.DAEMON)
        },
        onStatePersistedChange = {
            schedulePersist()
        },
    )

    val powerState: StateFlow<PowerUiState> = powerService.state
    val telephonyState: StateFlow<TelephonyUiState> = telephonyService.state

    init {
        registerSystemLunaEndpoints()
        powerService.startTicker()
        viewModelScope.launch {
            val snapshot = persistence.loadSnapshot()
            _shell.update {
                it.copy(
                    profile = snapshot.profile,
                    customApps = snapshot.customApps,
                )
            }
            bootEngine.setViewMode(snapshot.bootViewMode)
            powerService.applyPersistedSettings(
                batteryLevel = snapshot.batteryLevel,
                chargeSource = snapshot.chargeSource,
                brightness = snapshot.screenBrightness,
                timeoutSec = snapshot.screenTimeoutSec,
                exhibitionEnabled = snapshot.exhibitionEnabled,
            )
            telephonyService.loadPersistedState(
                radio = snapshot.radio,
                callLogs = snapshot.callLogs,
                smsMessages = snapshot.smsMessages,
            )
            bootProfile(snapshot.profile, recoveryMode = false, fastBoot = false)
        }
    }

    // --- Boot, Profile & Power lifecycle ---

    fun bootProfile(
        profile: WebOsProfile,
        recoveryMode: Boolean = false,
        fastBoot: Boolean = false,
    ) {
        _shell.update {
            it.copy(
                profile = profile,
                openCards = emptyList(),
                focusedCardId = null,
                launcherOpen = false,
                statusPopoverOpen = false,
                dashboardExpanded = false,
            )
        }
        powerService.setPowerState(if (recoveryMode) PowerState.RECOVERY else PowerState.BOOTING)
        bootEngine.startBoot(profile = profile, recoveryMode = recoveryMode, fastBoot = fastBoot) {
            if (!recoveryMode) {
                powerService.setPowerState(PowerState.ACTIVE)
                pushNotification(
                    title = profile.displayName,
                    body = "Booted ${profile.deviceModel} (${profile.kernelRelease.substringBefore(' ')})",
                    kind = NotificationKind.SYSTEM,
                    actionCardType = CardType.Terminal,
                )
            }
        }
        schedulePersist()
    }

    fun switchOsProfile(profile: WebOsProfile) {
        if (profile == _shell.value.profile && powerState.value.powerState == PowerState.ACTIVE) return
        telephonyService.updateRadio {
            it.copy(
                carrierName = profile.defaultCarrier,
                radioTech = com.randomware.palmwebosemulator.core.telephony.RadioTechnology.fromName(profile.defaultRadioTech),
            )
        }
        bootProfile(profile = profile, recoveryMode = false, fastBoot = false)
    }

    fun rebootDevice(recoveryMode: Boolean = false, fastBoot: Boolean = false) {
        val currentProfile = _shell.value.profile
        bootProfile(currentProfile, recoveryMode = recoveryMode, fastBoot = fastBoot)
    }

    fun initiateShutdown(reason: String = "User power off") {
        powerService.setPowerState(PowerState.SHUTTING_DOWN)
        bootEngine.startShutdown(_shell.value.profile, reason) {
            powerService.setPowerState(PowerState.OFF)
            schedulePersist()
        }
    }

    fun powerOnFromOff() {
        if (powerState.value.batteryPercentInt <= 2 && powerState.value.chargeSource == ChargeSource.NONE) {
            powerService.setBatteryLevel(15f)
        }
        bootProfile(_shell.value.profile, recoveryMode = false, fastBoot = false)
    }

    fun setBootViewMode(mode: BootViewMode) {
        bootEngine.setViewMode(mode)
        schedulePersist()
    }

    fun toggleBootPause() {
        bootEngine.togglePause()
    }

    fun setChargeSource(source: ChargeSource) {
        powerService.setChargeSource(source, _shell.value.profile.supportsExhibition)
        schedulePersist()
    }

    fun setBatteryLevel(percent: Float) {
        powerService.setBatteryLevel(percent)
        schedulePersist()
    }

    fun setScreenBrightness(value: Float) {
        powerService.setScreenBrightness(value)
        schedulePersist()
    }

    fun setScreenTimeoutSec(seconds: Int) {
        powerService.setScreenTimeoutSec(seconds)
        schedulePersist()
    }

    fun setExhibitionEnabled(enabled: Boolean) {
        powerService.setExhibitionEnabled(enabled)
        schedulePersist()
    }

    fun toggleRingerMuted() {
        _shell.update { it.copy(ringerMuted = !it.ringerMuted) }
    }

    // --- Luna Shell, Cards & Gestures ---

    fun touchActivity() {
        powerService.recordUserActivity()
    }

    fun openCard(type: CardType) {
        touchActivity()
        val existing = _shell.value.openCards.firstOrNull { it.type == type }
        if (existing != null) {
            _shell.update {
                it.copy(
                    focusedCardId = existing.id,
                    launcherOpen = false,
                    statusPopoverOpen = false,
                    dashboardExpanded = false,
                )
            }
            if (type == CardType.Messaging) telephonyService.markAllSmsRead()
            return
        }

        val card = createCardForType(type) ?: return
        _shell.update { cur ->
            cur.copy(
                openCards = cur.openCards + card,
                focusedCardId = card.id,
                launcherOpen = false,
                statusPopoverOpen = false,
                dashboardExpanded = false,
            )
        }
        if (type == CardType.Messaging) telephonyService.markAllSmsRead()
        bus.emitSignal(
            sender = "LunaSysMgr",
            uri = "luna://com.palm.applicationManager/launch",
            payload = JSONObject().put("title", card.title).put("stack", card.type.stackKey),
        )
    }

    fun focusCard(cardId: String) {
        touchActivity()
        val card = _shell.value.openCards.firstOrNull { it.id == cardId }
        _shell.update {
            it.copy(
                focusedCardId = cardId,
                launcherOpen = false,
                statusPopoverOpen = false,
                dashboardExpanded = false,
            )
        }
        if (card?.type == CardType.Messaging) telephonyService.markAllSmsRead()
    }

    fun enterCardView() {
        touchActivity()
        _shell.update {
            it.copy(
                focusedCardId = null,
                launcherOpen = false,
                statusPopoverOpen = false,
                dashboardExpanded = false,
            )
        }
    }

    fun dismissCard(cardId: String) {
        touchActivity()
        _shell.update { cur ->
            val remaining = cur.openCards.filterNot { it.id == cardId }
            val nextFocused = if (cur.focusedCardId == cardId) null else cur.focusedCardId
            cur.copy(openCards = remaining, focusedCardId = nextFocused)
        }
    }

    fun onGestureBack() {
        touchActivity()
        val s = _shell.value
        when {
            s.hostSheetOpen -> _shell.update { it.copy(hostSheetOpen = false) }
            s.statusPopoverOpen -> _shell.update { it.copy(statusPopoverOpen = false) }
            s.dashboardExpanded -> _shell.update { it.copy(dashboardExpanded = false) }
            s.launcherOpen -> _shell.update { it.copy(launcherOpen = false) }
            telephonyState.value.diagnosticOverlayVisible -> telephonyService.setDiagnosticOverlayVisible(false)
            s.activeSmsThreadNumber != null && s.focusedCard?.type == CardType.Messaging ->
                _shell.update { it.copy(activeSmsThreadNumber = null) }
            s.focusedCardId != null -> enterCardView()
            powerState.value.isInExhibitionMode -> powerService.setExhibitionModeActive(false)
            else -> Unit
        }
    }

    fun onGestureNextCard() {
        touchActivity()
        val cards = _shell.value.openCards
        if (cards.size < 2) return
        val curIdx = cards.indexOfFirst { it.id == _shell.value.focusedCardId }
        val nextCard = cards[(curIdx + 1) % cards.size]
        focusCard(nextCard.id)
    }

    fun toggleLauncher(open: Boolean? = null) {
        touchActivity()
        _shell.update {
            it.copy(
                launcherOpen = open ?: !it.launcherOpen,
                statusPopoverOpen = false,
                dashboardExpanded = false,
            )
        }
    }

    fun toggleStatusPopover(open: Boolean? = null) {
        touchActivity()
        _shell.update {
            it.copy(
                statusPopoverOpen = open ?: !it.statusPopoverOpen,
                dashboardExpanded = false,
            )
        }
    }

    fun toggleDashboard(open: Boolean? = null) {
        touchActivity()
        _shell.update {
            it.copy(
                dashboardExpanded = open ?: !it.dashboardExpanded,
                statusPopoverOpen = false,
            )
        }
    }

    fun setHostSheetOpen(open: Boolean) {
        touchActivity()
        _shell.update { it.copy(hostSheetOpen = open) }
    }

    fun setJustTypeQuery(query: String) {
        touchActivity()
        _shell.update { it.copy(justTypeQuery = query) }
    }

    fun setActiveSmsThread(number: String?) {
        _shell.update { it.copy(activeSmsThreadNumber = number) }
        if (number != null) telephonyService.markAllSmsRead()
    }

    fun openSmsThread(number: String) {
        _shell.update { it.copy(activeSmsThreadNumber = number) }
        openCard(CardType.Messaging)
    }

    // --- Notifications ---

    fun pushNotification(
        title: String,
        body: String,
        kind: NotificationKind,
        actionCardType: CardType? = null,
    ) {
        val notif = WebOsNotification(
            id = UUID.randomUUID().toString(),
            title = title,
            body = body,
            timestampMs = System.currentTimeMillis(),
            kind = kind,
            actionCardType = actionCardType,
        )
        _shell.update { cur ->
            cur.copy(
                activeBanner = notif,
                notifications = (listOf(notif) + cur.notifications).take(20),
            )
        }
        bannerDismissJob?.cancel()
        bannerDismissJob = viewModelScope.launch {
            delay(3800L)
            _shell.update { cur ->
                if (cur.activeBanner?.id == notif.id) cur.copy(activeBanner = null) else cur
            }
        }
    }

    fun dismissNotification(id: String) {
        _shell.update { cur ->
            cur.copy(
                notifications = cur.notifications.filterNot { it.id == id },
                activeBanner = if (cur.activeBanner?.id == id) null else cur.activeBanner,
            )
        }
    }

    fun clearAllNotifications() {
        _shell.update { it.copy(notifications = emptyList(), activeBanner = null, dashboardExpanded = false) }
        telephonyService.markAllSmsRead()
    }

    fun openNotification(notif: WebOsNotification) {
        dismissNotification(notif.id)
        _shell.update { it.copy(dashboardExpanded = false) }
        notif.actionCardType?.let { openCard(it) }
    }

    // --- Custom HTML5/JS webOS Mini-Apps ---

    fun saveCustomWebApp(app: CustomWebOsApp) {
        _shell.update { cur ->
            val exists = cur.customApps.any { it.id == app.id }
            val updated = if (exists) {
                cur.customApps.map { if (it.id == app.id) app else it }
            } else {
                cur.customApps + app
            }
            cur.copy(
                customApps = updated,
                openCards = cur.openCards.map { card ->
                    if (card.type == CardType.CustomWebApp(app.id)) {
                        card.copy(title = app.title, accentHex = app.iconColorHex)
                    } else {
                        card
                    }
                },
            )
        }
        pushNotification(
            title = "App Installed",
            body = "${app.title} (${app.appId}) ready in Launcher",
            kind = NotificationKind.WEBAPP,
            actionCardType = CardType.CustomWebApp(app.id),
        )
        schedulePersist()
    }

    fun deleteCustomWebApp(appId: String) {
        _shell.update { cur ->
            val cardType = CardType.CustomWebApp(appId)
            val remainingCards = cur.openCards.filterNot { it.type == cardType }
            val focusedStillExists = remainingCards.any { it.id == cur.focusedCardId }
            cur.copy(
                customApps = cur.customApps.filterNot { it.id == appId },
                openCards = remainingCards,
                focusedCardId = if (focusedStillExists) cur.focusedCardId else null,
            )
        }
        schedulePersist()
    }

    fun handleWebAppLunaCall(uri: String, payload: String, senderAppId: String): String {
        val resp = bus.call(uri = uri, payloadJson = payload, sender = senderAppId)
        return resp.toString()
    }

    fun handleWebAppBanner(appTitle: String, message: String) {
        pushNotification(
            title = appTitle,
            body = message,
            kind = NotificationKind.WEBAPP,
        )
    }

    // --- Interactive Lumberjack / luna-send Terminal ---

    fun runTerminalCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return
        val profile = _shell.value.profile
        val output = mutableListOf<String>()
        output += "root@${profile.deviceCodename}:~# $cmd"

        when {
            cmd.equals("help", ignoreCase = true) -> {
                output += "Available commands:"
                output += "  luna-send [-n 1] luna://<service>/<method> '{json}'"
                output += "  ls-services          List registered Luna services"
                output += "  dmesg                Show recent kernel boot logs"
                output += "  uname -a             Print webOS kernel & device info"
                output += "  uptime               Show emulated power uptime"
                output += "  battery              Query com.palm.power/batteryStatus"
                output += "  radio                Query com.palm.wan/status"
                output += "  clear                Clear terminal scrollback"
            }
            cmd.equals("clear", ignoreCase = true) -> {
                _shell.update { it.copy(terminalOutputLines = listOf("Terminal cleared.")) }
                return
            }
            cmd.equals("ls-services", ignoreCase = true) -> {
                bus.registeredServices().forEach { output += "  luna://$it" }
            }
            cmd.equals("uname -a", ignoreCase = true) || cmd.equals("uname", ignoreCase = true) -> {
                output += "Linux ${profile.deviceCodename} ${profile.kernelRelease} armv7l GNU/Linux (${profile.displayName})"
            }
            cmd.equals("uptime", ignoreCase = true) -> {
                val up = powerState.value.uptimeSeconds
                output += "up ${up / 60}m ${up % 60}s, battery ${powerState.value.batteryPercentInt}%, power=${powerState.value.powerState.name}"
            }
            cmd.equals("dmesg", ignoreCase = true) -> {
                bootState.value.logs.takeLast(12).forEach { output += it.formatLine() }
            }
            cmd.equals("battery", ignoreCase = true) -> {
                output += bus.call("luna://com.palm.power/batteryStatus", "{}", "novaterm").toString(2)
            }
            cmd.equals("radio", ignoreCase = true) -> {
                output += bus.call("luna://com.palm.wan/status", "{}", "novaterm").toString(2)
            }
            cmd.startsWith("luna-send", ignoreCase = true) -> {
                val uriIdx = cmd.indexOf("luna://").takeIf { it >= 0 } ?: cmd.indexOf("palm://")
                if (uriIdx < 0) {
                    output += "Usage: luna-send luna://com.palm.power/batteryStatus '{}'"
                } else {
                    val rest = cmd.substring(uriIdx).trim()
                    val firstSpace = rest.indexOf(' ')
                    val uri = if (firstSpace < 0) rest else rest.substring(0, firstSpace)
                    val payloadRaw = if (firstSpace < 0) "{}" else rest.substring(firstSpace + 1).trim().trim('\'', '"')
                    val res = bus.call(uri, payloadRaw.ifBlank { "{}" }, "luna-send")
                    output += res.toString(2)
                }
            }
            else -> {
                output += "sh: $cmd: not found (type 'help')"
            }
        }

        _shell.update { cur ->
            cur.copy(terminalOutputLines = (cur.terminalOutputLines + output).takeLast(180))
        }
    }

    // --- Factory Reset (webOS Doctor Wipe) ---

    fun factoryResetWebOsDoctor() {
        viewModelScope.launch {
            persistence.clearAll()
            telephonyService.clearHistoryToDefaults()
            telephonyService.updateRadio { RadioState() }
            powerService.applyPersistedSettings(
                batteryLevel = 82f,
                chargeSource = ChargeSource.NONE,
                brightness = 0.85f,
                timeoutSec = 60,
                exhibitionEnabled = true,
            )
            _shell.update {
                it.copy(
                    profile = WebOsProfile.PALM_WEBOS_1_4_5,
                    customApps = CustomWebOsApp.defaultSampleApps(),
                    notifications = emptyList(),
                    activeBanner = null,
                    openCards = emptyList(),
                    focusedCardId = null,
                )
            }
            bootEngine.setViewMode(BootViewMode.SPLIT)
            bootProfile(WebOsProfile.PALM_WEBOS_1_4_5, recoveryMode = false, fastBoot = false)
        }
    }

    // --- Persistence ---

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(350L)
            val s = _shell.value
            val p = powerState.value
            val t = telephonyState.value
            persistence.saveSnapshot(
                PersistedEmulatorSnapshot(
                    profile = s.profile,
                    bootViewMode = bootState.value.viewMode,
                    batteryLevel = p.batteryLevel,
                    chargeSource = p.chargeSource,
                    screenBrightness = p.screenBrightness,
                    screenTimeoutSec = p.screenTimeoutSec,
                    exhibitionEnabled = p.exhibitionEnabled,
                    radio = t.radio,
                    callLogs = t.callLogs,
                    smsMessages = t.smsMessages,
                    customApps = s.customApps,
                )
            )
        }
    }

    private fun createCardForType(type: CardType): WebOsCard? = when (type) {
        CardType.Phone -> WebOsCard(
            id = "card_phone",
            title = "Phone",
            subtitle = "Dialer & Call Log",
            type = type,
            accentHex = 0xFF34C759,
        )
        CardType.Messaging -> WebOsCard(
            id = "card_messaging",
            title = "Messaging",
            subtitle = "Synergy SMS",
            type = type,
            accentHex = 0xFF4CA9DF,
        )
        CardType.Browser -> WebOsCard(
            id = "card_browser",
            title = _shell.value.profile.browserName,
            subtitle = "WebKit Browser",
            type = type,
            accentHex = 0xFF2EC4B6,
        )
        CardType.DevicePower -> WebOsCard(
            id = "card_device_power",
            title = "Device & Power",
            subtitle = "OS, Battery & Exhibition",
            type = type,
            accentHex = 0xFF8E9AAF,
        )
        CardType.Terminal -> WebOsCard(
            id = "card_terminal",
            title = "Lumberjack / Terminal",
            subtitle = "dmesg • ls-monitor • luna-send",
            type = type,
            accentHex = 0xFF38B000,
        )
        CardType.AppStudio -> WebOsCard(
            id = "card_app_studio",
            title = "Mojo / Enyo Studio",
            subtitle = "Custom HTML5 webOS Apps",
            type = type,
            accentHex = 0xFFFF9F1C,
        )
        is CardType.CustomWebApp -> {
            val app = _shell.value.customApps.firstOrNull { it.id == type.customAppId } ?: return null
            WebOsCard(
                id = "card_custom_${app.id}",
                title = app.title,
                subtitle = app.appId,
                type = type,
                accentHex = app.iconColorHex,
            )
        }
    }

    private fun registerSystemLunaEndpoints() {
        bus.registerService("com.palm.systemservice") { method, _ ->
            val p = _shell.value.profile
            when (method.lowercase().substringAfterLast('/')) {
                "osinfo", "deviceinfo", "getpreferences" -> JSONObject()
                    .put("returnValue", true)
                    .put("osName", p.displayName)
                    .put("version", p.versionNumber)
                    .put("deviceModel", p.deviceModel)
                    .put("codename", p.deviceCodename)
                    .put("kernel", p.kernelRelease)
                    .put("framework", p.frameworkName)
                    .put("supportsCardStacks", p.supportsCardStacks)
                else -> JSONObject()
                    .put("returnValue", false)
                    .put("errorText", "Unknown systemservice method: $method")
            }
        }
        bus.registerService("com.palm.applicationmanager") { method, params ->
            when (method.lowercase().substringAfterLast('/')) {
                "listapps" -> JSONObject()
                    .put("returnValue", true)
                    .put("openCardCount", _shell.value.openCards.size)
                    .put("customAppCount", _shell.value.customApps.size)
                "launch" -> {
                    val id = params.optString("id", "")
                    when {
                        id.contains("phone") -> openCard(CardType.Phone)
                        id.contains("messaging") -> openCard(CardType.Messaging)
                        id.contains("browser") -> openCard(CardType.Browser)
                        else -> _shell.value.customApps.firstOrNull { it.appId == id }
                            ?.let { openCard(CardType.CustomWebApp(it.id)) }
                    }
                    JSONObject().put("returnValue", true).put("launched", id)
                }
                else -> JSONObject().put("returnValue", false).put("errorText", "Unknown method: $method")
            }
        }
    }
}
