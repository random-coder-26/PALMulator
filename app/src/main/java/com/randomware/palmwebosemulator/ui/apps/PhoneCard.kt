package com.randomware.palmwebosemulator.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.ActiveCall
import com.randomware.palmwebosemulator.core.telephony.CallLogEntry
import com.randomware.palmwebosemulator.core.telephony.CallLogType
import com.randomware.palmwebosemulator.core.telephony.CallStatus
import com.randomware.palmwebosemulator.core.telephony.TelephonyUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PhoneCard(
    profile: WebOsProfile,
    telephony: TelephonyUiState,
    directoryContacts: Map<String, String>,
    onDial: (String) -> Unit,
    onAnswer: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleHold: () -> Unit,
    onDtmf: (Char) -> Unit,
    onDismissDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var dialInput by remember { mutableStateOf("") }

    val activeCall = telephony.activeCall

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF10151C)),
    ) {
        if (telephony.diagnosticOverlayVisible) {
            BasebandDiagnosticPanel(
                profile = profile,
                telephony = telephony,
                onClose = onDismissDiagnostics,
            )
            return
        }

        if (activeCall != null) {
            ActiveCallView(
                call = activeCall,
                carrier = telephony.radio.carrierName,
                onAnswer = onAnswer,
                onEndCall = onEndCall,
                onToggleMute = onToggleMute,
                onToggleSpeaker = onToggleSpeaker,
                onToggleHold = onToggleHold,
                onDtmf = onDtmf,
            )
            return
        }

        // Top tabs: Keypad / Call Log / Contacts
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF19222D))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("Dialpad", "Call Log (${telephony.callLogs.size})", "Contacts").forEachIndexed { idx, label ->
                val selected = selectedTab == idx
                Text(
                    text = label,
                    color = if (selected) Color.White else Color(0xFF8CA0B5),
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) profile.accentColor.copy(alpha = 0.45f) else Color.Transparent)
                        .clickable { selectedTab = idx }
                        .padding(vertical = 8.dp),
                )
            }
        }

        when (selectedTab) {
            0 -> DialpadTab(
                dialInput = dialInput,
                hasService = telephony.radio.hasCellularVoice,
                carrierName = telephony.radio.carrierName,
                onAppend = { dialInput = (dialInput + it).take(20) },
                onBackspace = { if (dialInput.isNotEmpty()) dialInput = dialInput.dropLast(1) },
                onClear = { dialInput = "" },
                onCall = {
                    val target = dialInput.ifBlank { "408-555-0199" }
                    onDial(target)
                },
            )

            1 -> CallLogTab(
                logs = telephony.callLogs,
                onDial = onDial,
            )

            2 -> ContactsTab(
                contacts = directoryContacts,
                onDial = onDial,
            )
        }
    }
}

