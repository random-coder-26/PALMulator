package com.randomware.palmwebosemulator.core.vm

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket

enum class VmRunState(val label: String) {
    STOPPED("Powered Off"),
    STARTING("Booting VM..."),
    RUNNING("Running"),
    SUSPENDED("Suspended (vCPU Frozen)"),
    ERROR("Hypervisor Error"),
}

data class VmRuntimePorts(
    val vncDisplay: Int,
    val vncPort: Int,
    val qmpPort: Int,
    val serialPort: Int,
    val modemPort: Int,
    val novacomHostPort: Int,
)

data class HypervisorStatus(
    val runState: VmRunState = VmRunState.STOPPED,
    val activeConfigId: String? = null,
    val lastCommandLine: String = "",
    val lastError: String? = null,
    val ports: VmRuntimePorts? = null,
    val stderrLines: List<String> = emptyList(),
)

/**
 * Spawns and supervises the real native QEMU TCG hypervisor binary (`libqemu_system_i386.so`
 * or `libqemu_system_arm.so`) extracted into `applicationInfo.nativeLibraryDir`.
 */
class QemuProcessManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onHypervisorLog: (String) -> Unit,
    private val onProcessExited: (Int) -> Unit,
) {
    private var process: Process? = null
    private var monitorJob: Job? = null

    private val _status = MutableStateFlow(HypervisorStatus())
    val status: StateFlow<HypervisorStatus> = _status.asStateFlow()

    fun nativeLibraryDir(): String = context.applicationInfo.nativeLibraryDir

    fun verifyQemuBinary(arch: VmArchitecture): File? {
        val bin = File(nativeLibraryDir(), arch.qemuLibName)
        return if (bin.exists() && bin.canExecute()) bin else null
    }

    fun startVm(
        config: VmInstanceConfig,
        biosDir: File,
        demoKernelFile: File,
        demoInitrdFile: File,
        modemPort: Int,
    ): VmRuntimePorts? {
        stopVm()
        val binary = verifyQemuBinary(config.target.arch)
        if (binary == null) {
            val err = "QEMU binary missing or non-executable: ${nativeLibraryDir()}/${config.target.arch.qemuLibName}"
            _status.value = HypervisorStatus(runState = VmRunState.ERROR, lastError = err)
            onHypervisorLog(err)
            return null
        }

        val vncDisplay = pickFreeVncDisplay()
        val ports = VmRuntimePorts(
            vncDisplay = vncDisplay,
            vncPort = 5900 + vncDisplay,
            qmpPort = pickFreeTcpPort(),
            serialPort = pickFreeTcpPort(),
            modemPort = modemPort,
            novacomHostPort = pickFreeTcpPort(),
        )

        val args = buildQemuCommandLine(
            binaryPath = binary.absolutePath,
            config = config,
            biosDir = biosDir,
            demoKernelFile = demoKernelFile,
            demoInitrdFile = demoInitrdFile,
            ports = ports,
        )
        val cmdLineStr = args.joinToString(" ")
        onHypervisorLog("Launching QEMU: $cmdLineStr")

        return try {
            val pb = ProcessBuilder(args)
            pb.directory(context.filesDir)
            pb.redirectErrorStream(true)
            pb.environment()["LD_LIBRARY_PATH"] = nativeLibraryDir()
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            pb.environment()["HOME"] = context.filesDir.absolutePath

            val proc = pb.start()
            process = proc
            _status.value = HypervisorStatus(
                runState = VmRunState.STARTING,
                activeConfigId = config.id,
                lastCommandLine = cmdLineStr,
                ports = ports,
            )

            monitorJob = scope.launch(Dispatchers.IO) {
                runCatching {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            onHypervisorLog("[QEMU] $line")
                            val cur = _status.value
                            _status.value = cur.copy(
                                stderrLines = (cur.stderrLines + line).takeLast(120)
                            )
                        }
                    }
                }
                val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                onHypervisorLog("QEMU exited with code $exitCode")
                val wasRunning = _status.value.runState != VmRunState.STOPPED
                if (wasRunning) {
                    _status.value = _status.value.copy(
                        runState = if (exitCode == 0) VmRunState.STOPPED else VmRunState.ERROR,
                        lastError = if (exitCode != 0) "QEMU exited with code $exitCode (check Serial/QEMU logs)" else null,
                    )
                    onProcessExited(exitCode)
                }
            }
            ports
        } catch (ex: Exception) {
            val msg = "Failed to exec QEMU: ${ex.message}"
            onHypervisorLog(msg)
            _status.value = HypervisorStatus(
                runState = VmRunState.ERROR,
                lastCommandLine = cmdLineStr,
                lastError = msg,
            )
            null
        }
    }

    fun updateRunState(newState: VmRunState) {
        _status.value = _status.value.copy(runState = newState)
    }

    fun stopVm() {
        _status.value = _status.value.copy(runState = VmRunState.STOPPED)
        monitorJob?.cancel()
        monitorJob = null
        process?.let { p ->
            runCatching { p.destroy() }
            runCatching { p.destroyForcibly() }
        }
        process = null
    }

    fun buildQemuCommandLine(
        binaryPath: String,
        config: VmInstanceConfig,
        biosDir: File,
        demoKernelFile: File,
        demoInitrdFile: File,
        ports: VmRuntimePorts,
    ): List<String> = Companion.buildQemuCommandLine(
        binaryPath = binaryPath,
        config = config,
        biosDir = biosDir,
        demoKernelFile = demoKernelFile,
        demoInitrdFile = demoInitrdFile,
        ports = ports,
    )

    private fun pickFreeTcpPort(): Int = ServerSocket(0).use { it.localPort }

    private fun pickFreeVncDisplay(): Int {
        for (disp in 1..40) {
            val ok = runCatching { ServerSocket(5900 + disp).use { true } }.getOrDefault(false)
            if (ok) return disp
        }
        return 1
    }

    companion object {
        fun buildQemuCommandLine(
            binaryPath: String,
            config: VmInstanceConfig,
            biosDir: File,
            demoKernelFile: File,
            demoInitrdFile: File,
            ports: VmRuntimePorts,
        ): List<String> {
            val args = mutableListOf(
                binaryPath,
                "-L", biosDir.absolutePath,
                "-M", config.target.machineType,
                "-cpu", config.target.cpuModel,
                "-m", config.ramMb.toString(),
                "-smp", config.vcpus.toString(),
                "-accel", "tcg,thread=multi",
                "-display", "none",
                "-vnc", "127.0.0.1:${ports.vncDisplay}",
                "-qmp", "tcp:127.0.0.1:${ports.qmpPort},server,nowait",
                "-chardev", "socket,id=ser0,host=127.0.0.1,port=${ports.serialPort},server=on,wait=off",
                "-serial", "chardev:ser0",
                "-chardev", "socket,id=modem0,host=127.0.0.1,port=${ports.modemPort}",
                "-serial", "chardev:modem0",
                "-no-reboot",
            )

            if (config.target.arch == VmArchitecture.I386) {
                args += listOf(
                    "-vga", config.vgaMode.ifBlank { "std" },
                    "-usb",
                    "-device", "usb-tablet",
                    "-netdev", "user,id=wan0,hostfwd=tcp:127.0.0.1:${ports.novacomHostPort}-:6968",
                    "-device", "${config.nicModel.ifBlank { "e1000" }},id=wan0_nic,netdev=wan0",
                )
            } else {
                args += listOf(
                    "-nic", "user,id=wan0_nic,model=${config.nicModel.ifBlank { "lan9118" }},hostfwd=tcp:127.0.0.1:${ports.novacomHostPort}-:6968",
                )
            }

            // Storage: prefer QCOW2 CoW overlay if available, else direct disk
            val effectiveDisk = config.overlayPath?.takeIf { File(it).exists() }
                ?: config.diskPath?.takeIf { File(it).exists() }

            if (effectiveDisk != null) {
                val diskExt = File(effectiveDisk).extension.lowercase()
                if (diskExt == "iso") {
                    args += listOf("-cdrom", effectiveDisk, "-boot", "d")
                } else {
                    val fmt = when (diskExt) {
                        "qcow2" -> "qcow2"
                        "vmdk" -> "vmdk"
                        "vdi" -> "vdi"
                        else -> "raw"
                    }
                    if (config.target.arch == VmArchitecture.I386) {
                        args += listOf("-drive", "file=$effectiveDisk,format=$fmt,if=ide,index=0,media=disk")
                    } else {
                        args += listOf("-drive", "file=$effectiveDisk,format=$fmt,if=sd")
                    }
                }
            }

            // Direct Kernel / Initrd / DTB (Demo Micro-VM or Open webOS qemux86 / qemuarm)
            val kernelFile = when {
                config.target == WebOsTarget.DEMO_MICRO_VM -> demoKernelFile.absolutePath
                !config.kernelPath.isNullOrBlank() -> config.kernelPath
                else -> null
            }
            val initrdFile = when {
                config.target == WebOsTarget.DEMO_MICRO_VM -> demoInitrdFile.absolutePath
                !config.initrdPath.isNullOrBlank() -> config.initrdPath
                else -> null
            }

            if (kernelFile != null && File(kernelFile).exists()) {
                args += listOf("-kernel", kernelFile)
                if (initrdFile != null && File(initrdFile).exists()) {
                    args += listOf("-initrd", initrdFile)
                }
                if (!config.dtbPath.isNullOrBlank() && File(config.dtbPath).exists()) {
                    args += listOf("-dtb", config.dtbPath)
                }
                val append = config.kernelAppend.ifBlank {
                    "console=${config.target.serialConsoleDevice},115200n8 console=tty0"
                }
                args += listOf("-append", append)
            }

            if (config.extraArgs.isNotBlank()) {
                args += config.extraArgs.trim().split(Regex("\\s+"))
            }

            return args
        }
    }
}
