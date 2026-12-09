package com.randomware.palmwebosemulator.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.boot.BootLogEntry
import com.randomware.palmwebosemulator.core.boot.BootLogLevel
import com.randomware.palmwebosemulator.core.bus.LunaMessage
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LumberjackTerminalCard(
    profile: WebOsProfile,
    bootLogs: List<BootLogEntry>,
    lunaMessages: List<LunaMessage>,
    terminalLines: List<String>,
    onRunCommand: (String) -> Unit,
    onClearLunaLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070B0F)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF131B24))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("dmesg (${bootLogs.size})", "ls-monitor (${lunaMessages.size})", "luna-send CLI").forEachIndexed { i, title ->
                val active = selectedTab == i
                Text(
                    text = title,
                    color = if (active) Color.Black else Color(0xFF9EB1C3),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) profile.accentColor else Color(0xFF1C2632))
                        .clickable { selectedTab = i }
                        .padding(vertical = 7.dp),
                )
            }
        }

        when (selectedTab) {
            0 -> DmesgTab(bootLogs = bootLogs)
            1 -> LsMonitorTab(messages = lunaMessages, onClear = onClearLunaLog)
            2 -> LunaSendCliTab(
                profile = profile,
                terminalLines = terminalLines,
                onRunCommand = onRunCommand,
            )
        }
    }
}

@Composable
private fun DmesgTab(bootLogs: List<BootLogEntry>) {
    var filter by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val filtered = remember(bootLogs, filter) {
        if (filter.isBlank()) bootLogs
        else bootLogs.filter {
            it.tag.contains(filter, ignoreCase = true) ||
                it.message.contains(filter, ignoreCase = true) ||
                it.stage.label.contains(filter, ignoreCase = true)
        }
    }

    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) listState.scrollToItem(filtered.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            placeholder = { Text("Filter dmesg (e.g. powerd, kernel, modem, LunaSysMgr)", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(filtered, key = { it.id }) { entry ->
                val color = when (entry.level) {
                    BootLogLevel.KERNEL -> Color(0xFF9EE493)
                    BootLogLevel.DAEMON -> Color(0xFF7CC6FE)
                    BootLogLevel.WARN -> Color(0xFFFFD166)
                    BootLogLevel.ERROR -> Color(0xFFFF6B6B)
                    BootLogLevel.SUCCESS -> Color(0xFF4ADE80)
                    BootLogLevel.INFO -> Color(0xFFD1DCE5)
                }
                Text(
                    text = entry.formatLine(),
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
private fun LsMonitorTab(
    messages: List<LunaMessage>,
    onClear: () -> Unit,
) {
    val listState = rememberLazyListState()
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Live Luna Service Bus (ls-hubd)", color = Color(0xFF8AA0B5), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Text(
                text = "Clear",
                color = Color(0xFFFF8A80),
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF28181B))
                    .clickable { onClear() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF101821))
                        .padding(8.dp),
                ) {
                    Text(
                        text = "${fmt.format(Date(msg.timestampMs))} [${msg.sender}] -> ${msg.uri}",
                        color = if (msg.isError) Color(0xFFFF6B6B) else Color(0xFF64DFDF),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "req: ${msg.payload}",
                        color = Color(0xFFAAB8C5),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = "res: ${msg.response}",
                        color = Color(0xFF9EE493),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun LunaSendCliTab(
    profile: WebOsProfile,
    terminalLines: List<String>,
    onRunCommand: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(terminalLines.size) {
        if (terminalLines.isNotEmpty()) listState.scrollToItem(terminalLines.lastIndex)
    }

    val quickCommands = listOf(
        "help",
        "uname -a",
        "battery",
        "radio",
        "ls-services",
        "luna-send luna://com.palm.systemservice/osInfo '{}'",
    )

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            quickCommands.forEach { cmd ->
                Text(
                    text = cmd.take(24),
                    color = Color(0xFFC5D7E8),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF182430))
                        .clickable { onRunCommand(cmd) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF04070A))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(terminalLines) { line ->
                Text(
                    text = line,
                    color = if (line.startsWith("root@")) profile.accentColor else Color(0xFF9EE493),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("luna-send luna://com.palm.power/batteryStatus '{}'", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
            )
            IconButton(
                onClick = {
                    val trimmed = input.trim()
                    if (trimmed.isNotEmpty()) {
                        onRunCommand(trimmed)
                        input = ""
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Execute", tint = profile.accentColor)
            }
        }
    }
}
