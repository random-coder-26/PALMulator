package com.randomware.palmwebosemulator.ui.luna

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellular4Bar
import androidx.compose.material.icons.filled.SignalCellularOff
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.CardType
import com.randomware.palmwebosemulator.EmulatorViewModel
import com.randomware.palmwebosemulator.ShellUiState
import com.randomware.palmwebosemulator.WebOsCard
import com.randomware.palmwebosemulator.WebOsNotification
import com.randomware.palmwebosemulator.core.apps.CustomWebOsApp
import com.randomware.palmwebosemulator.core.boot.BootState
import com.randomware.palmwebosemulator.core.bus.LunaMessage
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.power.PowerState
import com.randomware.palmwebosemulator.core.power.PowerUiState
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.ActiveCall
import com.randomware.palmwebosemulator.core.telephony.CallStatus
import com.randomware.palmwebosemulator.core.telephony.TelephonyUiState
import com.randomware.palmwebosemulator.ui.apps.AppStudioCard
import com.randomware.palmwebosemulator.ui.apps.BrowserCard
import com.randomware.palmwebosemulator.ui.apps.CustomWebAppCard
import com.randomware.palmwebosemulator.ui.apps.DevicePowerCard
import com.randomware.palmwebosemulator.ui.apps.LumberjackTerminalCard
import com.randomware.palmwebosemulator.ui.apps.MessagingCard
import com.randomware.palmwebosemulator.ui.apps.PhoneCard
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun LunaShellScreen(
    vm: EmulatorViewModel,
    shell: ShellUiState,
    power: PowerUiState,
    telephony: TelephonyUiState,
    bootState: BootState,
    lunaMessages: List<LunaMessage>,
    modifier: Modifier = Modifier,
) {
    val profile = shell.profile
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val dimOverlayAlpha = when {
        power.powerState == PowerState.DIMMED -> 0.55f
        else -> (1f - power.screenBrightness).coerceIn(0f, 0.65f) * 0.6f
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Main Fullscreen Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(profile.wallpaperTop, profile.wallpaperMid, profile.wallpaperBottom)
                    )
                ),
        ) {
            if (power.powerState == PowerState.SUSPENDED) {
                SuspendedOledScreen(
                    unreadCount = shell.notifications.size,
                    chargeSource = power.chargeSource,
                    batteryPct = power.batteryPercentInt,
                    onWake = { vm.powerService.wakeDevice() },
                )
            } else if (power.isInExhibitionMode) {
                ExhibitionModeScreen(
                    profile = profile,
                    power = power,
                    nowMs = nowMs,
                    notifications = shell.notifications,
                    onExit = { vm.powerService.setExhibitionModeActive(false) },
                )
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Authentic webOS Top Bar
                    WebOsTopBar(
                        profile = profile,
                        power = power,
                        telephony = telephony,
                        nowMs = nowMs,
                        onTapStatus = { vm.toggleStatusPopover() },
                        onTapActiveCall = { vm.openCard(CardType.Phone) },
                    )

                    // Workspace: Either Focused Card OR Card View Desktop
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        val focused = shell.focusedCard
                        if (focused != null) {
                            FocusedCardHost(
                                card = focused,
                                vm = vm,
                                shell = shell,
                                power = power,
                                telephony = telephony,
                                bootState = bootState,
                                lunaMessages = lunaMessages,
                            )
                        } else {
                            CardViewDesktop(
                                profile = profile,
                                shell = shell,
                                telephony = telephony,
                                onJustTypeChange = { vm.setJustTypeQuery(it) },
                                onOpenCard = { vm.openCard(it) },
                                onFocusCard = { vm.focusCard(it) },
                                onDismissCard = { vm.dismissCard(it) },
                                onToggleLauncher = { vm.toggleLauncher() },
                                onDialContact = { num ->
                                    vm.telephonyService.placeOutgoingCall(num)
                                    vm.openCard(CardType.Phone)
                                },
                                onOpenSms = { num -> vm.openSmsThread(num) },
                            )
                        }

                        // App Launcher Overlay
                        androidx.compose.animation.AnimatedVisibility(
                            visible = shell.launcherOpen,
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut(),
                        ) {
                            AppLauncherDrawer(
                                profile = profile,
                                customApps = shell.customApps,
                                onOpenCard = { vm.openCard(it) },
                                onClose = { vm.toggleLauncher(false) },
                            )
                        }

                        // Top-right System Status Popover
                        androidx.compose.animation.AnimatedVisibility(
                            visible = shell.statusPopoverOpen,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.TopEnd),
                        ) {
                            StatusMenuPopover(
                                profile = profile,
                                power = power,
                                telephony = telephony,
                                ringerMuted = shell.ringerMuted,
                                onToggleWifi = { vm.telephonyService.updateRadio { it.copy(wifiEnabled = !it.wifiEnabled) } },
                                onToggleData = { vm.telephonyService.updateRadio { it.copy(mobileDataEnabled = !it.mobileDataEnabled) } },
                                onToggleAirplane = { vm.telephonyService.updateRadio { it.copy(airplaneMode = !it.airplaneMode) } },
                                onToggleRinger = { vm.toggleRingerMuted() },
                                onBrightnessChange = { vm.setScreenBrightness(it) },
                                onOpenPowerSettings = { vm.openCard(CardType.DevicePower) },
                                onClose = { vm.toggleStatusPopover(false) },
                            )
                        }

                        // Expandable Notification Dashboard (bottom-anchored above gesture bar)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = shell.dashboardExpanded,
                            enter = slideInVertically { it } + fadeIn(),
                            exit = slideOutVertically { it } + fadeOut(),
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            NotificationDashboardTray(
                                notifications = shell.notifications,
                                onOpen = { vm.openNotification(it) },
                                onDismiss = { vm.dismissNotification(it.id) },
                                onClearAll = { vm.clearAllNotifications() },
                                onClose = { vm.toggleDashboard(false) },
                            )
                        }

                        // Slim webOS Notification Banner Toast
                        val banner = shell.activeBanner
                        if (banner != null && !shell.dashboardExpanded) {
                            NotificationBannerStrip(
                                notification = banner,
                                accent = profile.accentColor,
                                onClick = { vm.openNotification(banner) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Incoming Call Modal Overlay (wakes above everything)
            val incoming = telephony.activeCall?.takeIf { it.status == CallStatus.INCOMING }
            if (incoming != null && power.powerState != PowerState.SUSPENDED) {
                IncomingCallOverlay(
                    call = incoming,
                    carrier = telephony.radio.carrierName,
                    onAnswer = {
                        vm.telephonyService.answerIncomingCall()
                        vm.openCard(CardType.Phone)
                    },
                    onDecline = { vm.telephonyService.ignoreIncomingCall() },
                    onReplySms = {
                        vm.telephonyService.ignoreIncomingCall("Can't talk right now, I'll call you back.")
                    },
                )
            }

            // Hardware Power Button Long-Press Dialog
            if (power.powerMenuVisible) {
                PowerMenuDialog(
                    airplaneMode = telephony.radio.airplaneMode,
                    onToggleAirplane = {
                        vm.telephonyService.updateRadio { it.copy(airplaneMode = !it.airplaneMode) }
                        vm.powerService.setPowerMenuVisible(false)
                    },
                    onRestart = {
                        vm.powerService.setPowerMenuVisible(false)
                        vm.rebootDevice()
                    },
                    onRecovery = {
                        vm.powerService.setPowerMenuVisible(false)
                        vm.rebootDevice(recoveryMode = true)
                    },
                    onPowerOff = {
                        vm.powerService.setPowerMenuVisible(false)
                        vm.initiateShutdown("Power menu shutdown")
                    },
                    onDismiss = { vm.powerService.setPowerMenuVisible(false) },
                )
            }

            // Brightness / Dim overlay
            if (dimOverlayAlpha > 0.01f && power.powerState != PowerState.SUSPENDED) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimOverlayAlpha)),
                )
            }
        }

        // Slim Virtual Capacitive Gesture Bar (Full-screen viewport design)
        VirtualGestureBar(
            profile = profile,
            hasNotifications = shell.hasUnreadNotifications,
            notificationCount = shell.notifications.size,
            isSuspended = power.powerState == PowerState.SUSPENDED,
            onSwipeBack = { vm.onGestureBack() },
            onSwipeUpOrTapCenter = {
                if (power.powerState == PowerState.SUSPENDED) {
                    vm.powerService.wakeDevice()
                } else {
                    vm.enterCardView()
                }
            },
            onSwipeNextCard = { vm.onGestureNextCard() },
            onTapNotifications = { vm.toggleDashboard() },
            onPowerShortPress = { vm.powerService.onPowerButtonShortPress() },
            onPowerLongPress = { vm.powerService.setPowerMenuVisible(true) },
            onOpenHostInjector = { vm.setHostSheetOpen(true) },
        )
    }
}

