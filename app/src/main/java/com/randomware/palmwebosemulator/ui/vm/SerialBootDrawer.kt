package com.randomware.palmwebosemulator.ui.vm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.modem.ModemUiState
import com.randomware.palmwebosemulator.core.vm.QmpEventLog
import com.randomware.palmwebosemulator.core.vm.SerialLogLine
import kotlinx.coroutines.launch

/**
 * Live real-time VM diagnostics & interactive console drawer:
 * - Tab 0: UART0 Serial Boot Log & Guest Root Shell (`ttyS0` / `ttyAMA0`)
 * - Tab 1: UART1 3GPP Baseband AT & GSM 03.40 SMS PDU Log (`ttyS1`)
 * - Tab 2: QEMU Machine Protocol (QMP) / HMP Monitor
 */
@Composable
fun SerialBootDrawer(
    serialLines: List<SerialLogLine>,
    serialConnected: Boolean,
    modemState: ModemUiState,
    qmpConnected: Boolean,
    qmpEvents: List<QmpEventLog>,
    onSendSerialLine: (String) -> Unit,
    onSendSerialCtrlC: () -> Unit,
    onClearSerial: () -> Unit,
    onQuickInjectCall: () -> Unit,
    onQuickInjectSms: () -> Unit,
    onExecuteHmpCommand: suspend (String) -> String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = Color(0xF0080C12),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        tonalElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(if (expanded) 470.dp else 300.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E1520))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "VM CONSOLE & HARDWARE LOGS",
                    color = Color(0xFF90CAF9),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (expanded) "Compact" else "Expand", fontSize = 11.sp)
                }
                TextButton(
                    onClick = onClose,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Hide", fontSize = 11.sp)
                }
            }

            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF0E1520),
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            if (serialConnected) "Serial ttyS0 ●" else "Serial ttyS0",
                            fontSize = 11.sp,
                        )
                    },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            "Baseband AT (${modemState.guestConnectedCount})",
                            fontSize = 11.sp,
                        )
                    },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Text(
                            if (qmpConnected) "QMP ●" else "QMP",
                            fontSize = 11.sp,
                        )
                    },
                )
            }

            when (selectedTab) {
                0 -> SerialTabContent(
                    lines = serialLines,
                    onSendLine = onSendSerialLine,
                    onSendCtrlC = onSendSerialCtrlC,
                    onClear = onClearSerial,
                    modifier = Modifier.weight(1f),
                )
                1 -> BasebandAtTabContent(
                    modemState = modemState,
                    onQuickInjectCall = onQuickInjectCall,
                    onQuickInjectSms = onQuickInjectSms,
                    modifier = Modifier.weight(1f),
                )
                else -> QmpMonitorTabContent(
                    events = qmpEvents,
                    onExecuteHmp = onExecuteHmpCommand,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SerialTabContent(
    lines: List<SerialLogLine>,
    onSendLine: (String) -> Unit,
    onSendCtrlC: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var cmdInput by remember { mutableStateOf("") }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (lines.isEmpty()) {
                item {
                    Text(
                        text = "Waiting for QEMU UART0 kernel/serial output...",
                        color = Color(0xFF6B7C93),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
            items(lines, key = { it.id }) { line ->
                val color = when {
                    line.isHostNote -> Color(0xFF64B5F6)
                    line.text.contains("error", ignoreCase = true) ||
                        line.text.contains("panic", ignoreCase = true) ||
                        line.text.contains("fail", ignoreCase = true) -> Color(0xFFFF8A80)
                    line.text.contains("RING") || line.text.contains("+CMT") -> Color(0xFFFFD54F)
                    else -> Color(0xFF80FFB0)
                }
                Text(
                    text = line.text,
                    color = color,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        // Quick guest shell command chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val quickCmds = listOf(
                "uname -a",
                "dmesg | tail -n 15",
                "modem",
                "dial 4085550199",
                "answer",
                "hangup",
                "sms 4085550199 Hello",
                "net",
                "poweroff",
            )
            items(quickCmds) { cmd ->
                FilledTonalButton(
                    onClick = { onSendLine(cmd) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text(cmd, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
            item {
                FilledTonalButton(
                    onClick = onSendCtrlC,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("Ctrl+C", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
            item {
                FilledTonalButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text("Clear", fontSize = 10.sp)
                }
            }
        }

        HorizontalDivider(color = Color(0xFF1F2A38))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("ttyS0 shell command...", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        onSendLine(cmdInput)
                        cmdInput = ""
                    }
                ),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    onSendLine(cmdInput)
                    cmdInput = ""
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Send", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun BasebandAtTabContent(
    modemState: ModemUiState,
    onQuickInjectCall: () -> Unit,
    onQuickInjectSms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(modemState.atTrafficLog.size) {
        if (modemState.atTrafficLog.isNotEmpty()) {
            listState.scrollToItem(modemState.atTrafficLog.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111926))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = "${modemState.carrierName} • ${modemState.rat.label} • Bars:${modemState.signalBars}/5 • Call:${modemState.callState.name}",
                color = Color(0xFFB3E5FC),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = onQuickInjectCall,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(26.dp),
            ) {
                Text("RING", fontSize = 10.sp)
            }
            FilledTonalButton(
                onClick = onQuickInjectSms,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(26.dp),
            ) {
                Text("+CMT SMS", fontSize = 10.sp)
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            items(modemState.atTrafficLog) { entry ->
                val color = when {
                    entry.contains("GUEST->AT") -> Color(0xFF80DEEA)
                    entry.contains("HOST->GUEST") -> Color(0xFFFFD54F)
                    entry.contains("ERROR") || entry.contains("NO CARRIER") -> Color(0xFFFF8A80)
                    else -> Color(0xFFA5D6A7)
                }
                Text(
                    text = entry,
                    color = color,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun QmpMonitorTabContent(
    events: List<QmpEventLog>,
    onExecuteHmp: suspend (String) -> String,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var hmpInput by remember { mutableStateOf("") }
    var lastHmpOutput by remember { mutableStateOf("") }

    LaunchedEffect(events.size) {
        if (events.isNotEmpty()) {
            listState.scrollToItem(events.lastIndex)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (lastHmpOutput.isNotBlank()) {
            Text(
                text = "HMP> $lastHmpOutput",
                color = Color(0xFFFFF59D),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF151E2B))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            items(events) { ev ->
                Text(
                    text = "[${ev.direction}] ${ev.payload}",
                    color = if (ev.direction == "TX") Color(0xFF81D4FA) else Color(0xFFC5E1A5),
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            val hmpPresets = listOf("info status", "info network", "info block", "info snapshots")
            items(hmpPresets) { cmd ->
                FilledTonalButton(
                    onClick = { scope.launch { lastHmpOutput = onExecuteHmp(cmd) } },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text(cmd, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            OutlinedTextField(
                value = hmpInput,
                onValueChange = { hmpInput = it },
                placeholder = { Text("QEMU HMP monitor cmd...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    val cmd = hmpInput.trim()
                    if (cmd.isNotEmpty()) {
                        hmpInput = ""
                        scope.launch { lastHmpOutput = onExecuteHmp(cmd) }
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("Run", fontSize = 12.sp)
            }
        }
    }
}