@Composable
private fun DialpadTab(
    dialInput: String,
    hasService: Boolean,
    carrierName: String,
    onAppend: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onCall: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!hasService) {
            Text(
                text = "No Cellular Service — Airplane mode or 0 signal bars (diag code ##33284# still works)",
                color = Color(0xFFFFB74D),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF2D2111))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(6.dp))
        }

        // Number display bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1A232E))
                .border(1.dp, Color(0xFF2B394A), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dialInput.ifEmpty { "Enter number or ##33284#" },
                    color = if (dialInput.isEmpty()) Color(0xFF607387) else Color.White,
                    fontSize = if (dialInput.isEmpty()) 15.sp else 24.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = if (hasService) "$carrierName Ready" else "Emergency / Diag Only",
                    color = Color(0xFF7D90A3),
                    fontSize = 11.sp,
                )
            }
            if (dialInput.isNotEmpty()) {
                IconButton(onClick = onBackspace) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Delete", tint = Color(0xFFAAB8C5))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        val rows = listOf(
            listOf("1" to "", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to "DIAG"),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { (digit, sub) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF283444), Color(0xFF1A232E))
                                    )
                                )
                                .border(1.dp, Color(0xFF334357), RoundedCornerShape(12.dp))
                                .clickable { onAppend(digit) },
                        ) {
                            Text(digit, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            if (sub.isNotEmpty()) {
                                Text(sub, color = Color(0xFF8AA0B5), fontSize = 9.sp, letterSpacing = 1.sp)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onCall,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E47)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Icon(Icons.Default.Call, contentDescription = "Call", tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text("Call", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            if (dialInput.isNotEmpty()) {
                Button(
                    onClick = onClear,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A3544)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(50.dp),
                ) {
                    Text("Clear", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ActiveCallView(
    call: ActiveCall,
    carrier: String,
    onAnswer: () -> Unit,
    onEndCall: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleHold: () -> Unit,
    onDtmf: (Char) -> Unit,
) {
    var showDtmf by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E291C), Color(0xFF0C131A), Color(0xFF0A0D12))
                )
            )
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(carrier.uppercase(), color = Color(0xFF6DD47E), fontSize = 11.sp, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(8.dp))
            Text(call.contactName, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Text(call.number, color = Color(0xFFAAB8C5), fontSize = 14.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(8.dp))
            val statusLabel = when (call.status) {
                CallStatus.INCOMING -> "Incoming Call..."
                CallStatus.DIALING -> "Dialing..."
                CallStatus.ALERTING -> "Ringing..."
                CallStatus.ON_HOLD -> "On Hold (${formatDuration(call.durationSec)})"
                CallStatus.ACTIVE -> formatDuration(call.durationSec)
                else -> call.status.name
            }
            Text(
                text = statusLabel,
                color = if (call.status == CallStatus.ON_HOLD) Color(0xFFFFD166) else Color(0xFF4ADE80),
                fontSize = 16.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            if (call.dtmfEntered.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("DTMF: ${call.dtmfEntered}", color = Color(0xFF7CC6FE), fontFamily = FontFamily.Monospace)
            }
        }

        if (showDtmf) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("123", "456", "789", "*0#").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { ch ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1F2B38))
                                    .clickable { onDtmf(ch) },
                            ) {
                                Text(ch.toString(), color = Color.White, fontSize = 20.sp)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                CallActionToggle("Mute", Icons.Default.MicOff, call.isMuted, onToggleMute)
                CallActionToggle("Speaker", Icons.AutoMirrored.Filled.VolumeUp, call.isSpeakerOn, onToggleSpeaker)
                CallActionToggle("Hold", Icons.Default.Pause, call.status == CallStatus.ON_HOLD, onToggleHold)
                CallActionToggle("Keypad", Icons.Default.Dialpad, showDtmf) { showDtmf = !showDtmf }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (call.status == CallStatus.INCOMING) {
                Button(
                    onClick = onAnswer,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E47)),
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.height(54.dp),
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Answer", fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = onEndCall,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .width(170.dp)
                    .height(54.dp),
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (call.status == CallStatus.INCOMING) "Decline" else "End Call", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CallActionToggle(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (active) Color(0xFF39A0ED) else Color(0xFF1F2B38)),
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color(0xFFC5D2DF), fontSize = 11.sp)
    }
}

@Composable
private fun CallLogTab(
    logs: List<CallLogEntry>,
    onDial: (String) -> Unit,
) {
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
    if (logs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No call history yet", color = Color(0xFF7B8E9F))
        }
        return
    }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(logs, key = { it.id }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF18212C))
                    .clickable { onDial(entry.number) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (icon, tint) = when (entry.type) {
                    CallLogType.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to Color(0xFF4ADE80)
                    CallLogType.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to Color(0xFF60A5FA)
                    CallLogType.MISSED -> Icons.AutoMirrored.Filled.CallMissed to Color(0xFFFF6B6B)
                }
                Icon(icon, contentDescription = entry.type.name, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.contactName, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(
                        "${entry.number} • ${fmt.format(Date(entry.timestampMs))}",
                        color = Color(0xFF8AA0B5),
                        fontSize = 11.sp,
                    )
                }
                Text(
                    text = if (entry.durationSec > 0) formatDuration(entry.durationSec) else entry.type.name,
                    color = Color(0xFFAAB8C5),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun ContactsTab(
    contacts: Map<String, String>,
    onDial: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(contacts.entries.toList()) { (number, name) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF18212C))
                    .clickable { onDial(number) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF284B63)),
                ) {
                    Text(name.first().toString(), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(number, color = Color(0xFF8AA0B5), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                Icon(Icons.Default.Call, contentDescription = "Call", tint = Color(0xFF4ADE80))
            }
        }
    }
}

@Composable
private fun BasebandDiagnosticPanel(
    profile: WebOsProfile,
    telephony: TelephonyUiState,
    onClose: () -> Unit,
) {
    val r = telephony.radio
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090E14))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "##33284# Field Test / Baseband Diagnostics",
            color = profile.accentColor,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        listOf(
            "Modem Daemon" to profile.modemDaemon,
            "Carrier" to r.carrierName,
            "Radio RAT" to r.radioTech.label,
            "Signal RSSI" to "${r.rssiDbm} dBm (${r.signalBars}/5 bars)",
            "IMEI" to r.imei,
            "Mobile Data" to if (r.hasMobileDataConnection) "CONNECTED (${r.ipAddress})" else "DISCONNECTED",
            "Airplane Mode" to if (r.airplaneMode) "ON" else "OFF",
            "WAN Traffic" to "TX ${r.dataTxKb} KB / RX ${r.dataRxKb} KB",
        ).forEach { (k, v) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF121A24), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(k, color = Color(0xFF8DA1B5), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Text(v, color = Color(0xFF9EE493), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("Close Diagnostics")
        }
    }
}

private fun formatDuration(sec: Int): String =
    String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
