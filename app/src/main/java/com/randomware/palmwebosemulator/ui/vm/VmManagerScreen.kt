package com.randomware.palmwebosemulator.ui.vm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.randomware.palmwebosemulator.HostUiState
import com.randomware.palmwebosemulator.ImportSlot
import com.randomware.palmwebosemulator.core.vm.HypervisorStatus
import com.randomware.palmwebosemulator.core.vm.VmInstanceConfig
import com.randomware.palmwebosemulator.core.vm.VmRunState
import com.randomware.palmwebosemulator.core.vm.WebOsTarget
import java.io.File

@Composable
fun VmManagerScreen(
    uiState: HostUiState,
    hypervisorStatus: HypervisorStatus,
    onBootVm: (VmInstanceConfig) -> Unit,
    onReturnToRunningVm: () -> Unit,
    onRequestImportFile: (profileId: String, slot: ImportSlot) -> Unit,
    onDownloadUrl: (profileId: String, slot: ImportSlot, url: String) -> Unit,
    onUpdateProfile: (VmInstanceConfig) -> Unit,
) {
    var editingProfile by remember { mutableStateOf<VmInstanceConfig?>(null) }
    var downloadTarget by remember { mutableStateOf<Pair<VmInstanceConfig, ImportSlot>?>(null) }

    val runningProfileId = hypervisorStatus.activeConfigId
        ?.takeIf { hypervisorStatus.runState == VmRunState.RUNNING || hypervisorStatus.runState == VmRunState.SUSPENDED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070A0F)),
    ) {
        // Top Hypervisor Status Header
        Surface(
            color = Color(0xFF0F1621),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PALMulator Hypervisor",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Native QEMU TCG Virtualization for Pre-LG webOS",
                            color = Color(0xFF93A8BE),
                            fontSize = 12.sp,
                        )
                    }
                    if (runningProfileId != null) {
                        Button(
                            onClick = onReturnToRunningVm,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("Active VM", fontSize = 12.sp)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ReadinessPill("QEMU i386", uiState.i386BinaryReady)
                    ReadinessPill("QEMU ARM", uiState.armBinaryReady)
                    ReadinessPill("BIOS & Demo", uiState.assetsReady)
                }

                if (!uiState.importStatusMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF17263A), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = uiState.importStatusMessage,
                            color = Color(0xFFBBDEFB),
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = Color(0xFF1E293B))

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(uiState.profiles, key = { it.id }) { profile ->
                val isRunningThis = runningProfileId == profile.id
                VmProfileCard(
                    profile = profile,
                    isRunning = isRunningThis,
                    onBoot = {
                        if (isRunningThis) onReturnToRunningVm() else onBootVm(profile)
                    },
                    onImportDisk = { onRequestImportFile(profile.id, ImportSlot.DISK) },
                    onImportKernel = { onRequestImportFile(profile.id, ImportSlot.KERNEL) },
                    onDownloadDiskUrl = { downloadTarget = profile to ImportSlot.DISK },
                    onConfigure = { editingProfile = profile },
                )
            }

            item {
                Surface(
                    color = Color(0xFF0E141E),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF1F2B3B)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "How to Boot Authentic Pre-LG webOS Images",
                            color = Color(0xFFE2E8F0),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "• Demo Linux Micro-VM: Ready immediately! Boots a real Alpine Linux 6.6 kernel in qemu-system-i386 with live VGA, ttyS0 shell, QMP power, and ttyS1 3GPP AT modem.\n" +
                                "• Palm webOS 1.4.5 / 2.1 & HP webOS 3.0.5: Import the VirtualBox SDK .vmdk or .ova disk image (PALMulator automatically extracts .vmdk from .ova and wraps it in a QCOW2 Copy-on-Write overlay for snapshots).\n" +
                                "• Open webOS 1.0 (qemux86 / qemuarm): Import your rootfs disk (.vmdk / .ext3 / .qcow2) and matching kernel (bzImage / zImage) via Configure.",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
    }

    editingProfile?.let { current ->
        VmProfileConfigDialog(
            profile = current,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                onUpdateProfile(updated)
                editingProfile = null
            },
            onImportSlot = { slot ->
                editingProfile = null
                onRequestImportFile(current.id, slot)
            },
        )
    }

    downloadTarget?.let { (profile, slot) ->
        DownloadImageUrlDialog(
            profileName = profile.name,
            onDismiss = { downloadTarget = null },
            onDownload = { url ->
                downloadTarget = null
                onDownloadUrl(profile.id, slot, url)
            },
        )
    }
}

