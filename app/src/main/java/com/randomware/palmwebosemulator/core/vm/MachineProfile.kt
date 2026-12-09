package com.randomware.palmwebosemulator.core.vm

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

enum class VmArchitecture(val qemuLibName: String, val label: String) {
    I386("libqemu_system_i386.so", "x86 (i386)"),
    ARM("libqemu_system_arm.so", "ARMv7 (arm)"),
}

enum class WebOsTarget(
    val id: String,
    val displayName: String,
    val shortName: String,
    val vendor: String,
    val arch: VmArchitecture,
    val machineType: String,
    val cpuModel: String,
    val defaultRamMb: Int,
    val defaultVga: String,
    val defaultNic: String,
    val expectedResolution: String,
    val accentColor: Color,
    val description: String,
    val serialConsoleDevice: String,
    val supportsBootWithoutDisk: Boolean = false,
) {
    DEMO_MICRO_VM(
        id = "demo_micro_vm",
        displayName = "Demo Linux Micro-VM (Built-in)",
        shortName = "Demo VM",
        vendor = "PALMulator Verification",
        arch = VmArchitecture.I386,
        machineType = "pc",
        cpuModel = "qemu32",
        defaultRamMb = 256,
        defaultVga = "std",
        defaultNic = "e1000",
        expectedResolution = "720x400 / 640x480",
        accentColor = Color(0xFF00C2A8),
        description = "Bundled Alpine Linux 6.6 i686 kernel + BusyBox initramfs. Boots live ttyS0 dmesg, VGA framebuffer, QMP ACPI power, and ttyS1 3GPP AT modem immediately.",
        serialConsoleDevice = "ttyS0",
        supportsBootWithoutDisk = true,
    ),
    PALM_WEBOS_1_4_5(
        id = "palm_webos_1_4_5",
        displayName = "Palm webOS 1.4.5 (SDK VM)",
        shortName = "Palm 1.4.5",
        vendor = "Palm, Inc.",
        arch = VmArchitecture.I386,
        machineType = "pc",
        cpuModel = "pentium3",
        defaultRamMb = 512,
        defaultVga = "std",
        defaultNic = "pcnet",
        expectedResolution = "320x480 (Pre)",
        accentColor = Color(0xFF4CA9DF),
        description = "Palm Pre / Pre Plus SDK i686 virtual machine (.vmdk / .ova). Uses PCnet NIC, VESA framebuffer, usb-tablet touch, and novacomd on TCP 6968.",
        serialConsoleDevice = "ttyS0",
    ),
    PALM_WEBOS_2_1(
        id = "palm_webos_2_1",
        displayName = "Palm webOS 2.1.0 (SDK VM)",
        shortName = "Palm 2.1",
        vendor = "Palm / HP",
        arch = VmArchitecture.I386,
        machineType = "pc",
        cpuModel = "coreduo",
        defaultRamMb = 512,
        defaultVga = "std",
        defaultNic = "e1000",
        expectedResolution = "320x480 / 480x800",
        accentColor = Color(0xFF39A0ED),
        description = "Palm Pre 2 SDK i686 virtual machine (.vmdk / .ova) with Card Stacks, Just Type, and Exhibition Mode.",
        serialConsoleDevice = "ttyS0",
    ),
    HP_WEBOS_3_0_5(
        id = "hp_webos_3_0_5",
        displayName = "HP webOS 3.0.5 (TouchPad SDK)",
        shortName = "HP 3.0.5",
        vendor = "Hewlett-Packard",
        arch = VmArchitecture.I386,
        machineType = "pc",
        cpuModel = "core2duo",
        defaultRamMb = 1024,
        defaultVga = "vmware",
        defaultNic = "e1000",
        expectedResolution = "1024x768 (TouchPad)",
        accentColor = Color(0xFF0096D6),
        description = "HP webOS 3.0.5 TouchPad / Pre 3 SDK i686 virtual machine (.vmdk / .ova) with Enyo 1.0 and Synergy.",
        serialConsoleDevice = "ttyS0",
    ),
    OPEN_WEBOS_X86(
        id = "open_webos_x86",
        displayName = "Open webOS 1.0 (qemux86)",
        shortName = "Open x86",
        vendor = "Open webOS Project",
        arch = VmArchitecture.I386,
        machineType = "pc",
        cpuModel = "core2duo",
        defaultRamMb = 1024,
        defaultVga = "std",
        defaultNic = "e1000",
        expectedResolution = "1024x768",
        accentColor = Color(0xFF2EC4B6),
        description = "OpenEmbedded/Yocto Open webOS 1.0 qemux86 image (.vmdk/.ext3 + optional bzImage kernel) with oFono phonesim & nyx-modules.",
        serialConsoleDevice = "ttyS0",
    ),
    OPEN_WEBOS_ARM(
        id = "open_webos_arm",
        displayName = "Open webOS 1.0 (qemuarm)",
        shortName = "Open ARM",
        vendor = "Open webOS Project",
        arch = VmArchitecture.ARM,
        machineType = "vexpress-a9",
        cpuModel = "cortex-a9",
        defaultRamMb = 1024,
        defaultVga = "std",
        defaultNic = "lan9118",
        expectedResolution = "1024x768 / 480x800",
        accentColor = Color(0xFF9AC53A),
        description = "Open webOS / LuneOS ARMv7 Cortex-A9 image running on qemu-system-arm (vexpress-a9) with zImage + ext3/qcow2 rootfs.",
        serialConsoleDevice = "ttyAMA0",
    );

    companion object {
        fun fromId(id: String?): WebOsTarget =
            entries.firstOrNull { it.id == id } ?: DEMO_MICRO_VM
    }
}

