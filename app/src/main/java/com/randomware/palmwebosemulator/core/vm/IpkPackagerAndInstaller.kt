package com.randomware.palmwebosemulator.core.vm

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Base64
import java.util.Locale
import java.util.zip.GZIPOutputStream

/**
 * Packages custom HTML5/JS Mojo or Enyo webOS apps into authentic `.ipk` archives
 * (GNU `ar` container holding `debian-binary`, `control.tar.gz`, and `data.tar.gz`)
 * and installs `.ipk` packages into a running webOS VM over UART0 serial or novacom.
 */
object IpkPackagerAndInstaller {

    fun buildIpkPackage(
        appId: String,
        title: String,
        version: String,
        vendor: String,
        indexHtml: String,
        outputFile: File,
    ): File {
        val cleanId = appId.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9._-]"), "")
            .ifEmpty { "com.custom.palmulator" }
        val appDir = "usr/palm/applications/$cleanId"

        val appInfoJson = JSONObject()
            .put("id", cleanId)
            .put("version", version.ifBlank { "1.0.0" })
            .put("vendor", vendor.ifBlank { "PALMulator Homebrew" })
            .put("type", "web")
            .put("main", "index.html")
            .put("title", title.ifBlank { "Custom webOS App" })
            .toString(2)

        val controlText = buildString {
            appendLine("Package: $cleanId")
            appendLine("Version: ${version.ifBlank { "1.0.0" }}")
            appendLine("Section: misc")
            appendLine("Priority: optional")
            appendLine("Architecture: all")
            appendLine("Maintainer: ${vendor.ifBlank { "PALMulator" }}")
            appendLine("Description: $title (packaged by PALMulator)")
            appendLine("Source: {\"Type\":\"Application\",\"Title\":\"$title\"}")
        }

        val controlTarGz = buildTarGz(
            listOf(
                TarEntry("./control", controlText.toByteArray(Charsets.UTF_8), 0x1A4),
            )
        )
        val dataTarGz = buildTarGz(
            listOf(
                TarEntry("./$appDir/appinfo.json", appInfoJson.toByteArray(Charsets.UTF_8), 0x1A4),
                TarEntry("./$appDir/index.html", indexHtml.toByteArray(Charsets.UTF_8), 0x1A4),
            )
        )

        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().use { out ->
            out.write("!<arch>\n".toByteArray(Charsets.US_ASCII))
            writeArMember(out, "debian-binary", "2.0\n".toByteArray(Charsets.US_ASCII))
            writeArMember(out, "control.tar.gz", controlTarGz)
            writeArMember(out, "data.tar.gz", dataTarGz)
        }
        return outputFile
    }

    /**
     * Generates a guest shell script to decode and install an `.ipk` package via `ipkg`
     * or `palm-install` inside the running webOS VM over UART0 serial.
     */
    fun buildSerialInstallCommands(ipkFile: File): List<String> {
        val bytes = ipkFile.readBytes()
        val b64 = Base64.getEncoder().encodeToString(bytes)
        val remotePath = "/tmp/${ipkFile.name}"
        val chunks = b64.chunked(240)
        return buildList {
            add("rm -f $remotePath ${remotePath}.b64")
            chunks.forEach { chunk ->
                add("printf '%s' '$chunk' >> ${remotePath}.b64")
            }
            add("base64 -d ${remotePath}.b64 > $remotePath && rm -f ${remotePath}.b64")
            add("if command -v ipkg >/dev/null 2>&1; then ipkg -o /media/cryptofs/apps install $remotePath; elif command -v opkg >/dev/null 2>&1; then opkg install $remotePath; else echo 'Saved IPK to $remotePath (extract with ar -x)'; fi")
            add("if command -v luna-send >/dev/null 2>&1; then luna-send -n 1 palm://com.palm.applicationManager/rescan '{}'; fi")
        }
    }

    private data class TarEntry(val path: String, val data: ByteArray, val mode: Int)

    private fun buildTarGz(entries: List<TarEntry>): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gz ->
            for (e in entries) {
                val hdr = ByteArray(512)
                writeAscii(hdr, 0, 100, e.path)
                writeOctal(hdr, 100, 8, e.mode.toLong())
                writeOctal(hdr, 108, 8, 0L)
                writeOctal(hdr, 116, 8, 0L)
                writeOctal(hdr, 124, 12, e.data.size.toLong())
                writeOctal(hdr, 136, 12, System.currentTimeMillis() / 1000L)
                for (i in 148 until 156) hdr[i] = ' '.code.toByte()
                hdr[156] = '0'.code.toByte() // regular file
                writeAscii(hdr, 257, 6, "ustar")
                hdr[263] = '0'.code.toByte()
                hdr[264] = '0'.code.toByte()
                var sum = 0
                for (b in hdr) sum += (b.toInt() and 0xFF)
                writeOctal(hdr, 148, 7, sum.toLong())
                hdr[155] = ' '.code.toByte()

                gz.write(hdr)
                gz.write(e.data)
                val pad = (512 - (e.data.size % 512)) % 512
                if (pad > 0) gz.write(ByteArray(pad))
            }
            // Two 512-byte zero blocks terminate tar archive
            gz.write(ByteArray(1024))
        }
        return baos.toByteArray()
    }

    private fun writeArMember(out: OutputStream, name: String, data: ByteArray) {
        val header = String.format(
            Locale.US,
            "%-16s%-12d%-6d%-6d%-8o%-10d`\n",
            name.take(16),
            System.currentTimeMillis() / 1000L,
            0,
            0,
            0x81A4,
            data.size,
        )
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(data)
        if (data.size % 2 == 1) out.write('\n'.code)
    }

    private fun writeAscii(buf: ByteArray, offset: Int, maxLen: Int, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val count = bytes.size.coerceAtMost(maxLen)
        System.arraycopy(bytes, 0, buf, offset, count)
    }

    private fun writeOctal(buf: ByteArray, offset: Int, length: Int, value: Long) {
        val str = value.toString(8).padStart(length - 1, '0')
        val bytes = str.toByteArray(Charsets.US_ASCII)
        val count = bytes.size.coerceAtMost(length - 1)
        System.arraycopy(bytes, 0, buf, offset, count)
        buf[offset + length - 1] = 0
    }
}