@Composable
private fun ReadinessPill(label: String, ready: Boolean) {
    Surface(
        color = if (ready) Color(0xFF102A22) else Color(0xFF2B1618),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, if (ready) Color(0xFF1F6F54) else Color(0xFF7F1D1D)),
    ) {
        Text(
            text = if (ready) "● $label" else "○ $label",
            color = if (ready) Color(0xFF6EE7B7) else Color(0xFFFCA5A5),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun VmProfileCard(
    profile: VmInstanceConfig,
    isRunning: Boolean,
    onBoot: () -> Unit,
    onImportDisk: () -> Unit,
    onImportKernel: () -> Unit,
    onDownloadDiskUrl: () -> Unit,
    onConfigure: () -> Unit,
) {
    val accent = profile.target.accentColor
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111824)),
        border = BorderStroke(
            width = if (isRunning || profile.target == WebOsTarget.DEMO_MICRO_VM) 1.5.dp else 1.dp,
            color = if (isRunning) Color(0xFF4ADE80) else accent.copy(alpha = 0.45f),
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(accent, RoundedCornerShape(50)),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${profile.target.arch.label} • ${profile.ramMb}MB RAM • ${profile.vcpus} vCPU • ${profile.target.expectedResolution}",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                if (isRunning) {
                    Surface(
                        color = Color(0xFF14532D),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "RUNNING",
                            color = Color(0xFF86EFAC),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = profile.target.description,
                color = Color(0xFFAAB8C5),
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )

            // Attached image indicators
            Spacer(Modifier.height(8.dp))
            val imageSummary = buildString {
                if (profile.target == WebOsTarget.DEMO_MICRO_VM) {
                    append("Built-in: vmlinuz-virt (Linux 6.6) + initrd-demo.cpio.gz")
                } else {
                    val diskName = profile.diskPath?.let { File(it).name }
                    val kernelName = profile.kernelPath?.let { File(it).name }
                    if (diskName != null) append("Disk: $diskName")
                    if (profile.overlayPath != null) append(" [QCOW2 CoW]")
                    if (kernelName != null) {
                        if (isNotEmpty()) append(" • ")
                        append("Kernel: $kernelName")
                    }
                    if (isEmpty()) append("No disk/kernel attached yet — import .vmdk / .ova / .qcow2")
                }
            }
            Text(
                text = imageSummary,
                color = if (profile.isBootable) Color(0xFF7DD3FC) else Color(0xFFFBBF24),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )

            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onBoot,
                    enabled = profile.isBootable,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) Color(0xFF15803D) else accent,
                        contentColor = Color(0xFF041016),
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (isRunning) "Open Viewport" else "Boot VM",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }

                if (profile.target != WebOsTarget.DEMO_MICRO_VM) {
                    OutlinedButton(
                        onClick = onImportDisk,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text("Import Disk", fontSize = 11.sp)
                    }
                    if (profile.target == WebOsTarget.OPEN_WEBOS_ARM || profile.target == WebOsTarget.OPEN_WEBOS_X86) {
                        OutlinedButton(
                            onClick = onImportKernel,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("Kernel", fontSize = 11.sp)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onDownloadDiskUrl,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("URL", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onConfigure,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Config", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun VmProfileConfigDialog(
    profile: VmInstanceConfig,
    onDismiss: () -> Unit,
    onSave: (VmInstanceConfig) -> Unit,
    onImportSlot: (ImportSlot) -> Unit,
) {
    var ramMb by remember { mutableFloatStateOf(profile.ramMb.toFloat()) }
    var vcpus by remember { mutableIntStateOf(profile.vcpus) }
    var vgaMode by remember { mutableStateOf(profile.vgaMode) }
    var nicModel by remember { mutableStateOf(profile.nicModel) }
    var kernelAppend by remember { mutableStateOf(profile.kernelAppend) }
    var extraArgs by remember { mutableStateOf(profile.extraArgs) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121923),
        title = { Text("Configure ${profile.target.shortName}", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Text("RAM: ${ramMb.toInt()} MB", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                Slider(
                    value = ramMb,
                    onValueChange = { ramMb = (it / 64f).toInt() * 64f },
                    valueRange = 128f..2048f,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("vCPUs: $vcpus", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    listOf(1, 2, 4).forEach { count ->
                        OutlinedButton(
                            onClick = { vcpus = count },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            Text(if (vcpus == count) "[$count]" else "$count", fontSize = 11.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = vgaMode,
                    onValueChange = { vgaMode = it },
                    label = { Text("VGA Mode (std / vmware / cirrus)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = nicModel,
                    onValueChange = { nicModel = it },
                    label = { Text("NIC Model (e1000 / pcnet / lan9118)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = kernelAppend,
                    onValueChange = { kernelAppend = it },
                    label = { Text("Kernel -append cmdline", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = extraArgs,
                    onValueChange = { extraArgs = it },
                    label = { Text("Extra QEMU flags", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(color = Color(0xFF233042))
                Text("Attach Images via File Picker:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onImportSlot(ImportSlot.DISK) }, modifier = Modifier.weight(1f)) {
                        Text("Disk", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { onImportSlot(ImportSlot.KERNEL) }, modifier = Modifier.weight(1f)) {
                        Text("Kernel", fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { onImportSlot(ImportSlot.INITRD) }, modifier = Modifier.weight(1f)) {
                        Text("Initrd", fontSize = 11.sp)
                    }
                    OutlinedButton(onClick = { onImportSlot(ImportSlot.DTB) }, modifier = Modifier.weight(1f)) {
                        Text("DTB", fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        profile.copy(
                            ramMb = ramMb.toInt().coerceIn(128, 2048),
                            vcpus = vcpus,
                            vgaMode = vgaMode.trim().ifBlank { profile.target.defaultVga },
                            nicModel = nicModel.trim().ifBlank { profile.target.defaultNic },
                            kernelAppend = kernelAppend.trim(),
                            extraArgs = extraArgs.trim(),
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun DownloadImageUrlDialog(
    profileName: String,
    onDismiss: () -> Unit,
    onDownload: (String) -> Unit,
) {
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121923),
        title = { Text("Download VM Disk Image", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter a direct HTTP/HTTPS URL to a .vmdk, .ova, .qcow2, or .iso image for $profileName:",
                    fontSize = 12.sp,
                    color = Color(0xFFAAB8C5),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    placeholder = { Text("https://.../webos-sdk.vmdk", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = url.startsWith("http://") || url.startsWith("https://"),
                onClick = { onDownload(url.trim()) },
            ) {
                Text("Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
