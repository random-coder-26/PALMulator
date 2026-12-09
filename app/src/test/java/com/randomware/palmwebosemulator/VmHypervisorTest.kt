package com.randomware.palmwebosemulator

import com.randomware.palmwebosemulator.core.modem.GsmPduCodec
import com.randomware.palmwebosemulator.core.modem.ModemCallState
import com.randomware.palmwebosemulator.core.modem.ModemRat
import com.randomware.palmwebosemulator.core.modem.VirtualGsmModemServer
import com.randomware.palmwebosemulator.core.vm.IpkPackagerAndInstaller
import com.randomware.palmwebosemulator.core.vm.QemuProcessManager
import com.randomware.palmwebosemulator.core.vm.VmInstanceConfig
import com.randomware.palmwebosemulator.core.vm.VmRuntimePorts
import com.randomware.palmwebosemulator.core.vm.WebOsTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket
import java.nio.file.Files

class VmHypervisorTest {

    @Test
    fun gsmPduCodec_encodesDeliverGsm7AndUcs2_andDecodesSubmit() {
        val gsm7 = GsmPduCodec.encodeSmsDeliver("+14085550199", "Hello Palm webOS!")
        assertTrue(gsm7.pduHex.startsWith("0004"))
        assertTrue(gsm7.tpduLengthBytes > 10)
        assertEquals(gsm7.pduHex.length / 2 - 1, gsm7.tpduLengthBytes)

        val ucs2 = GsmPduCodec.encodeSmsDeliver("4085550142", "webOS \u2605 Unicode")
        assertTrue(ucs2.pduHex.contains("08"))
        assertEquals(ucs2.pduHex.length / 2 - 1, ucs2.tpduLengthBytes)

        // Standard 3GPP SMS-SUBMIT PDU (GSM-7 "hellohello" -> +46708251358)
        val sampleSubmitHex = "0011000B916407281553F80000AA0AE8329BFD4697D9EC37"
        val decoded = GsmPduCodec.decodeSmsSubmit(sampleSubmitHex)
        assertNotNull(decoded)
        assertEquals("+46708251358", decoded!!.destinationNumber)
        assertEquals("hellohello", decoded.body)
    }

