package com.randomware.palmwebosemulator.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.power.PowerUiState
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import java.util.Locale

@Composable
fun DevicePowerCard(
    profile: WebOsProfile,
    power: PowerUiState,
    imei: String,
    onSwitchProfile: (WebOsProfile) -> Unit,
    onSetChargeSource: (ChargeSource) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onSetTimeoutSec: (Int) -> Unit,
    onSetExhibitionEnabled: (Boolean) -> Unit,
    onLaunchExhibitionNow: () -> Unit,
    onReboot: () -> Unit,
    onRebootRecovery: () -> Unit,
    onShutdown: () -> Unit,
    onFactoryReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E141B))
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // OS Version & Device Identity
        SectionCard(title = "Device Info (${profile.vendor})") {
            InfoRow("Operating System", profile.displayName, profile.accentColor)
            InfoRow("Device Model", "${profile.deviceModel} (${profile.deviceCodename})")
            InfoRow("Kernel", profile.kernelRelease)
            InfoRow("SoC / RAM", "${profile.socInfo} • ${profile.ramMb}MB")
            InfoRow("Framework", profile.frameworkName)
            InfoRow("Init / Modem", "${profile.initSystem} / ${profile.modemDaemon}")
            InfoRow("IMEI", imei)
            InfoRow("Uptime", "${power.uptimeSeconds / 60}m ${power.uptimeSeconds % 60}s")
        }

        // Switch pre-LG webOS version
        SectionCard(title = "Switch Pre-LG webOS Version (Cold Reboot)") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WebOsProfile.entries.forEach { candidate ->
                    val selected = candidate == profile
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) candidate.accentColor.copy(alpha = 0.25f) else Color(0xFF18222D))
                            .border(
                                1.dp,
                                if (selected) candidate.accentColor else Color(0xFF283544),
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onSwitchProfile(candidate) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(candidate.displayName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${candidate.deviceModel} • ${candidate.frameworkName}", color = Color(0xFF91A4B7), fontSize = 11.sp)
                        }
                        Text(
                            text = if (selected) "ACTIVE" else "BOOT",
                            color = if (selected) candidate.accentColor else Color(0xFFAAB8C5),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Power & Battery Telemetry
        SectionCard(title = "Power Management (powerd / nyx)") {
            InfoRow(
                "Battery",
                "${power.batteryPercentInt}% (${if (power.isCharging) "Charging via ${power.chargeSource.label}" else "Discharging"})",
                if (power.batteryPercentInt <= 15) Color(0xFFFF6B6B) else Color(0xFF4ADE80),
            )
            InfoRow("Voltage / Temp", "${power.voltageMv} mV • ${String.format(Locale.US, "%.1f", power.temperatureC)} °C")
            InfoRow("Current Draw", "${power.estimatedDrainMa} mA (${power.drainMultiplier}x sim rate)")
            InfoRow("Power State", power.powerState.label)

            Spacer(Modifier.height(6.dp))
            Text("Power / Dock Source", color = Color(0xFF9EB1C3), fontSize = 12.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ChargeSource.entries.forEach { src ->
                    val active = power.chargeSource == src
                    Text(
                        text = when (src) {
                            ChargeSource.NONE -> "Battery"
                            ChargeSource.USB -> "USB"
                            ChargeSource.AC -> "AC"
                            ChargeSource.TOUCHSTONE -> "Touchstone"
                        },
                        color = if (active) Color.Black else Color(0xFFB7C5D3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) profile.accentColor else Color(0xFF1D2835))
                            .clickable { onSetChargeSource(src) }
                            .padding(vertical = 8.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Screen Brightness (${(power.screenBrightness * 100).toInt()}%)", color = Color(0xFF9EB1C3), fontSize = 12.sp)
            Slider(
                value = power.screenBrightness,
                onValueChange = onSetBrightness,
                valueRange = 0.15f..1f,
                colors = SliderDefaults.colors(thumbColor = profile.accentColor, activeTrackColor = profile.accentColor),
            )

            Text("Auto-Sleep Timeout (${power.screenTimeoutSec}s)", color = Color(0xFF9EB1C3), fontSize = 12.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(15, 30, 60, 120, 300).forEach { sec ->
                    val selected = power.screenTimeoutSec == sec
                    Text(
                        text = "${sec}s",
                        color = if (selected) Color.Black else Color(0xFFB7C5D3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) profile.accentColor else Color(0xFF1D2835))
                            .clickable { onSetTimeoutSec(sec) }
                            .padding(vertical = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Exhibition Mode on Touchstone", color = Color.White, fontSize = 13.sp)
                    Text(
                        if (profile.supportsExhibition) "Auto-launch ambient clock when docked"
                        else "Native Exhibition added in webOS 2.1+ (still previewable)",
                        color = Color(0xFF8AA0B5),
                        fontSize = 11.sp,
                    )
                }
                Switch(checked = power.exhibitionEnabled, onCheckedChange = onSetExhibitionEnabled)
            }

            OutlinedButton(
                onClick = onLaunchExhibitionNow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Preview Exhibition Mode Now", color = profile.accentColor)
            }
        }

        // System Actions
        SectionCard(title = "Power & Recovery Actions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onReboot,
                    colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Restart", color = Color.White, fontSize = 12.sp)
                }
                Button(
                    onClick = onRebootRecovery,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B3847)),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("USB Recovery", color = Color.White, fontSize = 12.sp)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onShutdown,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Power Off", color = Color(0xFFFFB74D), fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onFactoryReset,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("webOS Doctor Wipe", color = Color(0xFFFF6B6B), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF151E28))
            .border(1.dp, Color(0xFF243242), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, color = Color(0xFFD5E3F0), fontWeight = FontWeight.Bold, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = Color(0xFFE4EEF7)) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color(0xFF8AA0B5), fontSize = 12.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
    }
}
