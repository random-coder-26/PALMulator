package com.randomware.palmwebosemulator.core.boot

import com.randomware.palmwebosemulator.core.bus.LunaServiceBus
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class BootStage(val label: String) {
    OFF("Powered Off"),
    BOOTLOADER("Bootloader"),
    KERNEL("Linux Kernel"),
    INIT("User-space Init"),
    LUNA_SYSMGR("LunaSysMgr"),
    READY("Running"),
    RECOVERY("Novacom / Recovery"),
    SHUTDOWN("Shutting Down"),
}

enum class BootLogLevel { INFO, KERNEL, DAEMON, WARN, ERROR, SUCCESS }

enum class BootViewMode(val label: String) {
    SPLASH("Splash"),
    VERBOSE("Verbose Console"),
    SPLIT("Split Overlay"),
}

data class BootLogEntry(
    val id: Long,
    val uptimeSec: Double,
    val stage: BootStage,
    val level: BootLogLevel,
    val tag: String,
    val message: String,
) {
    fun formatLine(): String {
        val ts = String.format(Locale.US, "[%8.3f]", uptimeSec)
        return "$ts $tag: $message"
    }
}

data class BootState(
    val stage: BootStage = BootStage.OFF,
    val progress: Float = 0f,
    val logs: List<BootLogEntry> = emptyList(),
    val isPaused: Boolean = false,
    val viewMode: BootViewMode = BootViewMode.SPLIT,
    val bootCount: Int = 0,
    val currentProfile: WebOsProfile = WebOsProfile.PALM_WEBOS_1_4_5,
)

