package com.randomware.palmwebosemulator.core.vm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.randomware.palmwebosemulator.core.modem.ModemCallRecord
import com.randomware.palmwebosemulator.core.modem.ModemRat
import com.randomware.palmwebosemulator.core.modem.ModemSmsRecord
import com.randomware.palmwebosemulator.core.modem.VirtualGsmModemServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

private val Context.vmDataStore by preferencesDataStore(name = "palmulator_vm_state_v2")

data class PersistedVmState(
    val profiles: List<VmInstanceConfig> = VmInstanceConfig.defaultProfiles(),
    val selectedProfileId: String = "vm_demo_micro",
    val batteryPercent: Float = 84f,
    val chargeSourceName: String = "NONE",
    val carrierName: String = "Palm GSM",
    val signalBars: Int = 4,
    val rat: ModemRat = ModemRat.UMTS_3G,
    val mobileDataEnabled: Boolean = true,
    val airplaneMode: Boolean = false,
    val roaming: Boolean = false,
    val callHistory: List<ModemCallRecord> = emptyList(),
    val smsHistory: List<ModemSmsRecord> = emptyList(),
)

data class ImportedImageResult(
    val filePath: String,
    val displayName: String,
    val sizeBytes: Long,
    val extractedFromOva: Boolean = false,
)

/**
 * Manages VM assets, BIOS ROM extraction, Demo Micro-VM extraction, SAF disk/OVA/kernel
 * imports, QCOW2 copy-on-write overlays, HTTP image downloads, and DataStore persistence.
 */
class VmImageRepository(private val context: Context) {

    val biosDir: File get() = File(context.filesDir, "qemu-bios")
    val imagesDir: File get() = File(context.filesDir, "vm-images")
    val overlaysDir: File get() = File(context.filesDir, "vm-overlays")
    val ipkDir: File get() = File(context.filesDir, "vm-ipks")

    val demoKernelFile: File get() = File(imagesDir, "demo-vm/vmlinuz-virt")
    val demoInitrdFile: File get() = File(imagesDir, "demo-vm/initrd-demo.cpio.gz")

    suspend fun ensureBundledAssetsExtracted(): Boolean = withContext(Dispatchers.IO) {
        imagesDir.mkdirs()
        overlaysDir.mkdirs()
        ipkDir.mkdirs()
        extractAssetTree("qemu-bios", biosDir)
        extractAssetTree("demo-vm", File(imagesDir, "demo-vm"))
        demoKernelFile.exists() && demoInitrdFile.exists() && File(biosDir, "bios-256k.bin").exists()
    }

