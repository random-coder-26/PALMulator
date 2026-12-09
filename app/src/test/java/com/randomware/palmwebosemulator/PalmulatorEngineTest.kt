package com.randomware.palmwebosemulator

import com.randomware.palmwebosemulator.core.apps.CustomWebOsApp
import com.randomware.palmwebosemulator.core.boot.BootSequenceEngine
import com.randomware.palmwebosemulator.core.boot.BootStage
import com.randomware.palmwebosemulator.core.bus.LunaServiceBus
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.power.PowerManagerService
import com.randomware.palmwebosemulator.core.power.PowerState
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.CallStatus
import com.randomware.palmwebosemulator.core.telephony.RadioTechnology
import com.randomware.palmwebosemulator.core.telephony.SmsStatus
import com.randomware.palmwebosemulator.core.telephony.TelephonyManagerService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PalmulatorEngineTest {

    @Test
    fun bootSequenceGeneratesProfileSpecificLogsAndReachesReady() = runTest {
        val bus = LunaServiceBus()
        val boot = BootSequenceEngine(this, bus)
        var completed = false

        boot.startBoot(WebOsProfile.HP_WEBOS_3_0_5, recoveryMode = false, fastBoot = true) {
            completed = true
        }
        advanceUntilIdle()

        assertTrue(completed)
        assertEquals(BootStage.READY, boot.state.value.stage)
        val combinedLogs = boot.state.value.logs.joinToString("\n") { it.formatLine() }
        assertTrue(combinedLogs.contains("2.6.35-palm-tenderloin"))
        assertTrue(combinedLogs.contains("nyx-lib"))
        assertTrue(combinedLogs.contains("PmWanDaemon"))
    }

    @Test
    fun powerManagerHandlesTouchstoneExhibitionDrainAndLowBatteryAlerts() = runTest {
        val bus = LunaServiceBus()
        val alerts = mutableListOf<Int>()
        var criticalTriggered = false

        val power = PowerManagerService(
            scope = this,
            bus = bus,
            onLowBatteryAlert = { alerts += it },
            onCriticalShutdown = { criticalTriggered = true },
            onPowerLog = {},
            onRequestReboot = {},
            onRequestShutdown = {},
            isActiveCallOrData = { false to true },
        )

        power.setPowerState(PowerState.ACTIVE)
        power.setChargeSource(ChargeSource.TOUCHSTONE, profileSupportsExhibition = true)
        assertTrue(power.state.value.isInExhibitionMode)
        assertTrue(power.state.value.isCharging)

        // Undock and test low battery warning & critical shutdown
        power.setChargeSource(ChargeSource.NONE, profileSupportsExhibition = true)
        assertFalse(power.state.value.isInExhibitionMode)

        power.setBatteryLevel(18f)
        assertTrue(alerts.contains(20))

        power.setBatteryLevel(2f)
        assertTrue(criticalTriggered)
    }

    @Test
    fun telephonyHandlesOfflineSmsFailureDiagnosticCodeAndActiveCall() = runTest {
        val bus = LunaServiceBus()
        var incomingCalled = false
        val telephony = TelephonyManagerService(
            scope = this,
            bus = bus,
            onIncomingCallEvent = { incomingCalled = true },
            onIncomingSmsEvent = {},
            onModemLog = {},
            onStatePersistedChange = {},
        )

        // Diagnostic dialer code works even offline
        telephony.updateRadio { it.copy(airplaneMode = true) }
        assertTrue(telephony.placeOutgoingCall("##33284#"))
        assertTrue(telephony.state.value.diagnosticOverlayVisible)

        // Outgoing SMS fails in Airplane Mode
        val failedSms = telephony.sendSms("408-555-0199", "Test offline", autoReplyEnabled = false)
        assertEquals(SmsStatus.FAILED, failedSms.status)

        // Re-enable radio and inject incoming call
        telephony.updateRadio { it.copy(airplaneMode = false, signalBars = 4, radioTech = RadioTechnology.HSPA_PLUS) }
        telephony.injectIncomingCall("408-555-0199")
        assertTrue(incomingCalled)
        assertEquals(CallStatus.INCOMING, telephony.state.value.activeCall?.status)

        telephony.answerIncomingCall()
        assertEquals(CallStatus.ACTIVE, telephony.state.value.activeCall?.status)

        telephony.endCall()
        assertEquals(null, telephony.state.value.activeCall)
        assertTrue(telephony.state.value.callLogs.isNotEmpty())
    }

    @Test
    fun customWebAppBridgeInjectsPalmSystemAndMojoShim() {
        val sample = CustomWebOsApp.defaultSampleApps().first()
        val injected = CustomWebOsApp.buildInjectedHtml(
            app = sample,
            profileName = WebOsProfile.OPEN_WEBOS_1_0.displayName,
            deviceModel = WebOsProfile.OPEN_WEBOS_1_0.deviceModel,
        )
        assertNotNull(injected)
        assertTrue(injected.contains("window.PalmSystem"))
        assertTrue(injected.contains("window.Mojo.Service.Request"))
        assertTrue(injected.contains("window.enyo.PalmService"))
        assertTrue(injected.contains("Open webOS 1.0"))
    }
}
