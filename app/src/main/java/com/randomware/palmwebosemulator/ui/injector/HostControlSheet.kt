package com.randomware.palmwebosemulator.ui.injector

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.boot.BootViewMode
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.power.PowerUiState
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.RadioState
import com.randomware.palmwebosemulator.core.telephony.RadioTechnology

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HostControlSheet(
    profile: WebOsProfile,
    bootViewMode: BootViewMode,
    power: PowerUiState,
    radio: RadioState,
    onDismiss: () -> Unit,
    onSwitchProfile: (WebOsProfile) -> Unit,
    onSetBootViewMode: (BootViewMode) -> Unit,
    onReboot: (Boolean) -> Unit,
    onSetBattery: (Float) -> Unit,
    onSetChargeSource: (ChargeSource) -> Unit,
    onSetDrainMultiplier: (Int) -> Unit,
    onToggleSleep: () -> Unit,
    onUpdateRadio: ((RadioState) -> RadioState) -> Unit,
    onInjectIncomingCall: (String, String?) -> Unit,
    onInjectIncomingSms: (String, String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var callNumber by remember { mutableStateOf("408-555-0199") }
    var smsNumber by remember { mutableStateOf("408-555-0142") }
    var smsBody by remember { mutableStateOf("Hey! Testing incoming Synergy SMS on PALMulator.") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101720),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Host Hardware & Baseband Injector",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Simulate OS profiles, Touchstone dock, battery drain, cellular signal, calls, and SMS.",
                color = Color(0xFF8EA3B8),
                fontSize = 12.sp,
            )

            // 1. OS Version & Boot Controls
            GroupTitle("1. Pre-LG webOS Version & Boot Logs", profile.accentColor)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WebOsProfile.entries.forEach { item ->
                    val selected = item == profile
                    ChipButton(
                        label = item.displayName,
                        selected = selected,
                        accent = item.accentColor,
                        onClick = {
                            onSwitchProfile(item)
                            onDismiss()
                        },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                BootViewMode.entries.forEach { mode ->
                    ChipButton(
                        label = mode.label,
                        selected = bootViewMode == mode,
                        accent = profile.accentColor,
                        onClick = { onSetBootViewMode(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        onReboot(false)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cold Reboot", color = Color.White, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        onReboot(true)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("USB Recovery", color = Color(0xFFFFB74D), fontSize = 12.sp)
                }
            }

            HorizontalDivider(color = Color(0xFF212E3D))

            // 2. Power, Battery & Touchstone Dock
            GroupTitle("2. Power Management & Touchstone Dock", profile.accentColor)
            Text(
                text = "Battery: ${power.batteryPercentInt}% • ${power.voltageMv} mV • ${power.powerState.label}",
                color = Color(0xFFD1DFEC),
                fontSize = 12.sp,
            )
            Slider(
                value = power.batteryLevel,
                onValueChange = onSetBattery,
                valueRange = 1f..100f,
                colors = SliderDefaults.colors(thumbColor = profile.accentColor, activeTrackColor = profile.accentColor),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                ChargeSource.entries.forEach { src ->
                    ChipButton(
                        label = when (src) {
                            ChargeSource.NONE -> "Unplugged"
                            ChargeSource.USB -> "USB"
                            ChargeSource.AC -> "AC"
                            ChargeSource.TOUCHSTONE -> "Touchstone"
                        },
                        selected = power.chargeSource == src,
                        accent = profile.accentColor,
                        onClick = { onSetChargeSource(src) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sim Drain Speed", color = Color(0xFFB4C4D4), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 5, 20).forEach { mult ->
                        ChipButton(
                            label = "${mult}x",
                            selected = power.drainMultiplier == mult,
                            accent = profile.accentColor,
                            onClick = { onSetDrainMultiplier(mult) },
                        )
                    }
                    ChipButton(
                        label = "Sleep/Wake",
                        selected = false,
                        accent = Color(0xFF60A5FA),
                        onClick = {
                            onToggleSleep()
                            onDismiss()
                        },
                    )
                }
            }

            HorizontalDivider(color = Color(0xFF212E3D))

            // 3. Cellular Radio & Mobile Data
            GroupTitle("3. Baseband Radio & Mobile Data", profile.accentColor)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("Sprint", "AT&T", "Palm GSM", "HP Mobile", "OpenMobile").forEach { c ->
                    ChipButton(
                        label = c,
                        selected = radio.carrierName == c,
                        accent = profile.accentColor,
                        onClick = { onUpdateRadio { it.copy(carrierName = c) } },
                    )
                }
            }
            Text("Signal Bars: ${radio.signalBars}/5 (${radio.rssiDbm} dBm)", color = Color(0xFFD1DFEC), fontSize = 12.sp)
            Slider(
                value = radio.signalBars.toFloat(),
                onValueChange = { v -> onUpdateRadio { it.copy(signalBars = v.toInt()) } },
                valueRange = 0f..5f,
                steps = 4,
                colors = SliderDefaults.colors(thumbColor = profile.accentColor, activeTrackColor = profile.accentColor),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RadioTechnology.entries.forEach { rat ->
                    ChipButton(
                        label = rat.label,
                        selected = radio.radioTech == rat,
                        accent = profile.accentColor,
                        onClick = { onUpdateRadio { it.copy(radioTech = rat) } },
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ToggleItem("Mobile Data", radio.mobileDataEnabled) { v -> onUpdateRadio { it.copy(mobileDataEnabled = v) } }
                ToggleItem("Wi-Fi", radio.wifiEnabled) { v -> onUpdateRadio { it.copy(wifiEnabled = v) } }
                ToggleItem("Airplane", radio.airplaneMode) { v -> onUpdateRadio { it.copy(airplaneMode = v) } }
                ToggleItem("Roaming", radio.roaming) { v -> onUpdateRadio { it.copy(roaming = v) } }
            }

            HorizontalDivider(color = Color(0xFF212E3D))

            // 4. Incoming Call & SMS Injector
            GroupTitle("4. Inject Incoming Call & SMS", profile.accentColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = callNumber,
                    onValueChange = { callNumber = it },
                    label = { Text("Caller Number", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                )
                Button(
                    onClick = {
                        onInjectIncomingCall(callNumber, null)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E47)),
                ) {
                    Text("Ring Now", color = Color.White, fontSize = 12.sp)
                }
            }

            OutlinedTextField(
                value = smsNumber,
                onValueChange = { smsNumber = it },
                label = { Text("SMS Sender Number", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = smsBody,
                    onValueChange = { smsBody = it },
                    label = { Text("SMS Message Body", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                )
                Button(
                    onClick = {
                        if (smsBody.isNotBlank()) {
                            onInjectIncomingSms(smsNumber, smsBody)
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
                ) {
                    Text("Send SMS", color = Color.White, fontSize = 12.sp)
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun GroupTitle(text: String, accent: Color) {
    Text(
        text = text,
        color = accent,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun ChipButton(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        color = if (selected) Color.Black else Color(0xFFC5D2DF),
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent else Color(0xFF1A2430))
            .border(1.dp, if (selected) accent else Color(0xFF2B3A4B), RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
    )
}

@Composable
private fun ToggleItem(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color(0xFFAAB8C5), fontSize = 10.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
