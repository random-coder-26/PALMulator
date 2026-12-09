package com.randomware.palmwebosemulator.ui.injector

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.VmChargeSource
import com.randomware.palmwebosemulator.VmPowerState
import com.randomware.palmwebosemulator.core.modem.ModemCallState
import com.randomware.palmwebosemulator.core.modem.ModemRat
import com.randomware.palmwebosemulator.core.modem.ModemUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostHardwareSheet(
    vmName: String,
    qmpConnected: Boolean,
    power: VmPowerState,
    modem: ModemUiState,
    onDismiss: () -> Unit,
    onSetBattery: (Float) -> Unit,
    onSetChargeSource: (VmChargeSource) -> Unit,
    onToggleSuspend: () -> Unit,
    onAcpiPowerdown: () -> Unit,
    onHardwareReset: () -> Unit,
    onSaveSnapshot: (String) -> Unit,
    onLoadSnapshot: (String) -> Unit,
    onUpdateRadio: ((ModemUiState) -> ModemUiState) -> Unit,
    onInjectCall: (number: String, name: String) -> Unit,
    onHangupHostCall: () -> Unit,
    onInjectSms: (number: String, body: String) -> Unit,
    onImportIpkFile: () -> Unit,
    onBuildCustomIpk: (appId: String, title: String, html: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101722),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    text = "Host Hardware & Baseband Injector",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$vmName • QMP: ${if (qmpConnected) "Online" else "Offline"} • Modem Port: ${modem.serverPort}",
                    color = Color(0xFF93A8BE),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF101722),
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Power", fontSize = 12.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Radio", fontSize = 12.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Call/SMS", fontSize = 12.sp) })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Apps .ipk", fontSize = 12.sp) })
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (selectedTab) {
                    0 -> PowerTab(
                        power = power,
                        onSetBattery = onSetBattery,
                        onSetChargeSource = onSetChargeSource,
                        onToggleSuspend = onToggleSuspend,
                        onAcpiPowerdown = onAcpiPowerdown,
                        onHardwareReset = onHardwareReset,
                        onSaveSnapshot = onSaveSnapshot,
                        onLoadSnapshot = onLoadSnapshot,
                    )
                    1 -> RadioTab(
                        modem = modem,
                        onUpdateRadio = onUpdateRadio,
                    )
                    2 -> CallAndSmsTab(
                        modem = modem,
                        onInjectCall = onInjectCall,
                        onHangupHostCall = onHangupHostCall,
                        onInjectSms = onInjectSms,
                    )
                    else -> CustomIpkTab(
                        onImportIpkFile = onImportIpkFile,
                        onBuildCustomIpk = onBuildCustomIpk,
                    )
                }
            }
        }
    }
}

