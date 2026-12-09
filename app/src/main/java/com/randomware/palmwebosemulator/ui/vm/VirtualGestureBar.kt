package com.randomware.palmwebosemulator.ui.vm

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.VmPowerState

/**
 * Slim bottom Virtual Gesture Bar for the full-screen webOS VM viewport.
 * Emits authentic webOS hardware keycodes over RFB:
 * - Swipe Left -> ESC (Back)
 * - Tap / Swipe Up -> HOME (Card View)
 * - Swipe Right -> Alt+Right (Next Card)
 * - Power Tap -> QMP stop/cont; Long-Press -> Power Menu (ACPI / Reset / Snapshots)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VirtualGestureBar(
    power: VmPowerState,
    serialOpen: Boolean,
    serialConnected: Boolean,
    keyboardOpen: Boolean,
    hasActiveCall: Boolean,
    onPowerShortPress: () -> Unit,
    onPowerLongPress: () -> Unit,
    onGestureBack: () -> Unit,
    onGestureHome: () -> Unit,
    onGestureNextCard: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onToggleSerial: () -> Unit,
    onOpenHostSheet: () -> Unit,
    onExitToManager: () -> Unit,
) {
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }

    Surface(
        color = Color(0xFF070A0F),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = Color(0xFF1F2A38), thickness = 1.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 6.dp),
            ) {
                // Left: Power button (short tap = suspend/wake, long press = power menu)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (power.isVcpuSuspended) Color(0xFF1F384A) else Color(0xFF121923))
                        .combinedClickable(
                            onClick = onPowerShortPress,
                            onLongClick = onPowerLongPress,
                        )
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (power.isVcpuSuspended) "WAKE" else "PWR",
                        color = if (power.isVcpuSuspended) Color(0xFF4CC9F0) else Color(0xFFE6EDF3),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Quick exit to VM Manager
                GestureBarChip(
                    label = "VMs",
                    active = false,
                    onClick = onExitToManager,
                )

                // Center: Authentic Palm capacitive gesture area with glowing pearl pill
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onGestureHome() },
                            )
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    dragX = 0f
                                    dragY = 0f
                                },
                                onDrag = { _, dragAmount ->
                                    dragX += dragAmount.x
                                    dragY += dragAmount.y
                                },
                                onDragEnd = {
                                    when {
                                        dragX < -42f -> onGestureBack()
                                        dragX > 42f -> onGestureNextCard()
                                        dragY < -24f -> onGestureHome()
                                    }
                                },
                            )
                        },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .width(54.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0x4480D8FF),
                                            Color(0xFFE3F2FD),
                                            Color(0x4480D8FF),
                                        )
                                    )
                                ),
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "← ESC   •   HOME   •   NEXT →",
                            color = Color(0xFF6B7C93),
                            fontSize = 8.sp,
                            letterSpacing = 0.5.sp,
                        )
                    }
                }

                // Right: Keyboard, Serial Boot Log, and Host Hardware/Telephony Injector
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GestureBarChip(
                        label = "KB",
                        active = keyboardOpen,
                        onClick = onToggleKeyboard,
                    )
                    GestureBarChip(
                        label = if (serialConnected) "TTY●" else "TTY",
                        active = serialOpen,
                        onClick = onToggleSerial,
                    )
                    GestureBarChip(
                        label = if (hasActiveCall) "SIM☎" else "HW",
                        active = hasActiveCall,
                        highlightColor = if (hasActiveCall) Color(0xFF1B5E20) else null,
                        onClick = onOpenHostSheet,
                    )
                }
            }
        }
    }
}

@Composable
private fun GestureBarChip(
    label: String,
    active: Boolean,
    highlightColor: Color? = null,
    onClick: () -> Unit,
) {
    val bg = highlightColor ?: if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color(0xFF121923)
    val fg = if (active || highlightColor != null) Color.White else Color(0xFFB7C5D6)

    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        onClick = onClick,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun VmPowerMenuDialog(
    vmName: String,
    power: VmPowerState,
    qmpConnected: Boolean,
    onDismiss: () -> Unit,
    onToggleSuspend: () -> Unit,
    onAcpiPowerdown: () -> Unit,
    onHardwareReset: () -> Unit,
    onSaveSnapshot: () -> Unit,
    onLoadSnapshot: () -> Unit,
    onForceStop: () -> Unit,
    onExitToManager: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121923),
        title = {
            Column {
                Text("VM Power & Snapshots", fontWeight = FontWeight.Bold)
                Text(
                    text = "$vmName • Battery ${power.batteryInt}% (${power.chargeSource.label})",
                    fontSize = 12.sp,
                    color = Color(0xFF9BB0C5),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (qmpConnected) "QMP Hypervisor Socket: Connected" else "QMP Hypervisor Socket: Disconnected",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (qmpConnected) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                )
                Button(
                    onClick = {
                        onToggleSuspend()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (power.isVcpuSuspended) "Resume vCPU (QMP cont)" else "Suspend / Freeze vCPU (QMP stop)")
                }
                OutlinedButton(
                    onClick = onAcpiPowerdown,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("ACPI Power Button (Graceful Shutdown)")
                }
                OutlinedButton(
                    onClick = onHardwareReset,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Hardware Reset (QMP system_reset)")
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = onSaveSnapshot,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Save State", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onLoadSnapshot,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Load State", fontSize = 12.sp)
                    }
                }
                if (power.lastSnapshotResult.isNotBlank()) {
                    Text(
                        text = power.lastSnapshotResult,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF90CAF9),
                    )
                }
                HorizontalDivider(color = Color(0xFF233042))
                Button(
                    onClick = onForceStop,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Force Power Off (Kill QEMU)")
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onExitToManager()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Return to VM Manager (Keep Running)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
