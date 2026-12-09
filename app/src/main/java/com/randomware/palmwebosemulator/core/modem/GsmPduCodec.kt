package com.randomware.palmwebosemulator.core.modem

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale

data class EncodedSmsPdu(
    val pduHex: String,
    val tpduLengthBytes: Int,
)

data class DecodedSmsSubmit(
    val destinationNumber: String,
    val body: String,
)

/**
 * 3GPP TS 23.040 / GSM 03.40 SMS PDU encoder (SMS-DELIVER) and decoder (SMS-SUBMIT),
 * supporting both GSM 7-bit packed septets and UCS-2 (16-bit UTF-16BE) payloads.
 */
object GsmPduCodec {

    private const val GSM7_ALPHABET =
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ\u001BÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?" +
            "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà"

    fun encodeSmsDeliver(
        senderNumber: String,
        body: String,
        timestampMs: Long = System.currentTimeMillis(),
    ): EncodedSmsPdu {
        val out = ByteArrayOutputStream()
        // SMSC length = 0 (use default SMSC)
        out.write(0x00)

        val tpduStart = out.size()
        // First octet: SMS-DELIVER (MTI=00), MMS=1 (no more messages) -> 0x04
        out.write(0x04)

        // Originating Address (OA)
        val isInternational = senderNumber.trim().startsWith("+")
        val digits = senderNumber.filter { it.isDigit() }.ifEmpty { "4085550199" }
        out.write(digits.length)
        out.write(if (isInternational) 0x91 else 0x81)
        out.write(encodeSemiOctets(digits))

        // Protocol Identifier (TP-PID = 0x00)
        out.write(0x00)

        // Data Coding Scheme (TP-DCS) + Timestamp + User Data
        val gsm7Indices = toGsm7Indices(body)
        if (gsm7Indices != null && gsm7Indices.size <= 160) {
            out.write(0x00) // GSM 7-bit default alphabet
            out.write(encodeScts(timestampMs))
            out.write(gsm7Indices.size) // UDL in septets
            out.write(packGsm7(gsm7Indices))
        } else {
            out.write(0x08) // UCS-2 (UTF-16BE)
            out.write(encodeScts(timestampMs))
            val ucs2 = body.take(70).toByteArray(StandardCharsets.UTF_16BE)
            out.write(ucs2.size) // UDL in octets
            out.write(ucs2)
        }

        val bytes = out.toByteArray()
        val tpduLength = bytes.size - tpduStart
        return EncodedSmsPdu(
            pduHex = bytes.joinToString("") { String.format(Locale.US, "%02X", it) },
            tpduLengthBytes = tpduLength,
        )
    }

    fun decodeSmsSubmit(pduHex: String): DecodedSmsSubmit? {
        val clean = pduHex.trim().filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        if (clean.length < 12 || clean.length % 2 != 0) return null
        val bytes = ByteArray(clean.length / 2) { idx ->
            clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }

        var pos = 0
        val smscLen = bytes[pos++].toInt() and 0xFF
        pos += smscLen
        if (pos >= bytes.size) return null

        val firstOctet = bytes[pos++].toInt() and 0xFF
        val vpf = (firstOctet shr 3) and 0x03
        // Message Reference (TP-MR)
        if (pos >= bytes.size) return null
        pos++

        // Destination Address (DA)
        if (pos + 2 > bytes.size) return null
        val daDigitsLen = bytes[pos++].toInt() and 0xFF
        val daType = bytes[pos++].toInt() and 0xFF
        val daOctets = (daDigitsLen + 1) / 2
        if (pos + daOctets > bytes.size) return null
        val numberRaw = decodeSemiOctets(bytes, pos, daOctets, daDigitsLen)
        val number = if ((daType and 0x70) == 0x10) "+$numberRaw" else numberRaw
        pos += daOctets

        // PID & DCS
        if (pos + 2 > bytes.size) return null
        pos++ // PID
        val dcs = bytes[pos++].toInt() and 0xFF

        // Validity Period (if present)
        when (vpf) {
            2 -> pos += 1 // relative
            1, 3 -> pos += 7 // enhanced/absolute
        }
        if (pos >= bytes.size) return null

        val udl = bytes[pos++].toInt() and 0xFF
        val udBytes = bytes.copyOfRange(pos, bytes.size)
        val body = if ((dcs and 0x0C) == 0x08) {
            val len = udl.coerceAtMost(udBytes.size)
            String(udBytes, 0, len, StandardCharsets.UTF_16BE)
        } else {
            unpackGsm7(udBytes, udl)
        }
        return DecodedSmsSubmit(destinationNumber = number, body = body)
    }