@Composable
private fun WebOsTopBar(
    profile: WebOsProfile,
    power: PowerUiState,
    telephony: TelephonyUiState,
    nowMs: Long,
    onTapStatus: () -> Unit,
    onTapActiveCall: () -> Unit,
) {
    val timeText = remember(nowMs) { SimpleDateFormat("h:mm a", Locale.US).format(Date(nowMs)) }
    val radio = telephony.radio
    val activeCall = telephony.activeCall

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(profile.topBarColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left: Carrier + OS Short Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (radio.airplaneMode) "Airplane" else radio.carrierName,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!radio.airplaneMode && radio.radioTech.badge.isNotEmpty() && radio.mobileDataEnabled && radio.signalBars > 0) {
                    Text(
                        text = if (radio.roaming) "${radio.radioTech.badge} R" else radio.radioTech.badge,
                        color = if (radio.activeDataTransfer) Color(0xFF4ADE80) else profile.accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = profile.shortName,
                    color = Color(0xFF8CA0B5),
                    fontSize = 10.sp,
                )
            }

            // Center: Clock
            Text(
                text = timeText,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )

            // Right: Status icons (tap for popover)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onTapStatus() }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                if (radio.airplaneMode) {
                    Icon(Icons.Default.AirplanemodeActive, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(14.dp))
                } else {
                    if (radio.wifiEnabled) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFF90E0EF), modifier = Modifier.size(14.dp))
                    }
                    Icon(
                        imageVector = if (radio.signalBars > 0) Icons.Default.SignalCellular4Bar else Icons.Default.SignalCellularOff,
                        contentDescription = null,
                        tint = if (radio.signalBars > 0) Color.White else Color(0xFFFF6B6B),
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (power.chargeSource == ChargeSource.TOUCHSTONE) {
                    Icon(Icons.Default.Dock, contentDescription = null, tint = profile.accentColor, modifier = Modifier.size(14.dp))
                }
                Icon(
                    imageVector = if (power.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                    contentDescription = null,
                    tint = when {
                        power.isCharging -> Color(0xFF4ADE80)
                        power.batteryPercentInt <= 15 -> Color(0xFFFF6B6B)
                        else -> Color.White
                    },
                    modifier = Modifier.size(14.dp),
                )
                Text("${power.batteryPercentInt}%", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        if (activeCall != null && activeCall.status != CallStatus.INCOMING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1F7A38))
                    .clickable { onTapActiveCall() }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active Call: ${activeCall.contactName} (${activeCall.status.name})",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = String.format(Locale.US, "%02d:%02d • Tap to return", activeCall.durationSec / 60, activeCall.durationSec % 60),
                    color = Color(0xFFD7FFE0),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun CardViewDesktop(
    profile: WebOsProfile,
    shell: ShellUiState,
    telephony: TelephonyUiState,
    onJustTypeChange: (String) -> Unit,
    onOpenCard: (CardType) -> Unit,
    onFocusCard: (String) -> Unit,
    onDismissCard: (String) -> Unit,
    onToggleLauncher: () -> Unit,
    onDialContact: (String) -> Unit,
    onOpenSms: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Just Type Bar (HP webOS 3.0.5 / Palm webOS 2.1 / Open webOS)
        if (profile.supportsJustType) {
            OutlinedTextField(
                value = shell.justTypeQuery,
                onValueChange = onJustTypeChange,
                placeholder = { Text("Just type...", color = Color(0xFFAAB8C5), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = profile.accentColor) },
                trailingIcon = {
                    if (shell.justTypeQuery.isNotEmpty()) {
                        IconButton(onClick = { onJustTypeChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color.White)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .padding(bottom = 8.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xAA0C131C),
                    unfocusedContainerColor = Color(0x880C131C),
                    focusedBorderColor = profile.accentColor,
                    unfocusedBorderColor = Color(0x55FFFFFF),
                ),
            )
        }

        if (profile.supportsJustType && shell.justTypeQuery.isNotBlank()) {
            JustTypeResults(
                query = shell.justTypeQuery,
                customApps = shell.customApps,
                onOpenCard = {
                    onJustTypeChange("")
                    onOpenCard(it)
                },
                onDial = {
                    onJustTypeChange("")
                    onDialContact(it)
                },
                onSms = {
                    onJustTypeChange("")
                    onOpenSms(it)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(0.9f),
            )
        } else {
            // Card Deck / Stacks
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (shell.openCards.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    ) {
                        Text(
                            text = profile.displayName,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Light,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${profile.deviceModel} • ${if (profile.supportsCardStacks) "Card Stacks Ready" else "Classic Card Multitasking"}",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Launch an app from the Quick Launch bar below, flick cards upward to close, or tap the wrench on the Gesture Bar to inject calls, SMS, radio & Touchstone.",
                            color = Color(0xFFAEC2D6),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    val stackCounts = remember(shell.openCards) {
                        shell.openCards.groupingBy { it.type.stackKey }.eachCount()
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(shell.openCards, key = { it.id }) { card ->
                            val stackSize = if (profile.supportsCardStacks) stackCounts[card.type.stackKey] ?: 1 else 1
                            SwipeableWebOsCardPreview(
                                card = card,
                                stackSize = stackSize,
                                telephony = telephony,
                                onTap = { onFocusCard(card.id) },
                                onDismiss = { onDismissCard(card.id) },
                            )
                        }
                    }
                }
            }
        }

        // Quick Launch Wave Bar
        QuickLaunchBar(
            profile = profile,
            unreadSms = telephony.unreadSmsCount,
            onOpenCard = onOpenCard,
            onToggleLauncher = onToggleLauncher,
        )
    }
}

@Composable
private fun SwipeableWebOsCardPreview(
    card: WebOsCard,
    stackSize: Int,
    telephony: TelephonyUiState,
    onTap: () -> Unit,
    onDismiss: () -> Unit,
) {
    var offsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .offset { IntOffset(0, offsetY.roundToInt()) }
            .width(220.dp)
            .height(310.dp)
            .pointerInput(card.id) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (offsetY < -110f) {
                            onDismiss()
                        } else {
                            offsetY = 0f
                        }
                    },
                    onDragCancel = { offsetY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        val next = offsetY + dragAmount
                        if (next < 40f) offsetY = next
                    },
                )
            },
    ) {
        // Card stack backing plate for HP webOS / Open webOS / webOS 2.1
        if (stackSize > 1) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(x = 8.dp, y = (-8).dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1D2936).copy(alpha = 0.72f))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(18.dp)),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF111821))
                .border(1.5.dp, Color(card.accentHex).copy(alpha = 0.75f), RoundedCornerShape(18.dp))
                .clickable { onTap() },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(card.accentHex).copy(alpha = 0.25f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(card.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (stackSize > 1) "Stack ($stackSize) • ${card.subtitle}" else card.subtitle,
                        color = Color(0xFFB4C5D6),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close card",
                    tint = Color(0xFFD0DCE8),
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onDismiss() },
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = iconForCardType(card.type),
                        contentDescription = null,
                        tint = Color(card.accentHex),
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    val liveSummary = when (card.type) {
                        CardType.Phone -> telephony.activeCall?.let { "In call: ${it.contactName}" } ?: "${telephony.callLogs.size} recent calls"
                        CardType.Messaging -> "${telephony.smsMessages.size} SMS messages"
                        CardType.Browser -> if (telephony.radio.hasAnyInternet) "Online (${telephony.radio.carrierName})" else "Offline"
                        CardType.DevicePower -> "Power, OS & Exhibition"
                        CardType.Terminal -> "dmesg • ls-monitor • luna-send"
                        CardType.AppStudio -> "Mojo/Enyo HTML5 Builder"
                        is CardType.CustomWebApp -> "Running Mojo/Enyo WebApp"
                    }
                    Text(liveSummary, color = Color(0xFFAAB8C5), fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }

            Text(
                text = "Swipe up to close • Tap to focus",
                color = Color(0xFF6B7F94),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun FocusedCardHost(
    card: WebOsCard,
    vm: EmulatorViewModel,
    shell: ShellUiState,
    power: PowerUiState,
    telephony: TelephonyUiState,
    bootState: BootState,
    lunaMessages: List<LunaMessage>,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0E141B))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp)),
    ) {
        // Slim card window bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF151E28))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(card.title, color = Color(0xFFD5E3F0), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Cards",
                    color = shell.profile.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { vm.enterCardView() },
                )
                Text(
                    text = "Close",
                    color = Color(0xFFFF8A80),
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { vm.dismissCard(card.id) },
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val type = card.type) {
                CardType.Phone -> PhoneCard(
                    profile = shell.profile,
                    telephony = telephony,
                    directoryContacts = vm.telephonyService.directoryContacts,
                    onDial = { vm.telephonyService.placeOutgoingCall(it) },
                    onAnswer = { vm.telephonyService.answerIncomingCall() },
                    onEndCall = { vm.telephonyService.endCall() },
                    onToggleMute = { vm.telephonyService.toggleMute() },
                    onToggleSpeaker = { vm.telephonyService.toggleSpeaker() },
                    onToggleHold = { vm.telephonyService.toggleHold() },
                    onDtmf = { vm.telephonyService.sendDtmfTone(it) },
                    onDismissDiagnostics = { vm.telephonyService.setDiagnosticOverlayVisible(false) },
                )

                CardType.Messaging -> MessagingCard(
                    profile = shell.profile,
                    telephony = telephony,
                    activeThreadNumber = shell.activeSmsThreadNumber,
                    onSelectThread = { vm.setActiveSmsThread(it) },
                    onSendSms = { to, body -> vm.telephonyService.sendSms(to, body) },
                    onRetrySms = { vm.telephonyService.retrySms(it) },
                    onCallNumber = { num ->
                        vm.telephonyService.placeOutgoingCall(num)
                        vm.openCard(CardType.Phone)
                    },
                )

                CardType.Browser -> BrowserCard(
                    profile = shell.profile,
                    radio = telephony.radio,
                    onRecordDataUsage = { tx, rx -> vm.telephonyService.recordDataTransfer(tx, rx) },
                )

                CardType.DevicePower -> DevicePowerCard(
                    profile = shell.profile,
                    power = power,
                    imei = telephony.radio.imei,
                    onSwitchProfile = { vm.switchOsProfile(it) },
                    onSetChargeSource = { vm.setChargeSource(it) },
                    onSetBrightness = { vm.setScreenBrightness(it) },
                    onSetTimeoutSec = { vm.setScreenTimeoutSec(it) },
                    onSetExhibitionEnabled = { vm.setExhibitionEnabled(it) },
                    onLaunchExhibitionNow = { vm.powerService.setExhibitionModeActive(true) },
                    onReboot = { vm.rebootDevice() },
                    onRebootRecovery = { vm.rebootDevice(recoveryMode = true) },
                    onShutdown = { vm.initiateShutdown("Device Info shutdown") },
                    onFactoryReset = { vm.factoryResetWebOsDoctor() },
                )

                CardType.Terminal -> LumberjackTerminalCard(
                    profile = shell.profile,
                    bootLogs = bootState.logs,
                    lunaMessages = lunaMessages,
                    terminalLines = shell.terminalOutputLines,
                    onRunCommand = { vm.runTerminalCommand(it) },
                    onClearLunaLog = { vm.bus.clearLog() },
                )

                CardType.AppStudio -> AppStudioCard(
                    profile = shell.profile,
                    customApps = shell.customApps,
                    onLaunchApp = { app -> vm.openCard(CardType.CustomWebApp(app.id)) },
                    onSaveApp = { app -> vm.saveCustomWebApp(app) },
                    onDeleteApp = { id -> vm.deleteCustomWebApp(id) },
                )

                is CardType.CustomWebApp -> {
                    val customApp = shell.customApps.firstOrNull { it.id == type.customAppId }
                    if (customApp != null) {
                        CustomWebAppCard(
                            app = customApp,
                            profile = shell.profile,
                            onLunaCall = { uri, payload, sender -> vm.handleWebAppLunaCall(uri, payload, sender) },
                            onBanner = { title, message -> vm.handleWebAppBanner(title, message) },
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Custom app not found", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLaunchBar(
    profile: WebOsProfile,
    unreadSms: Int,
    onOpenCard: (CardType) -> Unit,
    onToggleLauncher: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x990A1018))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockIcon(Icons.Default.Call, "Phone", Color(0xFF34C759)) { onOpenCard(CardType.Phone) }
        DockIcon(
            Icons.Default.Message,
            "SMS",
            Color(0xFF4CA9DF),
            badge = unreadSms.takeIf { it > 0 }?.toString(),
        ) { onOpenCard(CardType.Messaging) }
        DockIcon(Icons.Default.Public, "Web", Color(0xFF2EC4B6)) { onOpenCard(CardType.Browser) }
        DockIcon(Icons.Default.Terminal, "Logs", Color(0xFF38B000)) { onOpenCard(CardType.Terminal) }
        DockIcon(Icons.Default.Code, "Studio", Color(0xFFFF9F1C)) { onOpenCard(CardType.AppStudio) }
        DockIcon(Icons.Default.Apps, "All", profile.accentColor) { onToggleLauncher() }
    }
}