class BootSequenceEngine(
    private val scope: CoroutineScope,
    private val bus: LunaServiceBus,
) {
    private val nextId = AtomicLong(1L)
    private var bootJob: Job? = null

    private val _state = MutableStateFlow(BootState())
    val state: StateFlow<BootState> = _state.asStateFlow()

    fun setViewMode(mode: BootViewMode) {
        _state.update { it.copy(viewMode = mode) }
    }

    fun togglePause() {
        _state.update { it.copy(isPaused = !it.isPaused) }
    }

    fun appendRuntimeLog(
        tag: String,
        message: String,
        level: BootLogLevel = BootLogLevel.INFO,
        uptimeSec: Double? = null,
    ) {
        val currentUptime = uptimeSec ?: ((_state.value.logs.lastOrNull()?.uptimeSec ?: 12.0) + 0.145)
        val entry = BootLogEntry(
            id = nextId.getAndIncrement(),
            uptimeSec = currentUptime,
            stage = _state.value.stage,
            level = level,
            tag = tag,
            message = message,
        )
        _state.update { s ->
            val updated = s.logs + entry
            s.copy(logs = if (updated.size > MAX_LOGS) updated.takeLast(MAX_LOGS) else updated)
        }
    }

    fun startBoot(
        profile: WebOsProfile,
        recoveryMode: Boolean = false,
        fastBoot: Boolean = false,
        onBootComplete: () -> Unit,
    ) {
        bootJob?.cancel()
        val steps = if (recoveryMode) buildRecoveryScript(profile) else buildBootScript(profile)
        _state.update {
            it.copy(
                stage = BootStage.BOOTLOADER,
                progress = 0.02f,
                logs = emptyList(),
                isPaused = false,
                bootCount = it.bootCount + 1,
                currentProfile = profile,
            )
        }

        bootJob = scope.launch {
            val total = steps.size.coerceAtLeast(1)
            steps.forEachIndexed { index, step ->
                while (_state.value.isPaused) {
                    delay(80L)
                }
                val entry = BootLogEntry(
                    id = nextId.getAndIncrement(),
                    uptimeSec = step.uptimeSec,
                    stage = step.stage,
                    level = step.level,
                    tag = step.tag,
                    message = step.message,
                )
                _state.update { cur ->
                    cur.copy(
                        stage = step.stage,
                        progress = (index + 1).toFloat() / total.toFloat(),
                        logs = cur.logs + entry,
                    )
                }
                if (step.stage == BootStage.INIT || step.stage == BootStage.LUNA_SYSMGR) {
                    bus.emitSignal(
                        sender = step.tag,
                        uri = "luna://com.palm.boot/${step.stage.name.lowercase()}",
                        payload = JSONObject()
                            .put("profile", profile.id)
                            .put("message", step.message)
                    )
                }
                val baseDelay = if (fastBoot) step.delayMs / 3 else step.delayMs
                delay(baseDelay.coerceAtLeast(25L))
            }

            if (!recoveryMode) {
                _state.update { it.copy(stage = BootStage.READY, progress = 1f) }
            }
            onBootComplete()
        }
    }

    fun startShutdown(
        profile: WebOsProfile,
        reason: String,
        onShutdownComplete: () -> Unit,
    ) {
        bootJob?.cancel()
        _state.update { it.copy(stage = BootStage.SHUTDOWN, isPaused = false) }
        val baseUptime = (_state.value.logs.lastOrNull()?.uptimeSec ?: 40.0) + 0.5
        val lines = listOf(
            ScriptLine(baseUptime + 0.1, BootStage.SHUTDOWN, BootLogLevel.WARN, "powerd", "Shutdown requested: $reason", 120L),
            ScriptLine(baseUptime + 0.3, BootStage.SHUTDOWN, BootLogLevel.DAEMON, "LunaSysMgr", "Flushing open card states and Synergy DB caches...", 130L),
            ScriptLine(baseUptime + 0.6, BootStage.SHUTDOWN, BootLogLevel.DAEMON, profile.modemDaemon, "Detaching baseband radio & releasing PDP context", 140L),
            ScriptLine(baseUptime + 0.9, BootStage.SHUTDOWN, BootLogLevel.DAEMON, "ls-hubd", "Stopping public and private Luna Service Bus hubs", 120L),
            ScriptLine(baseUptime + 1.2, BootStage.SHUTDOWN, BootLogLevel.KERNEL, "kernel", "ext3-fs: remounted /dev/mapper/store-root read-only", 130L),
            ScriptLine(baseUptime + 1.5, BootStage.SHUTDOWN, BootLogLevel.KERNEL, "kernel", "Power down PMIC rail. System halted.", 180L),
        )
        bootJob = scope.launch {
            lines.forEach { step ->
                val entry = BootLogEntry(
                    id = nextId.getAndIncrement(),
                    uptimeSec = step.uptimeSec,
                    stage = step.stage,
                    level = step.level,
                    tag = step.tag,
                    message = step.message,
                )
                _state.update { cur -> cur.copy(logs = cur.logs + entry) }
                delay(step.delayMs)
            }
            _state.update { it.copy(stage = BootStage.OFF, progress = 0f) }
            onShutdownComplete()
        }
    }

    private data class ScriptLine(
        val uptimeSec: Double,
        val stage: BootStage,
        val level: BootLogLevel,
        val tag: String,
        val message: String,
        val delayMs: Long = 105L,
    )

    private fun buildRecoveryScript(profile: WebOsProfile): List<ScriptLine> = listOf(
        ScriptLine(0.000, BootStage.BOOTLOADER, BootLogLevel.INFO, profile.bootloaderName, "${profile.bootloaderName} initializing (${profile.deviceCodename})...", 120L),
        ScriptLine(0.180, BootStage.BOOTLOADER, BootLogLevel.WARN, profile.bootloaderName, "Volume-Up + Power chord detected -> Entering USB Recovery Mode", 150L),
        ScriptLine(0.410, BootStage.RECOVERY, BootLogLevel.INFO, "novacomd", "USB Gadget composite driver active (VID 0x0830 PID 0x8002)", 150L),
        ScriptLine(0.680, BootStage.RECOVERY, BootLogLevel.SUCCESS, "novacomd", "Ready for webOS Doctor / novaterm host connection on usb0", 140L),
    )

    private fun buildBootScript(profile: WebOsProfile): List<ScriptLine> {
        val list = mutableListOf<ScriptLine>()
        // Stage 1: Bootloader
        list += ScriptLine(0.000, BootStage.BOOTLOADER, BootLogLevel.INFO, profile.bootloaderName, "${profile.bootloaderName} (${profile.vendor}) starting on ${profile.deviceModel} [${profile.deviceCodename}]", 110L)
        list += ScriptLine(0.095, BootStage.BOOTLOADER, BootLogLevel.INFO, profile.bootloaderName, "CPU: ${profile.socInfo} | DRAM: ${profile.ramMb} MiB", 95L)
        list += ScriptLine(0.190, BootStage.BOOTLOADER, BootLogLevel.INFO, profile.bootloaderName, "Loading uImage (${profile.kernelRelease}) from /boot...", 120L)
        list += ScriptLine(0.320, BootStage.BOOTLOADER, BootLogLevel.INFO, profile.bootloaderName, "Kernel cmdline: root=/dev/mapper/store-root console=ttyS2,115200n8 fbcon=rotate:0", 100L)
        list += ScriptLine(0.440, BootStage.BOOTLOADER, BootLogLevel.SUCCESS, profile.bootloaderName, "Uncompressing Linux... done, booting the kernel.", 130L)

        // Stage 2: Kernel dmesg
        list += ScriptLine(0.510, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "Linux version ${profile.kernelRelease} (${profile.buildNumber})", 95L)
        list += ScriptLine(0.740, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "Memory: ${profile.ramMb}MB available, L2 cache enabled, NEON FPU ready", 85L)
        list += ScriptLine(1.020, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "pmic_battery: gas gauge calibrated, thermistor online", 90L)
        list += ScriptLine(1.280, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "touchstone_charger: inductive coil driver registered (/sys/class/power_supply/touchstone)", 95L)
        list += ScriptLine(1.560, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "cy8ctma300: capacitive touchscreen + gesture area digitizer initialized", 90L)
        list += ScriptLine(1.890, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "leds-lp8501: gesture center notification LED bound (pulse engine ready)", 85L)
        list += ScriptLine(2.240, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "modem_tty: baseband UART link up -> exposing /dev/modemuart0", 100L)
        list += ScriptLine(2.610, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "LVM2: activated logical volumes [store-root, store-var, store-media]", 100L)
        list += ScriptLine(2.940, BootStage.KERNEL, BootLogLevel.KERNEL, "kernel", "VFS: Mounted root (ext3 filesystem) on device 254:0", 90L)

        // Stage 3: User-space init & services
        list += ScriptLine(3.310, BootStage.INIT, BootLogLevel.DAEMON, profile.initSystem, "Starting system bus & core webOS daemons...", 110L)
        list += ScriptLine(3.680, BootStage.INIT, BootLogLevel.DAEMON, "ls-hubd", "Luna Service Bus v2 started (public + private socket hubs)", 110L)
        if (profile == WebOsProfile.HP_WEBOS_3_0_5 || profile == WebOsProfile.OPEN_WEBOS_1_0) {
            list += ScriptLine(4.020, BootStage.INIT, BootLogLevel.DAEMON, "nyx-lib", "Hardware abstraction modules loaded: battery, charger, display, led", 105L)
        }
        list += ScriptLine(4.390, BootStage.INIT, BootLogLevel.DAEMON, "powerd", "Registered luna://com.palm.power — sleep policy & thermal governor active", 110L)
        list += ScriptLine(4.820, BootStage.INIT, BootLogLevel.DAEMON, profile.modemDaemon, "Registered luna://com.palm.telephony & luna://com.palm.wan (carrier=${profile.defaultCarrier})", 125L)
        list += ScriptLine(5.210, BootStage.INIT, BootLogLevel.DAEMON, "messaging", "Registered luna://com.palm.messaging — Synergy SMS store mounted", 105L)
        list += ScriptLine(5.580, BootStage.INIT, BootLogLevel.DAEMON, "db8", "Mojodb / db8 storage service ready (persisted user state loaded)", 100L)

        // Stage 4: LunaSysMgr
        list += ScriptLine(6.050, BootStage.LUNA_SYSMGR, BootLogLevel.DAEMON, "LunaSysMgr", "Initializing ${profile.frameworkName} compositor & WebKit bridge", 130L)
        val stackNote = if (profile.supportsCardStacks) "Card Stacks + Just Type enabled" else "Classic single-card deck enabled"
        list += ScriptLine(6.480, BootStage.LUNA_SYSMGR, BootLogLevel.DAEMON, "LunaSysMgr", "Card window manager started ($stackNote)", 120L)
        list += ScriptLine(6.920, BootStage.LUNA_SYSMGR, BootLogLevel.SUCCESS, "LunaSysMgr", "${profile.displayName} desktop ready.", 150L)

        return list
    }

    companion object {
        private const val MAX_LOGS = 500
    }
}
