package com.randomware.palmwebosemulator.ui.boot

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.boot.BootLogEntry
import com.randomware.palmwebosemulator.core.boot.BootLogLevel
import com.randomware.palmwebosemulator.core.boot.BootStage
import com.randomware.palmwebosemulator.core.boot.BootState
import com.randomware.palmwebosemulator.core.boot.BootViewMode
import com.randomware.palmwebosemulator.core.profile.WebOsProfile

@Composable
fun BootScreen(
    bootState: BootState,
    isPoweredOff: Boolean,
    onSetViewMode: (BootViewMode) -> Unit,
    onTogglePause: () -> Unit,
    onSwitchProfile: (WebOsProfile) -> Unit,
    onRebootNormal: () -> Unit,
    onPowerOn: () -> Unit,
    onFactoryReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profile = bootState.currentProfile
    val listState = rememberLazyListState()

    LaunchedEffect(bootState.logs.size) {
        if (bootState.logs.isNotEmpty()) {
            listState.animateScrollToItem(bootState.logs.lastIndex)
        }
    }

    if (isPoweredOff) {
        PoweredOffScreen(
            profile = profile,
            onPowerOn = onPowerOn,
            onSwitchProfile = onSwitchProfile,
            modifier = modifier,
        )
        return
    }

    if (bootState.stage == BootStage.RECOVERY) {
        RecoveryBootScreen(
            profile = profile,
            logs = bootState.logs,
            onRebootNormal = onRebootNormal,
            onFactoryReset = onFactoryReset,
            modifier = modifier,
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bootloader Mode & Controls bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0D1117))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BootViewMode.entries.forEach { mode ->
                        val selected = bootState.viewMode == mode
                        Text(
                            text = mode.label,
                            color = if (selected) Color.Black else Color(0xFFB4C2D0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) profile.accentColor else Color(0xFF1D242E))
                                .clickable { onSetViewMode(mode) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1D242E))
                        .clickable { onTogglePause() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = if (bootState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "Pause boot",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (bootState.isPaused) "Resume" else "Pause",
                        color = Color.White,
                        fontSize = 11.sp,
                    )
                }
            }

            // Main Boot Area
            when (bootState.viewMode) {
                BootViewMode.SPLASH -> {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        WebOsSplashLogo(
                            profile = profile,
                            stage = bootState.stage,
                            progress = bootState.progress,
                        )
                    }
                }

                BootViewMode.VERBOSE -> {
                    VerboseBootConsole(
                        profile = profile,
                        stage = bootState.stage,
                        progress = bootState.progress,
                        logs = bootState.logs,
                        listState = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }

                BootViewMode.SPLIT -> {
                    Box(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        WebOsSplashLogo(
                            profile = profile,
                            stage = bootState.stage,
                            progress = bootState.progress,
                            compact = true,
                        )
                    }
                    VerboseBootConsole(
                        profile = profile,
                        stage = bootState.stage,
                        progress = bootState.progress,
                        logs = bootState.logs,
                        listState = listState,
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFF202B38)),
                    )
                }
            }

            // Bottom quick profile picker bar during boot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D12))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WebOsProfile.entries.forEach { candidate ->
                    val isCurrent = candidate == profile
                    Text(
                        text = candidate.shortName,
                        fontSize = 11.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCurrent) Color.White else Color(0xFF8A99A8),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCurrent) candidate.accentColor.copy(alpha = 0.35f) else Color(0xFF141A22))
                            .border(
                                width = 1.dp,
                                color = if (isCurrent) candidate.accentColor else Color(0xFF222B38),
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { onSwitchProfile(candidate) }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WebOsSplashLogo(
    profile: WebOsProfile,
    stage: BootStage,
    progress: Float,
    compact: Boolean = false,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bootPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoGlow",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(horizontal = 24.dp),
    ) {
        when (profile) {
            WebOsProfile.PALM_WEBOS_1_4_5, WebOsProfile.PALM_WEBOS_2_1 -> {
                Text(
                    text = "palm",
                    color = profile.bootGlowColor,
                    fontSize = if (compact) 54.sp else 72.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-2).sp,
                    modifier = Modifier.alpha(pulse),
                )
                Text(
                    text = "webOS ${profile.versionNumber}",
                    color = Color(0xFF9CB2C9),
                    fontSize = 14.sp,
                    letterSpacing = 1.5.sp,
                )
            }

            WebOsProfile.HP_WEBOS_3_0_5 -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(if (compact) 84.dp else 112.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    profile.bootGlowColor.copy(alpha = pulse * 0.85f),
                                    Color(0xFF003B66),
                                )
                            )
                        )
                        .border(2.dp, Color(0xFF66D1FF).copy(alpha = pulse), CircleShape),
                ) {
                    Text(
                        text = "hp",
                        color = Color.White,
                        fontSize = if (compact) 42.sp else 56.sp,
                        fontWeight = FontWeight.Bold,
                        fontStyle = FontStyle.Italic,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "HP webOS ${profile.versionNumber}",
                    color = Color(0xFF8CD6FF),
                    fontSize = 14.sp,
                    letterSpacing = 1.2.sp,
                )
            }

            WebOsProfile.OPEN_WEBOS_1_0 -> {
                Text(
                    text = "Open webOS",
                    color = profile.bootGlowColor,
                    fontSize = if (compact) 34.sp else 44.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.alpha(pulse),
                )
                Text(
                    text = "Community Open Source Release ${profile.versionNumber}",
                    color = Color(0xFF89C5C2),
                    fontSize = 12.sp,
                )
            }
        }

        Spacer(Modifier.height(if (compact) 14.dp else 24.dp))

        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(4.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = profile.accentColor,
            trackColor = Color(0xFF1F2A36),
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = "${stage.label} • ${profile.deviceModel} (${profile.deviceCodename})",
            color = Color(0xFF7D8E9F),
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun VerboseBootConsole(
    profile: WebOsProfile,
    stage: BootStage,
    progress: Float,
    logs: List<BootLogEntry>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color(0xFF05080B))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "tty0 :: ${profile.bootloaderName} -> ${profile.kernelRelease.substringBefore(' ')}",
                color = profile.accentColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "${(progress * 100).toInt()}% [${stage.name}]",
                color = Color(0xFF8AA0B5),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(logs, key = { it.id }) { entry ->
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
private fun RecoveryBootScreen(
    profile: WebOsProfile,
    logs: List<BootLogEntry>,
    onRebootNormal: () -> Unit,
    onFactoryReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070A0F))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Usb,
            contentDescription = "USB Recovery",
            tint = Color(0xFFE2E8F0),
            modifier = Modifier.size(74.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "USB Recovery / Novacom Mode",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "${profile.displayName} • ${profile.bootloaderName} (${profile.deviceCodename})",
            color = profile.accentColor,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        )
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0D141D))
                .border(1.dp, Color(0xFF233245), RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            logs.forEach { entry ->
                Text(
                    text = entry.formatLine(),
                    color = Color(0xFF9EE493),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onRebootNormal,
                colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Reboot to webOS")
            }
            OutlinedButton(onClick = onFactoryReset) {
                Text("webOS Doctor Wipe", color = Color(0xFFFF8A80))
            }
        }
    }
}

@Composable
private fun PoweredOffScreen(
    profile: WebOsProfile,
    onPowerOn: () -> Unit,
    onSwitchProfile: (WebOsProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(Color(0xFF141B24))
                .border(2.dp, profile.accentColor, CircleShape)
                .clickable { onPowerOn() },
        ) {
            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = "Power On",
                tint = profile.accentColor,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("Device Powered Off", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Tap power to boot ${profile.displayName}",
            color = Color(0xFF8B9AA8),
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WebOsProfile.entries.forEach { item ->
                val selected = item == profile
                Text(
                    text = item.shortName,
                    color = if (selected) Color.White else Color(0xFF7D8C9C),
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) item.accentColor.copy(alpha = 0.35f) else Color(0xFF121820))
                        .border(1.dp, if (selected) item.accentColor else Color(0xFF232C38), RoundedCornerShape(8.dp))
                        .clickable { onSwitchProfile(item) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}