    private fun extractAssetTree(assetPath: String, destDir: File) {
        val entries = context.assets.list(assetPath) ?: return
        if (entries.isEmpty()) {
            val outFile = destDir
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.parentFile?.mkdirs()
                context.assets.open(assetPath).use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
            }
        } else {
            destDir.mkdirs()
            entries.forEach { child ->
                extractAssetTree("$assetPath/$child", File(destDir, child))
            }
        }
    }

    /**
     * Imports a user-selected VM disk (`.vmdk`, `.ova`, `.qcow2`, `.img`, `.ext3`, `.iso`)
     * or kernel/initrd/dtb via Storage Access Framework. If `.ova` is chosen, automatically
     * extracts the inner `.vmdk` from the POSIX TAR archive!
     */
    suspend fun importFromUri(
        uri: Uri,
        subdir: String,
        onProgress: (String) -> Unit,
    ): ImportedImageResult = withContext(Dispatchers.IO) {
        val fileName = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.img"
        val targetDir = File(imagesDir, subdir).apply { mkdirs() }

        if (fileName.endsWith(".ova", ignoreCase = true)) {
            onProgress("Extracting VMDK from OVA appliance ($fileName)...")
            val extractedVmdk = extractVmdkFromOva(uri, targetDir)
                ?: throw IllegalStateException("No .vmdk disk image found inside $fileName")
            return@withContext ImportedImageResult(
                filePath = extractedVmdk.absolutePath,
                displayName = extractedVmdk.name,
                sizeBytes = extractedVmdk.length(),
                extractedFromOva = true,
            )
        }

        val outFile = File(targetDir, fileName)
        onProgress("Copying $fileName into VM storage...")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output ->
                val buf = ByteArray(131072)
                var copied = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    copied += n
                    if (copied % (8 * 1024 * 1024) < 131072) {
                        onProgress("Importing $fileName (${copied / (1024 * 1024)} MB)...")
                    }
                }
            }
        } ?: throw IllegalStateException("Unable to open selected file")

        ImportedImageResult(
            filePath = outFile.absolutePath,
            displayName = outFile.name,
            sizeBytes = outFile.length(),
            extractedFromOva = false,
        )
    }

    /**
     * Downloads a remote Open webOS / LuneOS / Linux VM disk or kernel image by URL.
     */
    suspend fun downloadImageFromUrl(
        urlStr: String,
        subdir: String,
        onProgress: (String) -> Unit,
    ): ImportedImageResult = withContext(Dispatchers.IO) {
        val url = URL(urlStr.trim())
        val rawName = url.path.substringAfterLast('/').ifBlank { "downloaded_${System.currentTimeMillis()}.img" }
        val targetDir = File(imagesDir, subdir).apply { mkdirs() }
        val outFile = File(targetDir, rawName)

        onProgress("Connecting to ${url.host}...")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "PALMulator-VM/2.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code downloading $rawName")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(65536)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0) {
                            val pct = ((readTotal * 100) / total).toInt()
                            onProgress("Downloading $rawName ($pct% • ${readTotal / (1024 * 1024)}MB)")
                        } else {
                            onProgress("Downloading $rawName (${readTotal / (1024 * 1024)}MB)")
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        ImportedImageResult(
            filePath = outFile.absolutePath,
            displayName = outFile.name,
            sizeBytes = outFile.length(),
        )
    }

    /**
     * Creates a non-destructive QCOW2 Copy-on-Write overlay on top of an imported `.vmdk`,
     * `.raw`, `.ext3`, or `.img` backing disk using the bundled native `libqemu_img.so`.
     * Enables persistent guest storage and live `savevm`/`loadvm` VM snapshots!
     */
    suspend fun createQcow2Overlay(
        vmId: String,
        backingFilePath: String,
        nativeLibDir: String,
    ): String? = withContext(Dispatchers.IO) {
        val backingFile = File(backingFilePath)
        if (!backingFile.exists()) return@withContext null
        if (backingFile.extension.equals("qcow2", ignoreCase = true)) {
            return@withContext backingFile.absolutePath
        }
        val qemuImg = File(nativeLibDir, "libqemu_img.so")
        if (!qemuImg.exists()) return@withContext null

        val fmt = when (backingFile.extension.lowercase()) {
            "vmdk" -> "vmdk"
            "qcow2" -> "qcow2"
            "vdi" -> "vdi"
            else -> "raw"
        }
        overlaysDir.mkdirs()
        val overlayFile = File(overlaysDir, "${vmId}_overlay.qcow2")
        if (overlayFile.exists()) overlayFile.delete()

        val pb = ProcessBuilder(
            qemuImg.absolutePath,
            "create",
            "-f", "qcow2",
            "-F", fmt,
            "-b", backingFile.absolutePath,
            overlayFile.absolutePath,
        )
        pb.environment()["LD_LIBRARY_PATH"] = nativeLibDir
        pb.redirectErrorStream(true)
        val proc = pb.start()
        proc.inputStream.readBytes()
        val exit = proc.waitFor()
        if (exit == 0 && overlayFile.exists()) overlayFile.absolutePath else null
    }

    /**
     * Pure-Kotlin POSIX TAR reader that extracts the first `.vmdk` inside a Palm/HP `.ova` file.
     */
    private fun extractVmdkFromOva(ovaUri: Uri, outDir: File): File? {
        context.contentResolver.openInputStream(ovaUri)?.use { rawIn ->
            val input = BufferedInputStream(rawIn, 131072)
            val header = ByteArray(512)
            while (true) {
                if (!readExact(input, header)) break
                if (header.all { it == 0.toByte() }) break
                val name = parseTarString(header, 0, 100)
                val sizeStr = parseTarString(header, 124, 12).trim()
                val size = sizeStr.toLongOrNull(8) ?: 0L
                val paddedRemainder = ((512 - (size % 512)) % 512)

                if (name.endsWith(".vmdk", ignoreCase = true) && size > 0L) {
                    val cleanName = File(name).name
                    val outFile = File(outDir, cleanName)
                    FileOutputStream(outFile).use { out ->
                        var remaining = size
                        val buf = ByteArray(131072)
                        while (remaining > 0) {
                            val toRead = minOf(buf.size.toLong(), remaining).toInt()
                            val n = input.read(buf, 0, toRead)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            remaining -= n
                        }
                    }
                    return outFile
                } else {
                    skipFully(input, size + paddedRemainder)
                }
            }
        }
        return null
    }

    private fun readExact(input: BufferedInputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n <= 0) return false
            off += n
        }
        return true
    }

    private fun skipFully(input: BufferedInputStream, bytes: Long) {
        var rem = bytes
        val sink = ByteArray(65536)
        while (rem > 0) {
            val n = input.read(sink, 0, minOf(sink.size.toLong(), rem).toInt())
            if (n <= 0) break
            rem -= n
        }
    }

    private fun parseTarString(header: ByteArray, offset: Int, len: Int): String {
        var end = offset
        val limit = (offset + len).coerceAtMost(header.size)
        while (end < limit && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.UTF_8)
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    // --- Persistence ---

    suspend fun loadState(): PersistedVmState {
        val prefs = context.vmDataStore.data.first()
        val profiles = prefs[KEY_PROFILES]?.let {
            runCatching { VmInstanceConfig.listFromJson(it) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: VmInstanceConfig.defaultProfiles()

        return PersistedVmState(
            profiles = profiles,
            selectedProfileId = prefs[KEY_SELECTED_ID] ?: profiles.first().id,
            batteryPercent = prefs[KEY_BATTERY] ?: 84f,
            chargeSourceName = prefs[KEY_CHARGE_SOURCE] ?: "NONE",
            carrierName = prefs[KEY_CARRIER] ?: "Palm GSM",
            signalBars = prefs[KEY_SIGNAL_BARS] ?: 4,
            rat = ModemRat.fromName(prefs[KEY_RAT]),
            mobileDataEnabled = prefs[KEY_MOBILE_DATA] ?: true,
            airplaneMode = prefs[KEY_AIRPLANE] ?: false,
            roaming = prefs[KEY_ROAMING] ?: false,
            callHistory = prefs[KEY_CALL_LOGS]?.let { VirtualGsmModemServer.decodeCallsJson(it) } ?: emptyList(),
            smsHistory = prefs[KEY_SMS_LOGS]?.let { VirtualGsmModemServer.decodeSmsJson(it) } ?: emptyList(),
        )
    }

    suspend fun saveState(state: PersistedVmState) {
        context.vmDataStore.edit { p ->
            p[KEY_PROFILES] = VmInstanceConfig.listToJson(state.profiles)
            p[KEY_SELECTED_ID] = state.selectedProfileId
            p[KEY_BATTERY] = state.batteryPercent
            p[KEY_CHARGE_SOURCE] = state.chargeSourceName
            p[KEY_CARRIER] = state.carrierName
            p[KEY_SIGNAL_BARS] = state.signalBars
            p[KEY_RAT] = state.rat.name
            p[KEY_MOBILE_DATA] = state.mobileDataEnabled
            p[KEY_AIRPLANE] = state.airplaneMode
            p[KEY_ROAMING] = state.roaming
            p[KEY_CALL_LOGS] = VirtualGsmModemServer.encodeCallsJson(state.callHistory)
            p[KEY_SMS_LOGS] = VirtualGsmModemServer.encodeSmsJson(state.smsHistory)
        }
    }

    companion object {
        private val KEY_PROFILES = stringPreferencesKey("vm_profiles_json")
        private val KEY_SELECTED_ID = stringPreferencesKey("vm_selected_id")
        private val KEY_BATTERY = floatPreferencesKey("vm_battery_pct")
        private val KEY_CHARGE_SOURCE = stringPreferencesKey("vm_charge_source")
        private val KEY_CARRIER = stringPreferencesKey("modem_carrier")
        private val KEY_SIGNAL_BARS = intPreferencesKey("modem_signal_bars")
        private val KEY_RAT = stringPreferencesKey("modem_rat")
        private val KEY_MOBILE_DATA = booleanPreferencesKey("modem_mobile_data")
        private val KEY_AIRPLANE = booleanPreferencesKey("modem_airplane")
        private val KEY_ROAMING = booleanPreferencesKey("modem_roaming")
        private val KEY_CALL_LOGS = stringPreferencesKey("modem_call_logs")
        private val KEY_SMS_LOGS = stringPreferencesKey("modem_sms_logs")
    }
}