    @Test
    fun virtualGsmModemServer_handlesAtCommandsCallsAndSmsOverTcp() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = VirtualGsmModemServer(
            scope = scope,
            onWakeGuestForEvent = {},
            onStateChangedForPersist = {},
        )
        try {
            val port = server.start(0)
            assertTrue(port > 0)

            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 3000
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val writer = OutputStreamWriter(client.getOutputStream())

                fun sendAtAndReadUntil(cmd: String, sentinel: String): String {
                    writer.write("$cmd\r\n")
                    writer.flush()
                    val sb = StringBuilder()
                    while (true) {
                        val line = reader.readLine() ?: break
                        sb.appendLine(line)
                        if (line.trim() == sentinel || line.contains(sentinel)) break
                    }
                    return sb.toString()
                }

                val csq = sendAtAndReadUntil("AT+CSQ", "OK")
                assertTrue("Expected +CSQ response, got: $csq", csq.contains("+CSQ: 24,99"))

                val cops = sendAtAndReadUntil("AT+COPS?", "OK")
                assertTrue("Expected carrier name, got: $cops", cops.contains("Palm GSM"))

                val dial = sendAtAndReadUntil("ATD4085550199;", "OK")
                assertTrue(dial.contains("OK"))
                assertEquals(ModemCallState.ACTIVE, server.state.value.callState)

                val hangup = sendAtAndReadUntil("ATH", "OK")
                assertTrue(hangup.contains("OK"))
                assertEquals(ModemCallState.IDLE, server.state.value.callState)
                assertTrue(server.state.value.callHistory.isNotEmpty())

                // Inject incoming SMS PDU and verify +CMT unsolicited delivery on TCP socket
                server.injectIncomingSms("+14085550142", "Hi from Host")
                var sawCmt = false
                var sawPdu = false
                var linesRead = 0
                while (!(sawCmt && sawPdu) && linesRead < 8) {
                    val line = reader.readLine() ?: break
                    linesRead++
                    if (line.startsWith("+CMT:")) sawCmt = true
                    if (line.startsWith("0004")) sawPdu = true
                }
                assertTrue("Expected +CMT header", sawCmt)
                assertTrue("Expected GSM 03.40 PDU hex line", sawPdu)

                // Airplane mode drops cellular voice & mobile data
                server.updateRadio { it.copy(airplaneMode = true, rat = ModemRat.HSPA_PLUS) }
                val offlineCsq = sendAtAndReadUntil("AT+CSQ", "OK")
                assertTrue("Expected RSSI 99 in airplane mode, got: $offlineCsq", offlineCsq.contains("+CSQ: 99,99"))
            }
        } finally {
            server.stop()
            scope.cancel()
        }
    }

    @Test
    fun qemuCommandBuilder_buildsValidI386DemoPalmAndArmArgs() {
        val tempDir = Files.createTempDirectory("palmulator_test").toFile()
        try {
            val biosDir = File(tempDir, "bios").apply { mkdirs() }
            val kernel = File(tempDir, "vmlinuz-virt").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val initrd = File(tempDir, "initrd-demo.cpio.gz").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val vmdk = File(tempDir, "palm145.vmdk").apply { writeBytes(byteArrayOf(7, 8)) }
            val overlay = File(tempDir, "palm145_overlay.qcow2").apply { writeBytes(byteArrayOf(9, 10)) }
            val armKernel = File(tempDir, "zImage").apply { writeBytes(byteArrayOf(11, 12)) }
            val armRootfs = File(tempDir, "openwebos-arm.ext3").apply { writeBytes(byteArrayOf(13, 14)) }

            val ports = VmRuntimePorts(
                vncDisplay = 2,
                vncPort = 5902,
                qmpPort = 4444,
                serialPort = 4445,
                modemPort = 4446,
                novacomHostPort = 16968,
            )

            // 1. Demo Linux Micro-VM (i386)
            val demoCfg = VmInstanceConfig.defaultProfiles().first { it.target == WebOsTarget.DEMO_MICRO_VM }
            val demoCmd = QemuProcessManager.buildQemuCommandLine(
                binaryPath = "/data/app/lib/arm64/libqemu_system_i386.so",
                config = demoCfg,
                biosDir = biosDir,
                demoKernelFile = kernel,
                demoInitrdFile = initrd,
                ports = ports,
            )
            assertTrue(demoCmd.contains("-kernel"))
            assertTrue(demoCmd.contains(kernel.absolutePath))
            assertTrue(demoCmd.contains("-initrd"))
            assertTrue(demoCmd.contains("usb-tablet"))
            assertTrue(demoCmd.any { it.contains("wan0_nic") })
            assertTrue(demoCmd.contains("127.0.0.1:2"))

            // 2. Palm webOS 1.4.5 SDK VM (prefers QCOW2 overlay over raw .vmdk)
            val palmCfg = VmInstanceConfig.defaultProfiles()
                .first { it.target == WebOsTarget.PALM_WEBOS_1_4_5 }
                .copy(diskPath = vmdk.absolutePath, overlayPath = overlay.absolutePath)
            val palmCmd = QemuProcessManager.buildQemuCommandLine(
                binaryPath = "/data/app/lib/arm64/libqemu_system_i386.so",
                config = palmCfg,
                biosDir = biosDir,
                demoKernelFile = kernel,
                demoInitrdFile = initrd,
                ports = ports,
            )
            assertTrue(palmCmd.contains("pentium3"))
            assertTrue(palmCmd.any { it.contains("pcnet,id=wan0_nic") })
            assertTrue(palmCmd.any { it.contains("file=${overlay.absolutePath},format=qcow2") })

            // 3. Open webOS ARM (vexpress-a9, SD drive, ttyAMA0)
            val armCfg = VmInstanceConfig.defaultProfiles()
                .first { it.target == WebOsTarget.OPEN_WEBOS_ARM }
                .copy(diskPath = armRootfs.absolutePath, kernelPath = armKernel.absolutePath)
            val armCmd = QemuProcessManager.buildQemuCommandLine(
                binaryPath = "/data/app/lib/arm64/libqemu_system_arm.so",
                config = armCfg,
                biosDir = biosDir,
                demoKernelFile = kernel,
                demoInitrdFile = initrd,
                ports = ports,
            )
            assertTrue(armCmd.contains("vexpress-a9"))
            assertTrue(armCmd.contains("cortex-a9"))
            assertTrue(armCmd.any { it.contains("model=lan9118") })
            assertTrue(armCmd.any { it.contains("if=sd") })
            assertTrue(armCmd.any { it.contains("ttyAMA0") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ipkPackager_createsAuthenticArArchive_andSerialInstallScript() {
        val tempDir = Files.createTempDirectory("palmulator_ipk").toFile()
        try {
            val outIpk = File(tempDir, "com_test_app_1.0.0_all.ipk")
            IpkPackagerAndInstaller.buildIpkPackage(
                appId = "com.test.app",
                title = "Test App",
                version = "1.0.0",
                vendor = "UnitTest",
                indexHtml = "<html><body>Hello webOS</body></html>",
                outputFile = outIpk,
            )
            assertTrue(outIpk.exists())
            val bytes = outIpk.readBytes()
            val header = String(bytes.copyOfRange(0, 8), Charsets.US_ASCII)
            assertEquals("!<arch>\n", header)
            val asciiScan = String(bytes, Charsets.ISO_8859_1)
            assertTrue(asciiScan.contains("debian-binary"))
            assertTrue(asciiScan.contains("control.tar.gz"))
            assertTrue(asciiScan.contains("data.tar.gz"))

            val cmds = IpkPackagerAndInstaller.buildSerialInstallCommands(outIpk)
            assertTrue(cmds.any { it.contains("base64 -d") })
            assertTrue(cmds.any { it.contains("ipkg") })
            assertTrue(cmds.any { it.contains("luna-send") })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun vmInstanceConfig_jsonListRoundTripPreservesAllFields() {
        val original = VmInstanceConfig.defaultProfiles().map {
            if (it.target == WebOsTarget.HP_WEBOS_3_0_5) {
                it.copy(ramMb = 1536, vcpus = 2, diskPath = "/data/hp305.vmdk", overlayPath = "/data/hp305.qcow2")
            } else {
                it
            }
        }
        val json = VmInstanceConfig.listToJson(original)
        val restored = VmInstanceConfig.listFromJson(json)
        assertEquals(original.size, restored.size)
        val hp = restored.first { it.target == WebOsTarget.HP_WEBOS_3_0_5 }
        assertEquals(1536, hp.ramMb)
        assertEquals(2, hp.vcpus)
        assertEquals("/data/hp305.vmdk", hp.diskPath)
        assertEquals("/data/hp305.qcow2", hp.overlayPath)
    }
}
