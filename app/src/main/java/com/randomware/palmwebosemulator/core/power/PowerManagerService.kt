package com.randomware.palmwebosemulator.core.power

import com.randomware.palmwebosemulator.core.bus.LunaServiceBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.roundToInt

enum class PowerState(val label: String) {
    OFF("Powered Off"),
    BOOTING("Booting"),
    ACTIVE("Active"),
    DIMMED("Dimmed"),
    SUSPENDED("Suspended"),
    SHUTTING_DOWN("Shutting Down"),
    RECOVERY("Recovery"),
}

enum class ChargeSource(val label: String, val chargeRatePerSec: Double, val currentMa: Int) {
    NONE("Battery", 0.0, 0),
    USB("USB (500mA)", 0.28, 500),
    AC("AC Wall (1A)", 0.65, 1000),
    TOUCHSTONE("Touchstone Dock", 0.55, 850),
}

data class PowerUiState(
    val powerState: PowerState = PowerState.BOOTING,
    val batteryLevel: Float = 82f,
    val voltageMv: Int = 4080,
    val temperatureC: Float = 31.2f,
    val chargeSource: ChargeSource = ChargeSource.NONE,
    val screenBrightness: Float = 0.85f,
    val screenTimeoutSec: Int = 60,
    val exhibitionEnabled: Boolean = true,
    val isInExhibitionMode: Boolean = false,
    val drainMultiplier: Int = 1,
    val uptimeSeconds: Long = 0L,
    val idleSeconds: Int = 0,
    val powerMenuVisible: Boolean = false,
    val estimatedDrainMa: Int = 180,
    val lastLowBatteryWarning: Int = 100,
) {
    val batteryPercentInt: Int get() = batteryLevel.roundToInt().coerceIn(0, 100)
    val isCharging: Boolean get() = chargeSource != ChargeSource.NONE && batteryPercentInt < 100
}

