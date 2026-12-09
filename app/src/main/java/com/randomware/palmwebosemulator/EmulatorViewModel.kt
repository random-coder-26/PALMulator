package com.randomware.palmwebosemulator

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.randomware.palmwebosemulator.core.modem.ModemUiState
import com.randomware.palmwebosemulator.core.modem.VirtualGsmModemServer
import com.randomware.palmwebosemulator.core.vm.FramebufferInfo
import com.randomware.palmwebosemulator.core.vm.HypervisorStatus
import com.randomware.palmwebosemulator.core.vm.IpkPackagerAndInstaller
import com.randomware.palmwebosemulator.core.vm.PersistedVmState
import com.randomware.palmwebosemulator.core.vm.QemuProcessManager
import com.randomware.palmwebosemulator.core.vm.QmpClient
import com.randomware.palmwebosemulator.core.vm.QmpEventLog
import com.randomware.palmwebosemulator.core.vm.RfbFramebufferClient
import com.randomware.palmwebosemulator.core.vm.SerialConsoleClient
import com.randomware.palmwebosemulator.core.vm.SerialLogLine
import com.randomware.palmwebosemulator.core.vm.VmArchitecture
import com.randomware.palmwebosemulator.core.vm.VmImageRepository
import com.randomware.palmwebosemulator.core.vm.VmInstanceConfig
import com.randomware.palmwebosemulator.core.vm.VmRunState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class VmChargeSource(val label: String, val ratePerSec: Float) {
    NONE("Battery", -0.025f),
    USB("USB (500mA)", 0.12f),
    AC("AC Wall", 0.30f),
    TOUCHSTONE("Touchstone", 0.24f);

    companion object {
        fun fromName(name: String?): VmChargeSource =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

enum class ImportSlot { DISK, KERNEL, INITRD, DTB, IPK }

data class VmPowerState(
    val batteryPercent: Float = 84f,
    val chargeSource: VmChargeSource = VmChargeSource.NONE,
    val isVcpuSuspended: Boolean = false,
    val powerDialogVisible: Boolean = false,
    val lastSnapshotResult: String = "",
) {
    val batteryInt: Int get() = batteryPercent.toInt().coerceIn(0, 100)
}

data class HostUiState(
    val assetsReady: Boolean = false,
    val i386BinaryReady: Boolean = false,
    val armBinaryReady: Boolean = false,
    val profiles: List<VmInstanceConfig> = VmInstanceConfig.defaultProfiles(),
    val selectedProfileId: String = "vm_demo_micro",
    val inVmViewport: Boolean = false,
    val serialDrawerOpen: Boolean = false,
    val hostSheetOpen: Boolean = false,
    val keyboardBarOpen: Boolean = false,
    val importStatusMessage: String? = null,
    val bannerMessage: String? = null,
    val power: VmPowerState = VmPowerState(),
) {
    val selectedProfile: VmInstanceConfig
        get() = profiles.firstOrNull { it.id == selectedProfileId } ?: profiles.first()
}

class EmulatorViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = VmImageRepository(application.applicationContext)

    private val _ui = MutableStateFlow(HostUiState())
    val ui: StateFlow<HostUiState> = _ui.asStateFlow()

    private var frameListener: ((Bitmap) -> Unit)? = null
    private var persistJob: Job? = null
    private var bannerJob: Job? = null

    val serialClient: SerialConsoleClient = SerialConsoleClient(viewModelScope)

    val qmpClient: QmpClient = QmpClient(viewModelScope) { event, _ ->
        serialClient.appendHostNote("QMP event: $event")
        when (event) {
            "STOP" -> {
                qemuManager.updateRunState(VmRunState.SUSPENDED)
                _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = true)) }
            }
            "RESUME" -> {
                qemuManager.updateRunState(VmRunState.RUNNING)
                _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = false)) }
            }
            "SHUTDOWN", "POWERDOWN" -> {
                showBanner("Guest VM powered down cleanly ($event)")
            }
        }
    }

    val rfbClient: RfbFramebufferClient = RfbFramebufferClient(
        scope = viewModelScope,
        onFrameReady = { bmp -> frameListener?.invoke(bmp) },
        onStatusLog = { msg -> serialClient.appendHostNote(msg) },
    )

    val modemServer: VirtualGsmModemServer = VirtualGsmModemServer(
        scope = viewModelScope,
        onWakeGuestForEvent = {
            if (_ui.value.power.isVcpuSuspended) {
                resumeVcpuFromSuspend()
            }
        },
        onStateChangedForPersist = { schedulePersist() },
    )

    val qemuManager: QemuProcessManager = QemuProcessManager(
        context = application.applicationContext,
        scope = viewModelScope,
        onHypervisorLog = { msg -> serialClient.appendHostNote(msg) },
        onProcessExited = { code ->
            rfbClient.disconnect()
            qmpClient.disconnect()
            serialClient.disconnect()
            _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = false)) }
            showBanner(if (code == 0) "VM halted cleanly" else "VM exited (code $code)")
        },
    )

    val hypervisorStatus: StateFlow<HypervisorStatus> = qemuManager.status
    val framebufferInfo: StateFlow<FramebufferInfo> = rfbClient.info
    val serialLines: StateFlow<List<SerialLogLine>> = serialClient.lines
    val serialConnected: StateFlow<Boolean> = serialClient.connected
    val qmpConnected: StateFlow<Boolean> = qmpClient.connected
    val qmpEvents: StateFlow<List<QmpEventLog>> = qmpClient.events
    val modemState: StateFlow<ModemUiState> = modemServer.state

    init {
        viewModelScope.launch {
            val extracted = repo.ensureBundledAssetsExtracted()
            val persisted = repo.loadState()
            val i386Ok = qemuManager.verifyQemuBinary(VmArchitecture.I386) != null
            val armOk = qemuManager.verifyQemuBinary(VmArchitecture.ARM) != null

            modemServer.loadPersistedState(
                carrierName = persisted.carrierName,
                signalBars = persisted.signalBars,
                rat = persisted.rat,
                mobileDataEnabled = persisted.mobileDataEnabled,
                airplaneMode = persisted.airplaneMode,
                roaming = persisted.roaming,
                calls = persisted.callHistory,
                sms = persisted.smsHistory,
            )
            modemServer.start()

            _ui.update {
                it.copy(
                    assetsReady = extracted,
                    i386BinaryReady = i386Ok,
                    armBinaryReady = armOk,
                    profiles = persisted.profiles,
                    selectedProfileId = persisted.selectedProfileId,
                    power = it.power.copy(
                        batteryPercent = persisted.batteryPercent,
                        chargeSource = VmChargeSource.fromName(persisted.chargeSourceName),
                    ),
                )
            }

            startBatteryTicker()
        }
    }

    fun setFrameListener(listener: ((Bitmap) -> Unit)?) {
        frameListener = listener
        if (listener != null) {
            rfbClient.getCurrentBitmapSnapshot()?.let { listener(it) }
        }
    }

    // --- VM Lifecycle ---

    fun selectProfile(id: String) {
        _ui.update { it.copy(selectedProfileId = id) }
        schedulePersist()
    }

    fun updateProfile(updated: VmInstanceConfig) {
        _ui.update { cur ->
            cur.copy(profiles = cur.profiles.map { if (it.id == updated.id) updated else it })
        }
        schedulePersist()
    }

    fun bootVm(config: VmInstanceConfig = _ui.value.selectedProfile) {
        if (!config.isBootable) {
            showBanner("Import a .vmdk / .ova / .qcow2 disk or kernel first for ${config.name}")
            return
        }

        viewModelScope.launch {
            serialClient.clear()
            serialClient.appendHostNote("Preparing ${config.name} (${config.target.arch.label})...")
            _ui.update {
                it.copy(
                    selectedProfileId = config.id,
                    inVmViewport = true,
                    serialDrawerOpen = config.target == com.randomware.palmwebosemulator.core.vm.WebOsTarget.DEMO_MICRO_VM,
                    power = it.power.copy(isVcpuSuspended = false, powerDialogVisible = false),
                )
            }

            // Ensure QCOW2 Copy-on-Write overlay exists if a backing disk is attached (for persistent writes & savevm)
            var launchConfig = config
            if (!config.diskPath.isNullOrBlank() && config.overlayPath.isNullOrBlank()) {
                val overlay = repo.createQcow2Overlay(config.id, config.diskPath, qemuManager.nativeLibraryDir())
                if (overlay != null) {
                    launchConfig = config.copy(overlayPath = overlay)
                    updateProfile(launchConfig)
                    serialClient.appendHostNote("Created QCOW2 CoW overlay: ${File(overlay).name}")
                }
            }

            val modemPort = modemServer.state.value.serverPort.takeIf { it > 0 } ?: modemServer.start()
            val ports = qemuManager.startVm(
                config = launchConfig,
                biosDir = repo.biosDir,
                demoKernelFile = repo.demoKernelFile,
                demoInitrdFile = repo.demoInitrdFile,
                modemPort = modemPort,
            ) ?: return@launch

            qemuManager.updateRunState(VmRunState.RUNNING)
            qmpClient.connect(port = ports.qmpPort)
            serialClient.connect(port = ports.serialPort)
            rfbClient.connect(port = ports.vncPort)

            // Sync initial WAN NIC link state after QMP connects
            launch {
                delay(1200L)
                syncWanLinkToQmp()
            }
        }
    }

    fun stopVmHard() {
        viewModelScope.launch {
            qmpClient.quitVm()
            delay(250L)
            rfbClient.disconnect()
            qmpClient.disconnect()
            serialClient.disconnect()
            qemuManager.stopVm()
            _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = false, powerDialogVisible = false)) }
        }
    }

    fun exitToVmManager() {
        _ui.update { it.copy(inVmViewport = false, serialDrawerOpen = false, hostSheetOpen = false) }
    }

    fun enterVmViewport(profileId: String? = null) {
        _ui.update { cur ->
            cur.copy(
                selectedProfileId = profileId ?: cur.selectedProfileId,
                inVmViewport = true,
            )
        }
    }

    // --- Real Hardware Power & QMP Control ---

    fun toggleVcpuSuspend() {
        viewModelScope.launch {
            if (_ui.value.power.isVcpuSuspended) {
                resumeVcpuFromSuspend()
            } else {
                val ok = qmpClient.stopVcpu()
                if (ok) {
                    _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = true)) }
                    showBanner("VM Suspended (vCPU frozen via QMP)")
                }
            }
        }
    }

    fun resumeVcpuFromSuspend() {
        viewModelScope.launch {
            val ok = qmpClient.contVcpu()
            if (ok) {
                _ui.update { it.copy(power = it.power.copy(isVcpuSuspended = false)) }
                showBanner("VM Resumed")
            }
        }
    }

    fun sendAcpiPowerButton() {
        viewModelScope.launch {
            val ok = qmpClient.systemPowerdown()
            showBanner(if (ok) "Sent ACPI Power Button (system_powerdown)" else "QMP not connected")
            _ui.update { it.copy(power = it.power.copy(powerDialogVisible = false)) }
        }
    }

    fun sendHardwareReset() {
        viewModelScope.launch {
            val ok = qmpClient.systemReset()
            showBanner(if (ok) "VM Hardware Reset sent" else "QMP not connected")
            _ui.update { it.copy(power = it.power.copy(powerDialogVisible = false)) }
        }
    }

    fun saveVmSnapshot(tag: String = "palmulator_state") {
        viewModelScope.launch {
            val res = qmpClient.saveSnapshot(tag)
            val msg = if (res.isBlank()) "Saved VM snapshot '$tag'" else "savevm: $res"
            _ui.update { it.copy(power = it.power.copy(lastSnapshotResult = msg)) }
            showBanner(msg)
        }
    }

    fun loadVmSnapshot(tag: String = "palmulator_state") {
        viewModelScope.launch {
            val res = qmpClient.loadSnapshot(tag)
            val msg = if (res.isBlank()) "Restored VM snapshot '$tag'" else "loadvm: $res"
            _ui.update { it.copy(power = it.power.copy(lastSnapshotResult = msg)) }
            showBanner(msg)
        }
    }

    fun setBatteryPercent(percent: Float) {
        _ui.update { it.copy(power = it.power.copy(batteryPercent = percent.coerceIn(1f, 100f))) }
        pushGuestPowerBridgeCommand()
        schedulePersist()
    }

    fun setChargeSource(source: VmChargeSource) {
        _ui.update { it.copy(power = it.power.copy(chargeSource = source)) }
        pushGuestPowerBridgeCommand()
        schedulePersist()
        showBanner(
            if (source == VmChargeSource.TOUCHSTONE) "Touchstone Dock attached (inductive charging)"
            else "Power source: ${source.label}"
        )
    }

    fun setPowerDialogVisible(visible: Boolean) {
        _ui.update { it.copy(power = it.power.copy(powerDialogVisible = visible)) }
    }

    /**
     * Bridges battery/charger/Touchstone state into a running webOS guest if luna-send is available.
     */
    private fun pushGuestPowerBridgeCommand() {
        if (!serialConnected.value) return
        val p = _ui.value.power
        val chargerType = p.chargeSource.name.lowercase(Locale.US)
        serialClient.appendHostNote("Power state updated: ${p.batteryInt}% ($chargerType)")
    }

    // --- Real Baseband & WAN Controls ---

    fun updateRadio(transform: (ModemUiState) -> ModemUiState) {
        modemServer.updateRadio(transform)
        viewModelScope.launch { syncWanLinkToQmp() }
    }

    private suspend fun syncWanLinkToQmp() {
        if (!qmpConnected.value) return
        val linkUp = modemServer.state.value.hasMobileData
        qmpClient.setNicLink("wan0_nic", linkUp)
        serialClient.appendHostNote("QMP NIC wan0_nic link=${if (linkUp) "UP (${modemServer.state.value.rat.label})" else "DOWN"}")
    }

    fun injectIncomingCall(number: String, callerName: String) {
        modemServer.injectIncomingCall(number, callerName)
        showBanner("Baseband RING injected from $number -> /dev/ttyS1")
    }

    fun injectIncomingSms(number: String, body: String) {
        modemServer.injectIncomingSms(number, body)
        showBanner("GSM 03.40 SMS PDU delivered from $number -> /dev/ttyS1")
    }

    fun hangupCallFromHost() {
        modemServer.hangupFromHost()
        showBanner("Baseband sent NO CARRIER")
    }

    // --- Gesture Bar -> Real webOS Hardware Keycodes ---

    fun sendGestureBack() {
        rfbClient.sendKeyPress(RfbFramebufferClient.KEYSYM_ESCAPE)
    }

    fun sendGestureHomeCardView() {
        if (_ui.value.power.isVcpuSuspended) {
            resumeVcpuFromSuspend()
        } else {
            rfbClient.sendKeyPress(RfbFramebufferClient.KEYSYM_HOME)
        }
    }

    fun sendGestureNextCard() {
        rfbClient.sendKeyCombo(RfbFramebufferClient.KEYSYM_ALT_L, RfbFramebufferClient.KEYSYM_RIGHT)
    }

    fun sendGuestOrientationToggle() {
        rfbClient.sendKeyPress(RfbFramebufferClient.KEYSYM_F6)
    }

    // --- SAF Image Import, URL Downloader & Real .ipk Packager/Installer ---

    fun importFileForProfile(profileId: String, slot: ImportSlot, uri: Uri) {
        viewModelScope.launch {
            try {
                if (slot == ImportSlot.IPK) {
                    val res = repo.importFromUri(uri, "ipks") { msg ->
                        _ui.update { it.copy(importStatusMessage = msg) }
                    }
                    installIpkFileIntoRunningVm(File(res.filePath))
                    _ui.update { it.copy(importStatusMessage = null) }
                    return@launch
                }

                val res = repo.importFromUri(uri, profileId) { msg ->
                    _ui.update { it.copy(importStatusMessage = msg) }
                }
                val targetProfile = _ui.value.profiles.firstOrNull { it.id == profileId } ?: return@launch
                val updated = when (slot) {
                    ImportSlot.DISK -> {
                        val overlay = repo.createQcow2Overlay(profileId, res.filePath, qemuManager.nativeLibraryDir())
                        targetProfile.copy(diskPath = res.filePath, overlayPath = overlay)
                    }
                    ImportSlot.KERNEL -> targetProfile.copy(kernelPath = res.filePath)
                    ImportSlot.INITRD -> targetProfile.copy(initrdPath = res.filePath)
                    ImportSlot.DTB -> targetProfile.copy(dtbPath = res.filePath)
                    ImportSlot.IPK -> targetProfile
                }
                updateProfile(updated)
                _ui.update { it.copy(importStatusMessage = null) }
                showBanner(
                    if (res.extractedFromOva) "Extracted ${res.displayName} from OVA + created QCOW2 overlay!"
                    else "Imported ${res.displayName} (${res.sizeBytes / (1024 * 1024)} MB)"
                )
            } catch (ex: Exception) {
                _ui.update { it.copy(importStatusMessage = null) }
                showBanner("Import failed: ${ex.message}")
            }
        }
    }

    fun downloadImageUrlForProfile(profileId: String, slot: ImportSlot, url: String) {
        viewModelScope.launch {
            try {
                val res = repo.downloadImageFromUrl(url, profileId) { msg ->
                    _ui.update { it.copy(importStatusMessage = msg) }
                }
                val targetProfile = _ui.value.profiles.firstOrNull { it.id == profileId } ?: return@launch
                val updated = when (slot) {
                    ImportSlot.DISK -> {
                        val overlay = repo.createQcow2Overlay(profileId, res.filePath, qemuManager.nativeLibraryDir())
                        targetProfile.copy(diskPath = res.filePath, overlayPath = overlay)
                    }
                    ImportSlot.KERNEL -> targetProfile.copy(kernelPath = res.filePath)
                    ImportSlot.INITRD -> targetProfile.copy(initrdPath = res.filePath)
                    ImportSlot.DTB -> targetProfile.copy(dtbPath = res.filePath)
                    ImportSlot.IPK -> targetProfile
                }
                updateProfile(updated)
                _ui.update { it.copy(importStatusMessage = null) }
                showBanner("Downloaded ${res.displayName}")
            } catch (ex: Exception) {
                _ui.update { it.copy(importStatusMessage = null) }
                showBanner("Download failed: ${ex.message}")
            }
        }
    }

    fun buildAndPushCustomIpk(appId: String, title: String, htmlSource: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val outFile = File(repo.ipkDir, "${appId.replace('.', '_')}_1.0.0_all.ipk")
                IpkPackagerAndInstaller.buildIpkPackage(
                    appId = appId,
                    title = title,
                    version = "1.0.0",
                    vendor = "PALMulator Homebrew",
                    indexHtml = htmlSource,
                    outputFile = outFile,
                )
                installIpkFileIntoRunningVm(outFile)
            } catch (ex: Exception) {
                showBanner("IPK build failed: ${ex.message}")
            }
        }
    }

    private fun installIpkFileIntoRunningVm(ipkFile: File) {
        if (!serialConnected.value) {
            showBanner("Packaged ${ipkFile.name} (${ipkFile.length()}B). Boot a VM to install it!")
            return
        }
        val commands = IpkPackagerAndInstaller.buildSerialInstallCommands(ipkFile)
        viewModelScope.launch(Dispatchers.IO) {
            serialClient.appendHostNote("Sideloading ${ipkFile.name} (${ipkFile.length()} bytes) to guest...")
            commands.forEach { cmd ->
                serialClient.sendLine(cmd)
                delay(35L)
            }
            showBanner("Pushed ${ipkFile.name} to guest VM via UART0!")
        }
    }

    // --- UI Drawer Toggles ---

    fun toggleSerialDrawer(open: Boolean? = null) {
        _ui.update { it.copy(serialDrawerOpen = open ?: !it.serialDrawerOpen) }
    }

    fun setHostSheetOpen(open: Boolean) {
        _ui.update { it.copy(hostSheetOpen = open) }
    }

    fun toggleKeyboardBar(open: Boolean? = null) {
        _ui.update { it.copy(keyboardBarOpen = open ?: !it.keyboardBarOpen) }
    }

    private fun showBanner(msg: String) {
        _ui.update { it.copy(bannerMessage = msg) }
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(3600L)
            _ui.update { if (it.bannerMessage == msg) it.copy(bannerMessage = null) else it }
        }
    }

    private fun startBatteryTicker() {
        viewModelScope.launch {
            while (true) {
                delay(2000L)
                val status = hypervisorStatus.value.runState
                if (status == VmRunState.RUNNING || status == VmRunState.SUSPENDED) {
                    val p = _ui.value.power
                    val factor = if (status == VmRunState.SUSPENDED && p.chargeSource == VmChargeSource.NONE) 0.15f else 1.0f
                    val nextPct = (p.batteryPercent + p.chargeSource.ratePerSec * 2f * factor).coerceIn(0f, 100f)
                    _ui.update { it.copy(power = it.power.copy(batteryPercent = nextPct)) }
                    if (nextPct <= 1.5f && p.chargeSource == VmChargeSource.NONE) {
                        serialClient.appendHostNote("CRITICAL BATTERY <= 1% -> Sending QMP ACPI system_powerdown")
                        qmpClient.systemPowerdown()
                    }
                }
            }
        }
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(350L)
            val u = _ui.value
            val m = modemServer.state.value
            repo.saveState(
                PersistedVmState(
                    profiles = u.profiles,
                    selectedProfileId = u.selectedProfileId,
                    batteryPercent = u.power.batteryPercent,
                    chargeSourceName = u.power.chargeSource.name,
                    carrierName = m.carrierName,
                    signalBars = m.signalBars,
                    rat = m.rat,
                    mobileDataEnabled = m.mobileDataEnabled,
                    airplaneMode = m.airplaneMode,
                    roaming = m.roaming,
                    callHistory = m.callHistory,
                    smsHistory = m.smsHistory,
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        rfbClient.disconnect()
        qmpClient.disconnect()
        serialClient.disconnect()
        qemuManager.stopVm()
        modemServer.stop()
    }
}
