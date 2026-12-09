package com.randomware.palmwebosemulator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.randomware.palmwebosemulator.core.power.PowerState
import com.randomware.palmwebosemulator.ui.boot.BootScreen
import com.randomware.palmwebosemulator.ui.injector.HostControlSheet
import com.randomware.palmwebosemulator.ui.luna.LunaShellScreen
import com.randomware.palmwebosemulator.ui.theme.PalmulatorTheme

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
    val shell by vm.shell.collectAsStateWithLifecycle()
    val power by vm.powerState.collectAsStateWithLifecycle()
    val telephony by vm.telephonyState.collectAsStateWithLifecycle()
    val bootState by vm.bootState.collectAsStateWithLifecycle()
    val lunaMessages by vm.lunaMessages.collectAsStateWithLifecycle()

    BackHandler(enabled = shell.focusedCardId != null || shell.launcherOpen || shell.statusPopoverOpen || shell.dashboardExpanded || shell.hostSheetOpen) {
        vm.onGestureBack()
    }

    PalmulatorTheme(profile = shell.profile) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding(),
        ) {
            val showBootOrOff = power.powerState == PowerState.BOOTING ||
                power.powerState == PowerState.SHUTTING_DOWN ||
                power.powerState == PowerState.RECOVERY ||
                power.powerState == PowerState.OFF

            if (showBootOrOff) {
                BootScreen(
                    bootState = bootState,
                    isPoweredOff = power.powerState == PowerState.OFF,
                    onSetViewMode = { vm.setBootViewMode(it) },
                    onTogglePause = { vm.toggleBootPause() },
                    onSwitchProfile = { vm.switchOsProfile(it) },
                    onRebootNormal = { vm.rebootDevice(recoveryMode = false) },
                    onPowerOn = { vm.powerOnFromOff() },
                    onFactoryReset = { vm.factoryResetWebOsDoctor() },
                )
            } else {
                LunaShellScreen(
                    vm = vm,
                    shell = shell,
                    power = power,
                    telephony = telephony,
                    bootState = bootState,
                    lunaMessages = lunaMessages,
                )
            }

            if (shell.hostSheetOpen) {
                HostControlSheet(
                    profile = shell.profile,
                    bootViewMode = bootState.viewMode,
                    power = power,
                    radio = telephony.radio,
                    onDismiss = { vm.setHostSheetOpen(false) },
                    onSwitchProfile = { vm.switchOsProfile(it) },
                    onSetBootViewMode = { vm.setBootViewMode(it) },
                    onReboot = { recovery -> vm.rebootDevice(recoveryMode = recovery) },
                    onSetBattery = { vm.setBatteryLevel(it) },
                    onSetChargeSource = { vm.setChargeSource(it) },
                    onSetDrainMultiplier = { vm.powerService.setDrainMultiplier(it) },
                    onToggleSleep = { vm.powerService.onPowerButtonShortPress() },
                    onUpdateRadio = { vm.telephonyService.updateRadio(it) },
                    onInjectIncomingCall = { num, name -> vm.telephonyService.injectIncomingCall(num, name) },
                    onInjectIncomingSms = { from, body -> vm.telephonyService.injectIncomingSms(from, body) },
                )
            }
        }
    }
}