@Composable
private fun PowerTab(
    power: VmPowerState,
    onSetBattery: (Float) -> Unit,
    onSetChargeSource: (VmChargeSource) -> Unit,
    onToggleSuspend: () -> Unit,
    onAcpiPowerdown: () -> Unit,
    onHardwareReset: () -> Unit,
    onSaveSnapshot: (String) -> Unit,
    onLoadSnapshot: (String) -> Unit,
) {
    var snapTag by remember { mutableStateOf("palmulator_state") }

    Text("Simulated Battery: ${power.batteryInt}%", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Slider(
        value = power.batteryPercent,
        onValueChange = onSetBattery,
        valueRange = 1f..100f,
    )

    Text("Power / Charger Source", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(VmChargeSource.entries) { source ->
            FilterChip(
                selected = power.chargeSource == source,
                onClick = { onSetChargeSource(source) },
                label = { Text(source.label, fontSize = 11.sp) },
            )
        }
    }

    HorizontalDivider(color = Color(0xFF1F2B3B))
    Text("QMP Real VM Power Control", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = onToggleSuspend, modifier = Modifier.weight(1f)) {
            Text(if (power.isVcpuSuspended) "Resume vCPU" else "Freeze vCPU", fontSize = 12.sp)
        }
        OutlinedButton(onClick = onAcpiPowerdown, modifier = Modifier.weight(1f)) {
            Text("ACPI Poweroff", fontSize = 12.sp)
        }
    }
    OutlinedButton(onClick = onHardwareReset, modifier = Modifier.fillMaxWidth()) {
        Text("Hardware Reset (QMP system_reset)", fontSize = 12.sp)
    }

    HorizontalDivider(color = Color(0xFF1F2B3B))
    Text("QCOW2 Live VM Snapshots", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    OutlinedTextField(
        value = snapTag,
        onValueChange = { snapTag = it },
        label = { Text("Snapshot Tag", fontSize = 11.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = { onSaveSnapshot(snapTag.ifBlank { "palmulator_state" }) },
            modifier = Modifier.weight(1f),
        ) {
            Text("Save (savevm)", fontSize = 12.sp)
        }
        OutlinedButton(
            onClick = { onLoadSnapshot(snapTag.ifBlank { "palmulator_state" }) },
            modifier = Modifier.weight(1f),
        ) {
            Text("Restore (loadvm)", fontSize = 12.sp)
        }
    }
    if (power.lastSnapshotResult.isNotBlank()) {
        Text(
            text = power.lastSnapshotResult,
            color = Color(0xFF90CAF9),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun RadioTab(
    modem: ModemUiState,
    onUpdateRadio: ((ModemUiState) -> ModemUiState) -> Unit,
) {
    val carriers = listOf("Palm GSM", "Sprint PCS", "AT&T", "Verizon", "O2 UK", "Open webOS")

    Surface(
        color = Color(0xFF152030),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "Guest UART1 Baseband Channels: ${modem.guestConnectedCount} connected\n" +
                "WAN NIC (wan0_nic): ${if (modem.hasMobileData) "LINK UP (${modem.rat.speedKbps} kbps)" else "LINK DOWN"}",
            color = Color(0xFF81D4FA),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(10.dp),
        )
    }

    Text("Carrier Operator (+COPS)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(carriers) { carrier ->
            FilterChip(
                selected = modem.carrierName == carrier,
                onClick = { onUpdateRadio { it.copy(carrierName = carrier) } },
                label = { Text(carrier, fontSize = 11.sp) },
            )
        }
    }

    Text("Signal Strength (+CSQ): ${modem.signalBars}/5 bars (RSSI ${modem.csqRssi})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Slider(
        value = modem.signalBars.toFloat(),
        onValueChange = { v -> onUpdateRadio { it.copy(signalBars = v.toInt().coerceIn(0, 5)) } },
        valueRange = 0f..5f,
        steps = 4,
    )

    Text("Network Technology (RAT)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ModemRat.entries) { rat ->
            FilterChip(
                selected = modem.rat == rat,
                onClick = { onUpdateRadio { it.copy(rat = rat) } },
                label = { Text(rat.label, fontSize = 11.sp) },
            )
        }
    }

    RadioToggleRow(
        title = "Mobile Data (QMP set_link wan0_nic)",
        subtitle = "Controls real guest eth0 carrier link & +CGREG",
        checked = modem.mobileDataEnabled,
        onCheckedChange = { enabled -> onUpdateRadio { it.copy(mobileDataEnabled = enabled) } },
    )
    RadioToggleRow(
        title = "Airplane Mode",
        subtitle = "Drops cellular voice, SMS & virtual WAN link",
        checked = modem.airplaneMode,
        onCheckedChange = { enabled -> onUpdateRadio { it.copy(airplaneMode = enabled) } },
    )
    RadioToggleRow(
        title = "Data/Voice Roaming (+CREG: 5)",
        subtitle = "Reports roaming registration to guest modem",
        checked = modem.roaming,
        onCheckedChange = { enabled -> onUpdateRadio { it.copy(roaming = enabled) } },
    )
}

@Composable
private fun RadioToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 11.sp, color = Color(0xFF94A3B8))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CallAndSmsTab(
    modem: ModemUiState,
    onInjectCall: (String, String) -> Unit,
    onHangupHostCall: () -> Unit,
    onInjectSms: (String, String) -> Unit,
) {
    var callNumber by remember { mutableStateOf("4085550199") }
    var callerName by remember { mutableStateOf("Jon Rubinstein") }
    var smsNumber by remember { mutableStateOf("4085550142") }
    var smsBody by remember { mutableStateOf("Welcome to PALMulator webOS VM!") }

    Text("Inject Incoming Call (RING + +CLIP -> ttyS1)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = callNumber,
            onValueChange = { callNumber = it },
            label = { Text("Caller Number", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = callerName,
            onValueChange = { callerName = it },
            label = { Text("Caller ID", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = { onInjectCall(callNumber, callerName) },
            enabled = modem.callState == ModemCallState.IDLE && modem.hasCellularVoice,
            modifier = Modifier.weight(1f),
        ) {
            Text("Ring Guest VM", fontSize = 12.sp)
        }
        if (modem.callState != ModemCallState.IDLE) {
            Button(
                onClick = onHangupHostCall,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                modifier = Modifier.weight(1f),
            ) {
                Text("Hangup (${modem.callState.name})", fontSize = 12.sp)
            }
        }
    }

    HorizontalDivider(color = Color(0xFF1F2B3B))
    Text("Inject Incoming SMS (3GPP GSM 03.40 PDU +CMT)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    OutlinedTextField(
        value = smsNumber,
        onValueChange = { smsNumber = it },
        label = { Text("Sender Number", fontSize = 11.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = smsBody,
        onValueChange = { smsBody = it },
        label = { Text("SMS Message Body", fontSize = 11.sp) },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = {
            if (smsBody.isNotBlank()) {
                onInjectSms(smsNumber, smsBody)
            }
        },
        enabled = modem.hasCellularVoice,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Deliver SMS PDU to Guest Baseband", fontSize = 12.sp)
    }

    if (modem.callHistory.isNotEmpty() || modem.smsHistory.isNotEmpty()) {
        HorizontalDivider(color = Color(0xFF1F2B3B))
        Text("Persisted Baseband History", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        modem.callHistory.take(5).forEach { call ->
            Text(
                text = "CALL [${call.direction}] ${call.number} (${call.durationSec}s)",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFBBDEFB),
            )
        }
        modem.smsHistory.take(5).forEach { sms ->
            Text(
                text = "SMS [${sms.direction}] ${sms.number}: ${sms.body}",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFFA5D6A7),
            )
        }
    }
}

@Composable
private fun CustomIpkTab(
    onImportIpkFile: () -> Unit,
    onBuildCustomIpk: (String, String, String) -> Unit,
) {
    var appId by remember { mutableStateOf("com.homebrew.palmulator") }
    var appTitle by remember { mutableStateOf("Hello webOS") }
    var htmlSource by remember {
        mutableStateOf(
            "<!DOCTYPE html><html><body style='background:#0b1220;color:#fff;font-family:sans-serif;padding:24px'>" +
                "<h2>Hello from PALMulator!</h2><p>Packaged as a real webOS .ipk archive.</p></body></html>"
        )
    }

    Text("Install Existing webOS .ipk Package", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    OutlinedButton(
        onClick = onImportIpkFile,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Pick .ipk File & Sideload via UART0")
    }

    HorizontalDivider(color = Color(0xFF1F2B3B))
    Text("Build & Sideload Custom HTML5 Mojo/Enyo .ipk", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = appId,
            onValueChange = { appId = it },
            label = { Text("App ID", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = appTitle,
            onValueChange = { appTitle = it },
            label = { Text("Title", fontSize = 11.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
    OutlinedTextField(
        value = htmlSource,
        onValueChange = { htmlSource = it },
        label = { Text("index.html Source", fontSize = 11.sp) },
        minLines = 4,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { onBuildCustomIpk(appId, appTitle, htmlSource) },
        contentPadding = PaddingValues(vertical = 10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Build Real .ipk & Push to Running VM", fontSize = 12.sp)
    }
}