    private fun toGsm7Indices(text: String): IntArray? {
        val result = IntArray(text.length)
        for (i in text.indices) {
            val idx = GSM7_ALPHABET.indexOf(text[i])
            if (idx < 0) return null
            result[i] = idx
        }
        return result
    }

    private fun packGsm7(septets: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        var bitBuffer = 0
        var bitsInBuffer = 0
        for (s in septets) {
            bitBuffer = bitBuffer or ((s and 0x7F) shl bitsInBuffer)
            bitsInBuffer += 7
            while (bitsInBuffer >= 8) {
                out.write(bitBuffer and 0xFF)
                bitBuffer = bitBuffer ushr 8
                bitsInBuffer -= 8
            }
        }
        if (bitsInBuffer > 0) {
            out.write(bitBuffer and 0xFF)
        }
        return out.toByteArray()
    }

    private fun unpackGsm7(data: ByteArray, septetCount: Int): String {
        val sb = StringBuilder(septetCount)
        var bitPos = 0
        for (i in 0 until septetCount) {
            val byteIdx = bitPos / 8
            val bitOff = bitPos % 8
            if (byteIdx >= data.size) break
            var value = (data[byteIdx].toInt() and 0xFF) ushr bitOff
            if (bitOff > 1 && byteIdx + 1 < data.size) {
                value = value or ((data[byteIdx + 1].toInt() and 0xFF) shl (8 - bitOff))
            }
            val code = value and 0x7F
            sb.append(if (code < GSM7_ALPHABET.length) GSM7_ALPHABET[code] else '?')
            bitPos += 7
        }
        return sb.toString()
    }

    private fun encodeSemiOctets(digits: String): ByteArray {
        val padded = if (digits.length % 2 == 1) "${digits}F" else digits
        val out = ByteArray(padded.length / 2)
        for (i in out.indices) {
            val low = hexNibble(padded[i * 2])
            val high = hexNibble(padded[i * 2 + 1])
            out[i] = ((high shl 4) or low).toByte()
        }
        return out
    }

    private fun decodeSemiOctets(bytes: ByteArray, offset: Int, octets: Int, maxDigits: Int): String {
        val sb = StringBuilder(maxDigits)
        for (i in 0 until octets) {
            val b = bytes[offset + i].toInt() and 0xFF
            val lo = b and 0x0F
            val hi = (b ushr 4) and 0x0F
            if (lo <= 9 && sb.length < maxDigits) sb.append(lo)
            if (hi <= 9 && sb.length < maxDigits) sb.append(hi)
        }
        return sb.toString()
    }

    private fun encodeScts(timestampMs: Long): ByteArray {
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val yy = cal.get(Calendar.YEAR) % 100
        val mm = cal.get(Calendar.MONTH) + 1
        val dd = cal.get(Calendar.DAY_OF_MONTH)
        val hh = cal.get(Calendar.HOUR_OF_DAY)
        val min = cal.get(Calendar.MINUTE)
        val sec = cal.get(Calendar.SECOND)
        val tzQuarterHours = (cal.timeZone.getOffset(timestampMs) / (15 * 60 * 1000))
        val tzAbs = kotlin.math.abs(tzQuarterHours)
        val tzBcd = swapBcd(tzAbs) or (if (tzQuarterHours < 0) 0x08 else 0x00)
        return byteArrayOf(
            swapBcd(yy).toByte(),
            swapBcd(mm).toByte(),
            swapBcd(dd).toByte(),
            swapBcd(hh).toByte(),
            swapBcd(min).toByte(),
            swapBcd(sec).toByte(),
            tzBcd.toByte(),
        )
    }

    private fun swapBcd(value: Int): Int {
        val tens = (value / 10) % 10
        val ones = value % 10
        return (ones shl 4) or tens
    }

    private fun hexNibble(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        'F', 'f' -> 0x0F
        else -> 0x00
    }
}