@Composable
private fun DockIcon(
    icon: ImageVector,
    label: String,
    tint: Color,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() },
    ) {
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.22f))
                    .border(1.dp, tint.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
            ) {
                Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            if (badge != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE53935)),
                ) {
                    Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color(0xFFD0DCE8), fontSize = 10.sp)
    }
}

@Composable
private fun AppLauncherDrawer(
    profile: WebOsProfile,
    customApps: List<CustomWebOsApp>,
    onOpenCard: (CardType) -> Unit,
    onClose: () -> Unit,
) {
    val builtIns = listOf(
        Triple("Phone", Icons.Default.Call, CardType.Phone to Color(0xFF34C759)),
        Triple("Messaging", Icons.Default.Message, CardType.Messaging to Color(0xFF4CA9DF)),
        Triple(profile.browserName, Icons.Default.Public, CardType.Browser to Color(0xFF2EC4B6)),
        Triple("Device & Power", Icons.Default.Settings, CardType.DevicePower to Color(0xFF8E9AAF)),
        Triple("Lumberjack", Icons.Default.Terminal, CardType.Terminal to Color(0xFF38B000)),
        Triple("App Studio", Icons.Default.Code, CardType.AppStudio to Color(0xFFFF9F1C)),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE080D14))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${profile.shortName} Launcher", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
            }
        }

        Spacer(Modifier.height(8.dp))
        Text("SYSTEM APPS", color = profile.accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.height(190.dp),
        ) {
            items(builtIns) { item ->
                val label = item.first
                val icon = item.second
                val cardType = item.third.first
                val tint = item.third.second
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onOpenCard(cardType) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(tint.copy(alpha = 0.25f))
                            .border(1.dp, tint, RoundedCornerShape(14.dp)),
                    ) {
                        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(label, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("CUSTOM HTML5 WEBOS APPS (${customApps.size})", color = profile.accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(customApps, key = { it.id }) { app ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onOpenCard(CardType.CustomWebApp(app.id)) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(app.iconColorHex)),
                    ) {
                        Text(app.iconGlyph, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(app.title, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun JustTypeResults(
    query: String,
    customApps: List<CustomWebOsApp>,
    onOpenCard: (CardType) -> Unit,
    onDial: (String) -> Unit,
    onSms: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val q = query.trim().lowercase()
    LazyColumn(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xDD0D141D))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val actions = listOf(
            "Launch Phone" to CardType.Phone,
            "Launch Messaging" to CardType.Messaging,
            "Launch Browser" to CardType.Browser,
            "Open Device & Power" to CardType.DevicePower,
            "Open Lumberjack / dmesg" to CardType.Terminal,
            "Open Mojo/Enyo Studio" to CardType.AppStudio,
        ).filter { it.first.lowercase().contains(q) }

        items(actions) { (label, cardType) ->
            Text(
                text = label,
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A2533))
                    .clickable { onOpenCard(cardType) }
                    .padding(12.dp),
            )
        }

        items(customApps.filter { it.title.lowercase().contains(q) || it.appId.lowercase().contains(q) }) { app ->
            Text(
                text = "Run HTML5 App: ${app.title}",
                color = Color(0xFF64DFDF),
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A2533))
                    .clickable { onOpenCard(CardType.CustomWebApp(app.id)) }
                    .padding(12.dp),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onDial(query) }, modifier = Modifier.weight(1f)) {
                    Text("Call \"$query\"", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { onSms(query) }, modifier = Modifier.weight(1f)) {
                    Text("Text \"$query\"", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun StatusMenuPopover(
    profile: WebOsProfile,
    power: PowerUiState,
    telephony: TelephonyUiState,
    ringerMuted: Boolean,
    onToggleWifi: () -> Unit,
    onToggleData: () -> Unit,
    onToggleAirplane: () -> Unit,
    onToggleRinger: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onOpenPowerSettings: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(top = 6.dp, end = 8.dp)
            .width(265.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF5121A24))
            .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Device Status", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("Close", color = profile.accentColor, fontSize = 11.sp, modifier = Modifier.clickable { onClose() })
        }
        PopoverSwitch("Wi-Fi", telephony.radio.wifiEnabled, onToggleWifi)
        PopoverSwitch("Mobile Data (${telephony.radio.radioTech.badge.ifEmpty { "OFF" }})", telephony.radio.mobileDataEnabled, onToggleData)
        PopoverSwitch("Airplane Mode", telephony.radio.airplaneMode, onToggleAirplane)
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onToggleRinger() },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ringer", color = Color(0xFFD1DFEC), fontSize = 12.sp)
            Icon(
                imageVector = if (ringerMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                contentDescription = null,
                tint = if (ringerMuted) Color(0xFFFF8A80) else Color(0xFF4ADE80),
            )
        }
        Text("Brightness (${(power.screenBrightness * 100).toInt()}%)", color = Color(0xFFAAB8C5), fontSize = 11.sp)
        Slider(
            value = power.screenBrightness,
            onValueChange = onBrightnessChange,
            valueRange = 0.15f..1f,
            colors = SliderDefaults.colors(thumbColor = profile.accentColor, activeTrackColor = profile.accentColor),
        )
        Button(
            onClick = onOpenPowerSettings,
            colors = ButtonDefaults.buttonColors(containerColor = profile.accentColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Power & OS Settings", color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PopoverSwitch(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color(0xFFD1DFEC), fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun NotificationBannerStrip(
    notification: WebOsNotification,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xEE0C131C))
            .border(1.dp, accent, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Default.Notifications, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(notification.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            Text(notification.body, color = Color(0xFFC4D3E0), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NotificationDashboardTray(
    notifications: List<WebOsNotification>,
    onOpen: (WebOsNotification) -> Unit,
    onDismiss: (WebOsNotification) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.48f)
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Color(0xF50E151E))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("webOS Dashboard (${notifications.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (notifications.isNotEmpty()) {
                    Text("Clear All", color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.clickable { onClearAll() })
                }
                Text("Close", color = Color(0xFF7CC6FE), fontSize = 12.sp, modifier = Modifier.clickable { onClose() })
            }
        }
        Spacer(Modifier.height(8.dp))
        if (notifications.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No unread notifications", color = Color(0xFF7D90A3), fontSize = 13.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notifications, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF182330))
                            .clickable { onOpen(item) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(item.body, color = Color(0xFFAAB8C5), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onDismiss(item) }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color(0xFF8AA0B5), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExhibitionModeScreen(
    profile: WebOsProfile,
    power: PowerUiState,
    nowMs: Long,
    notifications: List<WebOsNotification>,
    onExit: () -> Unit,
) {
    val timeStr = remember(nowMs) { SimpleDateFormat("h:mm", Locale.US).format(Date(nowMs)) }
    val dateStr = remember(nowMs) { SimpleDateFormat("EEEE, MMMM d", Locale.US).format(Date(nowMs)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04070B))
            .clickable { onExit() }
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Dock, contentDescription = null, tint = profile.accentColor, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text("EXHIBITION MODE • TOUCHSTONE DOCK", color = profile.accentColor, fontSize = 11.sp, letterSpacing = 1.6.sp)
        Spacer(Modifier.height(18.dp))
        Text(timeStr, color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.Thin)
        Text(dateStr, color = Color(0xFF9EB1C3), fontSize = 16.sp)
        Spacer(Modifier.height(22.dp))
        Text(
            text = "Charging ${power.batteryPercentInt}% (${power.voltageMv} mV)",
            color = Color(0xFF4ADE80),
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
        )
        if (notifications.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("${notifications.size} unread notification(s): ${notifications.first().title}", color = Color(0xFF7CC6FE), fontSize = 12.sp)
        }
        Spacer(Modifier.height(28.dp))
        Text("Tap anywhere to return to ${profile.shortName}", color = Color(0xFF6B7F93), fontSize = 12.sp)
    }
}

@Composable
private fun SuspendedOledScreen(
    unreadCount: Int,
    chargeSource: ChargeSource,
    batteryPct: Int,
    onWake: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { onWake() },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Display Suspended",
                color = Color(0xFF323E4B),
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("Tap screen or Power button to wake")
                    if (chargeSource != ChargeSource.NONE) append(" • Charging $batteryPct%")
                    if (unreadCount > 0) append(" • $unreadCount unread")
                },
                color = Color(0xFF475666),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun IncomingCallOverlay(
    call: ActiveCall,
    carrier: String,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onReplySms: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD060A0F))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF131D28))
                .border(1.5.dp, Color(0xFF4ADE80), RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("INCOMING CALL • $carrier", color = Color(0xFF4ADE80), fontSize = 11.sp, letterSpacing = 1.4.sp)
            Spacer(Modifier.height(10.dp))
            Text(call.contactName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(call.number, color = Color(0xFFAAB8C5), fontSize = 14.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onAnswer,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E9E47)),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Answer", color = Color.White)
                }
                Button(
                    onClick = onDecline,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ignore", color = Color.White)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onReplySms, modifier = Modifier.fillMaxWidth()) {
                Text("Ignore & Reply via SMS", color = Color(0xFF7CC6FE), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PowerMenuDialog(
    airplaneMode: Boolean,
    onToggleAirplane: () -> Unit,
    onRestart: () -> Unit,
    onRecovery: () -> Unit,
    onPowerOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBB000000))
            .clickable { onDismiss() }
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF141D28))
                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(18.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Device Power Options", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Button(onClick = onToggleAirplane, modifier = Modifier.fillMaxWidth()) {
                Text(if (airplaneMode) "Turn Off Airplane Mode" else "Turn On Airplane Mode")
            }
            Button(
                onClick = onRestart,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2B4159)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Restart webOS", color = Color.White)
            }
            OutlinedButton(onClick = onRecovery, modifier = Modifier.fillMaxWidth()) {
                Text("Reboot to USB Recovery (Novacom)", color = Color(0xFFFFB74D))
            }
            Button(
                onClick = onPowerOff,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Power Off", color = Color.White)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VirtualGestureBar(
    profile: WebOsProfile,
    hasNotifications: Boolean,
    notificationCount: Int,
    isSuspended: Boolean,
    onSwipeBack: () -> Unit,
    onSwipeUpOrTapCenter: () -> Unit,
    onSwipeNextCard: () -> Unit,
    onTapNotifications: () -> Unit,
    onPowerShortPress: () -> Unit,
    onPowerLongPress: () -> Unit,
    onOpenHostInjector: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "gestureLed")
    val ledAlpha by infinite.animateFloat(
        initialValue = if (hasNotifications) 0.25f else 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (hasNotifications) 950 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ledPulse",
    )

    var totalDx by remember { mutableFloatStateOf(0f) }
    var totalDy by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(Color(0xFF05070A))
            .border(width = 0.5.dp, color = Color(0xFF1F2A36))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Power button (tap = sleep/wake, long-press = Power Menu)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFF141C25))
                .combinedClickable(
                    onClick = onPowerShortPress,
                    onLongClick = onPowerLongPress,
                ),
        ) {
            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = "Power (tap sleep/wake, hold menu)",
                tint = if (isSuspended) profile.accentColor else Color(0xFFB8C7D6),
                modifier = Modifier.size(18.dp),
            )
        }

        // Center: Authentic Capacitive Gesture Strip + Pulsing Center LED
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 10.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = {
                            totalDx = 0f
                            totalDy = 0f
                        },
                        onDragEnd = {
                            when {
                                totalDy < -35f && abs(totalDy) > abs(totalDx) -> onSwipeUpOrTapCenter()
                                totalDx < -45f -> onSwipeBack()
                                totalDx > 45f -> onSwipeNextCard()
                            }
                        },
                        onDrag = { _, dragAmount ->
                            totalDx += dragAmount.x
                            totalDy += dragAmount.y
                        },
                    )
                }
                .clickable { onSwipeUpOrTapCenter() },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(5.dp)
                        .alpha(if (isSuspended && !hasNotifications) 0.18f else ledAlpha)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (hasNotifications) profile.accentColor else Color(0xFFE5EEF7)
                        ),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "← Back  •  Card View  •  Next →",
                    color = Color(0xFF536475),
                    fontSize = 9.sp,
                )
            }
        }

        // Right: Dashboard Notifications + Host Hardware Injector wrench
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (hasNotifications) profile.accentColor.copy(alpha = 0.25f) else Color(0xFF141C25))
                    .clickable { onTapNotifications() },
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = "Notifications",
                    tint = if (hasNotifications) profile.accentColor else Color(0xFF9EB1C3),
                    modifier = Modifier.size(18.dp),
                )
                if (notificationCount > 0) {
                    Text(
                        text = notificationCount.coerceAtMost(9).toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color(0xFFE53935))
                            .padding(horizontal = 4.dp),
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(profile.accentColor.copy(alpha = 0.22f))
                    .border(1.dp, profile.accentColor.copy(alpha = 0.7f), CircleShape)
                    .clickable { onOpenHostInjector() },
            ) {
                Icon(
                    imageVector = Icons.Default.Build,
                    contentDescription = "Host Hardware Controls",
                    tint = profile.accentColor,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

private fun iconForCardType(type: CardType): ImageVector = when (type) {
    CardType.Phone -> Icons.Default.Call
    CardType.Messaging -> Icons.Default.Message
    CardType.Browser -> Icons.Default.Public
    CardType.DevicePower -> Icons.Default.Settings
    CardType.Terminal -> Icons.Default.Terminal
    CardType.AppStudio -> Icons.Default.Code
    is CardType.CustomWebApp -> Icons.Default.Apps
}