class PowerManagerService(
    private val scope: CoroutineScope,
    private val bus: LunaServiceBus,
    private val onLowBatteryAlert: (Int) -> Unit,
    private val onCriticalShutdown: () -> Unit,
    private val onPowerLog: (String) -> Unit,
    private val onRequestReboot: () -> Unit,
    private val onRequestShutdown: () -> Unit,
    private val isActiveCallOrData: () -> Pair<Boolean, Boolean>,
) {
    private val _state = MutableStateFlow(PowerUiState())
    val state: StateFlow<PowerUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null

    init {
        registerLunaEndpoints()
    }

    fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                delay(1000L)
                tickOneSecond()
            }
        }
    }

    fun applyPersistedSettings(
        batteryLevel: Float,
        chargeSource: ChargeSource,
        brightness: Float,
        timeoutSec: Int,
        exhibitionEnabled: Boolean,
    ) {
        _state.update {
            it.copy(
                batteryLevel = batteryLevel.coerceIn(5f, 100f),
                chargeSource = chargeSource,
                screenBrightness = brightness.coerceIn(0.15f, 1f),
                screenTimeoutSec = timeoutSec.coerceIn(15, 300),
                exhibitionEnabled = exhibitionEnabled,
            )
        }
    }

    fun setPowerState(newState: PowerState) {
        _state.update {
            it.copy(
                powerState = newState,
                idleSeconds = 0,
                powerMenuVisible = false,
                isInExhibitionMode = if (newState == PowerState.ACTIVE && it.chargeSource == ChargeSource.TOUCHSTONE && it.exhibitionEnabled) {
                    true
                } else if (newState != PowerState.ACTIVE) {
                    false
                } else {
                    it.isInExhibitionMode
                },
            )
        }
        emitPowerSignal("stateChanged", JSONObject().put("state", newState.name))
    }

    fun recordUserActivity() {
        _state.update { cur ->
            val nextPower = if (cur.powerState == PowerState.DIMMED) PowerState.ACTIVE else cur.powerState
            cur.copy(powerState = nextPower, idleSeconds = 0)
        }
    }

    fun wakeDevice(exitExhibition: Boolean = false) {
        val cur = _state.value
        if (cur.powerState == PowerState.SUSPENDED || cur.powerState == PowerState.DIMMED) {
            _state.update {
                it.copy(
                    powerState = PowerState.ACTIVE,
                    idleSeconds = 0,
                    isInExhibitionMode = if (exitExhibition) false else it.isInExhibitionMode,
                )
            }
            onPowerLog("Display resumed from ${cur.powerState.label}")
            emitPowerSignal("displayOn", JSONObject().put("reason", "user_or_event"))
        } else if (exitExhibition && cur.isInExhibitionMode) {
            _state.update { it.copy(isInExhibitionMode = false, idleSeconds = 0) }
        }
    }

    fun suspendDevice() {
        val cur = _state.value
        if (cur.powerState == PowerState.ACTIVE || cur.powerState == PowerState.DIMMED) {
            _state.update {
                it.copy(
                    powerState = PowerState.SUSPENDED,
                    isInExhibitionMode = false,
                    powerMenuVisible = false,
                )
            }
            onPowerLog("Entering low-power suspend (CPU idle, radio wake lock armed)")
            emitPowerSignal("displayOff", JSONObject().put("reason", "suspend"))
        }
    }

    fun onPowerButtonShortPress() {
        when (_state.value.powerState) {
            PowerState.ACTIVE, PowerState.DIMMED -> suspendDevice()
            PowerState.SUSPENDED -> wakeDevice()
            PowerState.OFF -> onRequestReboot()
            else -> Unit
        }
    }

    fun setPowerMenuVisible(visible: Boolean) {
        if (_state.value.powerState == PowerState.ACTIVE || _state.value.powerState == PowerState.DIMMED) {
            _state.update { it.copy(powerMenuVisible = visible, idleSeconds = 0) }
        }
    }

    fun setBatteryLevel(percent: Float) {
        val clamped = percent.coerceIn(0f, 100f)
        _state.update {
            it.copy(
                batteryLevel = clamped,
                voltageMv = computeVoltageMv(clamped, it.chargeSource != ChargeSource.NONE),
                lastLowBatteryWarning = if (clamped > 22f) 100 else it.lastLowBatteryWarning,
            )
        }
        emitPowerSignal("batteryStatus", batteryJson())
        checkBatteryThresholds()
    }

    fun setChargeSource(source: ChargeSource, profileSupportsExhibition: Boolean) {
        val previous = _state.value.chargeSource
        _state.update { cur ->
            val enterExhibition = source == ChargeSource.TOUCHSTONE &&
                cur.exhibitionEnabled &&
                profileSupportsExhibition &&
                (cur.powerState == PowerState.ACTIVE || cur.powerState == PowerState.DIMMED || cur.powerState == PowerState.SUSPENDED)
            cur.copy(
                chargeSource = source,
                powerState = if (enterExhibition) PowerState.ACTIVE else cur.powerState,
                isInExhibitionMode = if (source == ChargeSource.TOUCHSTONE) enterExhibition else false,
                idleSeconds = 0,
            )
        }
        if (previous != source) {
            onPowerLog(
                when (source) {
                    ChargeSource.NONE -> "Charger disconnected — running on Li-Ion battery"
                    ChargeSource.TOUCHSTONE -> "Touchstone inductive coil coupled (850mA) — Exhibition Ready"
                    else -> "Charger attached: ${source.label}"
                }
            )
            emitPowerSignal(
                "chargerStatus",
                JSONObject()
                    .put("type", source.name.lowercase())
                    .put("connected", source != ChargeSource.NONE)
                    .put("currentMa", source.currentMa),
            )
        }
    }

    fun setScreenBrightness(value: Float) {
        _state.update { it.copy(screenBrightness = value.coerceIn(0.15f, 1f), idleSeconds = 0) }
    }

    fun setScreenTimeoutSec(seconds: Int) {
        _state.update { it.copy(screenTimeoutSec = seconds.coerceIn(15, 300), idleSeconds = 0) }
    }

    fun setExhibitionEnabled(enabled: Boolean) {
        _state.update {
            it.copy(
                exhibitionEnabled = enabled,
                isInExhibitionMode = if (!enabled) false else it.isInExhibitionMode,
            )
        }
    }

    fun setExhibitionModeActive(active: Boolean) {
        _state.update {
            it.copy(
                isInExhibitionMode = active,
                powerState = if (active) PowerState.ACTIVE else it.powerState,
                idleSeconds = 0,
            )
        }
    }

    fun setDrainMultiplier(multiplier: Int) {
        _state.update { it.copy(drainMultiplier = multiplier.coerceIn(1, 30)) }
    }

    fun tickOneSecond() {
        val cur = _state.value
        if (cur.powerState == PowerState.OFF || cur.powerState == PowerState.SHUTTING_DOWN) {
            return
        }

        val (hasActiveCall, hasMobileData) = isActiveCallOrData()
        val baseDrainMa = when (cur.powerState) {
            PowerState.SUSPENDED -> 18
            PowerState.DIMMED -> 95
            PowerState.BOOTING -> 340
            PowerState.RECOVERY -> 220
            else -> (135 + (cur.screenBrightness * 140).roundToInt())
        } + (if (hasActiveCall) 210 else 0) + (if (hasMobileData) 55 else 0)

        val deltaPercent = if (cur.chargeSource != ChargeSource.NONE) {
            (cur.chargeSource.chargeRatePerSec - (baseDrainMa / 2800.0)).coerceAtLeast(0.08) * cur.drainMultiplier
        } else {
            -(baseDrainMa / 2400.0) * cur.drainMultiplier
        }

        val nextBattery = (cur.batteryLevel + deltaPercent.toFloat()).coerceIn(0f, 100f)
        val nextVoltage = computeVoltageMv(nextBattery, cur.chargeSource != ChargeSource.NONE)
        val targetTemp = when {
            cur.chargeSource == ChargeSource.TOUCHSTONE -> 36.8f
            cur.chargeSource != ChargeSource.NONE -> 34.5f
            hasActiveCall -> 35.2f
            cur.powerState == PowerState.SUSPENDED -> 27.4f
            else -> 31.0f
        }
        val nextTemp = cur.temperatureC + (targetTemp - cur.temperatureC) * 0.15f

        val nextIdle = if (cur.powerState == PowerState.ACTIVE || cur.powerState == PowerState.DIMMED) {
            if (cur.isInExhibitionMode || hasActiveCall) 0 else cur.idleSeconds + 1
        } else {
            cur.idleSeconds
        }

        val nextPowerState = when {
            cur.powerState == PowerState.ACTIVE && nextIdle >= (cur.screenTimeoutSec - 8).coerceAtLeast(8) ->
                PowerState.DIMMED
            cur.powerState == PowerState.DIMMED && nextIdle >= cur.screenTimeoutSec -> {
                onPowerLog("Screen inactivity timeout (${cur.screenTimeoutSec}s) -> Suspending display")
                PowerState.SUSPENDED
            }
            else -> cur.powerState
        }

        _state.update {
            it.copy(
                powerState = nextPowerState,
                batteryLevel = nextBattery,
                voltageMv = nextVoltage,
                temperatureC = nextTemp,
                uptimeSeconds = it.uptimeSeconds + 1L,
                idleSeconds = nextIdle,
                estimatedDrainMa = baseDrainMa,
            )
        }

        checkBatteryThresholds()
    }

    private fun checkBatteryThresholds() {
        val cur = _state.value
        if (cur.chargeSource != ChargeSource.NONE) return
        if (cur.powerState == PowerState.OFF || cur.powerState == PowerState.SHUTTING_DOWN) return

        val pct = cur.batteryPercentInt
        when {
            pct <= 2 -> {
                onPowerLog("CRITICAL BATTERY ($pct% / ${cur.voltageMv}mV) — initiating emergency shutdown")
                onCriticalShutdown()
            }
            pct <= 5 && cur.lastLowBatteryWarning > 5 -> {
                _state.update { it.copy(lastLowBatteryWarning = 5) }
                onLowBatteryAlert(5)
            }
            pct <= 10 && cur.lastLowBatteryWarning > 10 -> {
                _state.update { it.copy(lastLowBatteryWarning = 10) }
                onLowBatteryAlert(10)
            }
            pct <= 20 && cur.lastLowBatteryWarning > 20 -> {
                _state.update { it.copy(lastLowBatteryWarning = 20) }
                onLowBatteryAlert(20)
            }
        }
    }

    private fun computeVoltageMv(percent: Float, charging: Boolean): Int {
        val base = 3420 + (percent * 7.6f).roundToInt()
        return if (charging) (base + 115).coerceAtMost(4280) else base.coerceAtMost(4200)
    }

    fun batteryJson(): JSONObject {
        val s = _state.value
        return JSONObject()
            .put("returnValue", true)
            .put("percent", s.batteryPercentInt)
            .put("voltageMv", s.voltageMv)
            .put("temperatureC", String.format(java.util.Locale.US, "%.1f", s.temperatureC))
            .put("charging", s.isCharging)
            .put("chargerType", s.chargeSource.name.lowercase())
            .put("drainMa", s.estimatedDrainMa)
            .put("powerState", s.powerState.name)
            .put("exhibitionMode", s.isInExhibitionMode)
            .put("uptimeSeconds", s.uptimeSeconds)
    }

    private fun emitPowerSignal(method: String, payload: JSONObject) {
        bus.emitSignal("powerd", "luna://com.palm.power/$method", payload)
    }

    private fun registerLunaEndpoints() {
        bus.registerService("com.palm.power") { method, params ->
            when (method.lowercase().substringAfterLast('/')) {
                "batterystatus", "status" -> batteryJson()
                "chargerstatus" -> JSONObject()
                    .put("returnValue", true)
                    .put("connected", _state.value.chargeSource != ChargeSource.NONE)
                    .put("type", _state.value.chargeSource.name.lowercase())
                    .put("currentMa", _state.value.chargeSource.currentMa)
                "setbrightness" -> {
                    val b = params.optDouble("brightness", 0.8).toFloat()
                    setScreenBrightness(b)
                    JSONObject().put("returnValue", true).put("brightness", _state.value.screenBrightness)
                }
                "sleep", "suspend" -> {
                    suspendDevice()
                    JSONObject().put("returnValue", true).put("state", "SUSPENDED")
                }
                "wake", "activitystart" -> {
                    wakeDevice()
                    JSONObject().put("returnValue", true).put("state", _state.value.powerState.name)
                }
                "reboot", "machinereboot" -> {
                    onRequestReboot()
                    JSONObject().put("returnValue", true).put("action", "rebooting")
                }
                "shutdown", "machineoff" -> {
                    onRequestShutdown()
                    JSONObject().put("returnValue", true).put("action", "shutting_down")
                }
                else -> JSONObject()
                    .put("returnValue", false)
                    .put("errorText", "Unknown com.palm.power method: $method")
            }
        }
    }
}