data class VmInstanceConfig(
    val id: String,
    val name: String,
    val target: WebOsTarget,
    val ramMb: Int = target.defaultRamMb,
    val vcpus: Int = 1,
    val diskPath: String? = null,
    val overlayPath: String? = null,
    val kernelPath: String? = null,
    val initrdPath: String? = null,
    val dtbPath: String? = null,
    val kernelAppend: String = "",
    val vgaMode: String = target.defaultVga,
    val nicModel: String = target.defaultNic,
    val extraArgs: String = "",
) {
    val isBootable: Boolean
        get() = target.supportsBootWithoutDisk || !diskPath.isNullOrBlank() || !kernelPath.isNullOrBlank()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("targetId", target.id)
        .put("ramMb", ramMb)
        .put("vcpus", vcpus)
        .put("diskPath", diskPath ?: "")
        .put("overlayPath", overlayPath ?: "")
        .put("kernelPath", kernelPath ?: "")
        .put("initrdPath", initrdPath ?: "")
        .put("dtbPath", dtbPath ?: "")
        .put("kernelAppend", kernelAppend)
        .put("vgaMode", vgaMode)
        .put("nicModel", nicModel)
        .put("extraArgs", extraArgs)

    companion object {
        fun fromJson(obj: JSONObject): VmInstanceConfig {
            val target = WebOsTarget.fromId(obj.optString("targetId"))
            return VmInstanceConfig(
                id = obj.getString("id"),
                name = obj.optString("name", target.displayName),
                target = target,
                ramMb = obj.optInt("ramMb", target.defaultRamMb).coerceIn(128, 2048),
                vcpus = obj.optInt("vcpus", 1).coerceIn(1, 4),
                diskPath = obj.optString("diskPath").takeIf { it.isNotBlank() },
                overlayPath = obj.optString("overlayPath").takeIf { it.isNotBlank() },
                kernelPath = obj.optString("kernelPath").takeIf { it.isNotBlank() },
                initrdPath = obj.optString("initrdPath").takeIf { it.isNotBlank() },
                dtbPath = obj.optString("dtbPath").takeIf { it.isNotBlank() },
                kernelAppend = obj.optString("kernelAppend", ""),
                vgaMode = obj.optString("vgaMode", target.defaultVga),
                nicModel = obj.optString("nicModel", target.defaultNic),
                extraArgs = obj.optString("extraArgs", ""),
            )
        }

        fun listToJson(list: List<VmInstanceConfig>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(json: String): List<VmInstanceConfig> {
            val arr = JSONArray(json)
            return buildList {
                for (i in 0 until arr.length()) {
                    add(fromJson(arr.getJSONObject(i)))
                }
            }
        }

        fun defaultProfiles(): List<VmInstanceConfig> = listOf(
            VmInstanceConfig(
                id = "vm_demo_micro",
                name = WebOsTarget.DEMO_MICRO_VM.displayName,
                target = WebOsTarget.DEMO_MICRO_VM,
                ramMb = 256,
                vcpus = 1,
                kernelAppend = "console=ttyS0,115200n8 console=tty0 rdinit=/init",
            ),
            VmInstanceConfig(
                id = "vm_palm_145",
                name = WebOsTarget.PALM_WEBOS_1_4_5.displayName,
                target = WebOsTarget.PALM_WEBOS_1_4_5,
                ramMb = 512,
                vcpus = 1,
            ),
            VmInstanceConfig(
                id = "vm_palm_210",
                name = WebOsTarget.PALM_WEBOS_2_1.displayName,
                target = WebOsTarget.PALM_WEBOS_2_1,
                ramMb = 512,
                vcpus = 1,
            ),
            VmInstanceConfig(
                id = "vm_hp_305",
                name = WebOsTarget.HP_WEBOS_3_0_5.displayName,
                target = WebOsTarget.HP_WEBOS_3_0_5,
                ramMb = 1024,
                vcpus = 2,
            ),
            VmInstanceConfig(
                id = "vm_open_x86",
                name = WebOsTarget.OPEN_WEBOS_X86.displayName,
                target = WebOsTarget.OPEN_WEBOS_X86,
                ramMb = 1024,
                vcpus = 2,
                kernelAppend = "root=/dev/hda rw console=ttyS0,115200n8 console=tty0",
            ),
            VmInstanceConfig(
                id = "vm_open_arm",
                name = WebOsTarget.OPEN_WEBOS_ARM.displayName,
                target = WebOsTarget.OPEN_WEBOS_ARM,
                ramMb = 1024,
                vcpus = 2,
                kernelAppend = "root=/dev/mmcblk0 rw console=ttyAMA0,115200n8 console=tty0",
            ),
        )
    }
}
