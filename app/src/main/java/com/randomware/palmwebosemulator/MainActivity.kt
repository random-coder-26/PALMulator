package com.randomware.palmwebosemulator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.randomware.palmwebosemulator.core.modem.ModemCallState
import com.randomware.palmwebosemulator.ui.injector.HostHardwareSheet
import com.randomware.palmwebosemulator.ui.theme.PalmulatorTheme
import com.randomware.palmwebosemulator.ui.vm.SerialBootDrawer
import com.randomware.palmwebosemulator.ui.vm.VirtualGestureBar
import com.randomware.palmwebosemulator.ui.vm.VmDisplaySurface
import com.randomware.palmwebosemulator.ui.vm.VmManagerScreen
import com.randomware.palmwebosemulator.ui.vm.VmPowerMenuDialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            PalmulatorRoot()
        }
    }
}

@Composable
fun PalmulatorRoot(vm: EmulatorViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val hypervisorStatus by vm.hypervisorStatus.collectAsStateWithLifecycle()
    val fbInfo by vm.framebufferInfo.collectAsStateWithLifecycle()
    val serialLines by vm.serialLines.collectAsStateWithLifecycle()
    val serialConnected by vm.serialConnected.collectAsStateWithLifecycle()
    val qmpConnected by vm.qmpConnected.collectAsStateWithLifecycle()
    val qmpEvents by vm.qmpEvents.collectAsStateWithLifecycle()
    val modem by vm.modemState.collectAsStateWithLifecycle()

    var pendingImport by remember { mutableStateOf<Pair<String, ImportSlot>?>(null) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val req = pendingImport
        pendingImport = null
        if (uri != null && req != null) {
            vm.importFileForProfile(req.first, req.second, uri)
        }
    }

    fun launchDocumentPicker(profileId: String, slot: ImportSlot) {
        pendingImport = profileId to slot
        openDocLauncher.launch(arrayOf("*/*"))
    }

    BackHandler(enabled = ui.inVmViewport || ui.hostSheetOpen || ui.serialDrawerOpen) {
        when {
            ui.hostSheetOpen -> vm.setHostSheetOpen(false)
            ui.serialDrawerOpen -> vm.toggleSerialDrawer(false)
            ui.inVmViewport -> vm.sendGestureBack()
        }
    }

    val activeProfile = ui.selectedProfile

    PalmulatorTheme(accentColor = activeProfile.target.accentColor) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding(),
        ) {
            if (!ui.inVmViewport) {
                VmManagerScreen(
                    uiState = ui,
                    hypervisorStatus = hypervisorStatus,
                    onBootVm = { vm.bootVm(it) },
                    onReturnToRunningVm = {
                        vm.enterVmViewport(hypervisorStatus.activeConfigId ?: activeProfile.id)
                    },
                    onRequestImportFile = { profileId, slot -> launchDocumentPicker(profileId, slot) },
                    onDownloadUrl = { profileId, slot, url -> vm.downloadImageUrlForProfile(profileId, slot, url) },
                    onUpdateProfile = { vm.updateProfile(it) },
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        VmDisplaySurface(
                            vmName = activeProfile.name,
                            hypervisorStatus = hypervisorStatus,
                            framebufferInfo = fbInfo,
                            isVcpuSuspended = ui.power.isVcpuSuspended,
                            keyboardBarOpen = ui.keyboardBarOpen,
                            onAttachFrameListener = { listener -> vm.setFrameListener(listener) },
                            onPointerEvent = { x, y, mask -> vm.rfbClient.sendPointerEvent(x, y, mask) },
                            onSendText = { txt -> vm.rfbClient.sendTextString(txt) },
                            onSendKeyPress = { ks -> vm.rfbClient.sendKeyPress(ks) },
                            onSendKeyCombo = { mod, ks -> vm.rfbClient.sendKeyCombo(mod, ks) },
                            onResumeVcpu = { vm.resumeVcpuFromSuspend() },
                            onOpenSerialDrawer = { vm.toggleSerialDrawer(true) },
                            onBackToManager = { vm.exitToVmManager() },
                        )

                        if (ui.serialDrawerOpen) {
                            SerialBootDrawer(
                                serialLines = serialLines,
                                serialConnected = serialConnected,
                                modemState = modem,
                                qmpConnected = qmpConnected,
                                qmpEvents = qmpEvents,
                                onSendSerialLine = { vm.serialClient.sendLine(it) },
                                onSendSerialCtrlC = { vm.serialClient.sendRawBytes(byteArrayOf(0x03)) },
                                onClearSerial = { vm.serialClient.clear() },
                                onQuickInjectCall = { vm.injectIncomingCall("4085550199", "Palm Support") },
                                onQuickInjectSms = {
                                    vm.injectIncomingSms("4085550142", "Test SMS PDU from PALMulator")
                                },
                                onExecuteHmpCommand = { cmd -> vm.qmpClient.humanMonitorCommand(cmd) },
                                onClose = { vm.toggleSerialDrawer(false) },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }

                    VirtualGestureBar(
                        power = ui.power,
                        serialOpen = ui.serialDrawerOpen,
                        serialConnected = serialConnected,
                        keyboardOpen = ui.keyboardBarOpen,
                        hasActiveCall = modem.callState != ModemCallState.IDLE,
                        onPowerShortPress = { vm.toggleVcpuSuspend() },
                        onPowerLongPress = { vm.setPowerDialogVisible(true) },
                        onGestureBack = { vm.sendGestureBack() },
                        onGestureHome = { vm.sendGestureHomeCardView() },
                        onGestureNextCard = { vm.sendGestureNextCard() },
                        onToggleKeyboard = { vm.toggleKeyboardBar() },
                        onToggleSerial = { vm.toggleSerialDrawer() },
                        onOpenHostSheet = { vm.setHostSheetOpen(true) },
                        onExitToManager = { vm.exitToVmManager() },
                    )
                }
            }

            // Floating host notification toast banner
            ui.bannerMessage?.let { msg ->
                Surface(
                    color = Color(0xEB102236),
                    shape = RoundedCornerShape(10.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                ) {
                    Text(
                        text = msg,
                        color = Color(0xFFE3F2FD),
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (ui.power.powerDialogVisible) {
                VmPowerMenuDialog(
                    vmName = activeProfile.name,
                    power = ui.power,
                    qmpConnected = qmpConnected,
                    onDismiss = { vm.setPowerDialogVisible(false) },
                    onToggleSuspend = { vm.toggleVcpuSuspend() },
                    onAcpiPowerdown = { vm.sendAcpiPowerButton() },
                    onHardwareReset = { vm.sendHardwareReset() },
                    onSaveSnapshot = { vm.saveVmSnapshot() },
                    onLoadSnapshot = { vm.loadVmSnapshot() },
                    onForceStop = { vm.stopVmHard() },
                    onExitToManager = { vm.exitToVmManager() },
                )
            }

            if (ui.hostSheetOpen) {
                HostHardwareSheet(
                    vmName = activeProfile.name,
                    qmpConnected = qmpConnected,
                    power = ui.power,
                    modem = modem,
                    onDismiss = { vm.setHostSheetOpen(false) },
                    onSetBattery = { vm.setBatteryPercent(it) },
                    onSetChargeSource = { vm.setChargeSource(it) },
                    onToggleSuspend = { vm.toggleVcpuSuspend() },
                    onAcpiPowerdown = { vm.sendAcpiPowerButton() },
                    onHardwareReset = { vm.sendHardwareReset() },
                    onSaveSnapshot = { vm.saveVmSnapshot(it) },
                    onLoadSnapshot = { vm.loadVmSnapshot(it) },
                    onUpdateRadio = { vm.updateRadio(it) },
                    onInjectCall = { num, name -> vm.injectIncomingCall(num, name) },
                    onHangupHostCall = { vm.hangupCallFromHost() },
                    onInjectSms = { num, body -> vm.injectIncomingSms(num, body) },
                    onImportIpkFile = {
                        vm.setHostSheetOpen(false)
                        launchDocumentPicker(activeProfile.id, ImportSlot.IPK)
                    },
                    onBuildCustomIpk = { id, title, html ->
                        vm.buildAndPushCustomIpk(id, title, html)
                        vm.setHostSheetOpen(false)
                    },
                )
            }
        }
    }
}
