package com.randomware.palmwebosemulator.core.vm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

data class FramebufferInfo(
    val connected: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val desktopName: String = "",
    val frameCounter: Long = 0L,
)

/**
 * Pure-Kotlin RFB 3.8 (VNC) client connecting to QEMU's local `-vnc 127.0.0.1:<display>`
 * framebuffer server. Renders 32-bit BGRA/ARGB Raw & CopyRect updates into a reusable
 * Bitmap and handles DesktopSize (-223) dynamic guest resolution switches.
 */
class RfbFramebufferClient(
    private val scope: CoroutineScope,
    private val onFrameReady: (Bitmap) -> Unit,
    private val onStatusLog: (String) -> Unit,
) {
    private var socket: Socket? = null
    private var outStream: DataOutputStream? = null
    private var readerJob: Job? = null
    private val sendLock = Any()

    @Volatile
    private var framebufferBitmap: Bitmap? = null
    private val bitmapLock = Any()

    private val _info = MutableStateFlow(FramebufferInfo())
    val info: StateFlow<FramebufferInfo> = _info.asStateFlow()

    fun getCurrentBitmapSnapshot(): Bitmap? = synchronized(bitmapLock) { framebufferBitmap }

    fun connect(host: String = "127.0.0.1", port: Int) {
        disconnect()
        readerJob = scope.launch(Dispatchers.IO) {
            var attempts = 0
            while (isActive && attempts < 45) {
                attempts++
                try {
                    val s = Socket()
                    s.tcpNoDelay = true
                    s.connect(InetSocketAddress(host, port), 800)
                    s.soTimeout = 0
                    socket = s
                    val input = DataInputStream(BufferedInputStream(s.getInputStream(), 65536))
                    val output = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 8192))
                    outStream = output

                    // 1. ProtocolVersion handshake
                    val verBuf = ByteArray(12)
                    input.readFully(verBuf)
                    val serverVer = String(verBuf, Charsets.US_ASCII).trim()
                    output.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
                    output.flush()

                    // 2. Security negotiation (Security Type 1 = None)
                    val numSec = input.readUnsignedByte()
                    if (numSec == 0) {
                        val errLen = input.readInt().coerceIn(0, 1024)
                        val errBytes = ByteArray(errLen)
                        input.readFully(errBytes)
                        throw IllegalStateException("RFB refused: ${String(errBytes)}")
                    }
                    val secTypes = ByteArray(numSec)
                    input.readFully(secTypes)
                    if (!secTypes.contains(1.toByte())) {
                        throw IllegalStateException("RFB Security Type None (1) unavailable")
                    }
                    output.writeByte(1)
                    output.flush()
                    val secResult = input.readInt()
                    if (secResult != 0) throw IllegalStateException("RFB security result=$secResult")

                    // 3. ClientInit (shared = 1)
                    output.writeByte(1)
                    output.flush()

                    // 4. ServerInit
                    var fbWidth = input.readUnsignedShort().coerceAtLeast(1)
                    var fbHeight = input.readUnsignedShort().coerceAtLeast(1)
                    val serverPixelFormat = ByteArray(16)
                    input.readFully(serverPixelFormat)
                    val nameLen = input.readInt().coerceIn(0, 512)
                    val nameBytes = ByteArray(nameLen)
                    input.readFully(nameBytes)
                    val desktopName = String(nameBytes, Charsets.UTF_8)

                    reallocateBitmap(fbWidth, fbHeight)
                    _info.value = FramebufferInfo(
                        connected = true,
                        width = fbWidth,
                        height = fbHeight,
                        desktopName = desktopName,
                    )
                    onStatusLog("RFB framebuffer connected ($serverVer): ${fbWidth}x${fbHeight} [$desktopName]")

                    // 5. SetPixelFormat: 32bpp, depth 24, little-endian, true-color, R=shift16 G=shift8 B=shift0
                    // Reading little-endian 32-bit ints directly yields Android ARGB_8888 (0xFF000000 | pixel)!
                    synchronized(sendLock) {
                        output.writeByte(0) // SetPixelFormat
                        output.writeByte(0); output.writeByte(0); output.writeByte(0)
                        output.writeByte(32) // bits-per-pixel
                        output.writeByte(24) // depth
                        output.writeByte(0)  // big-endian-flag = 0 (little-endian)
                        output.writeByte(1)  // true-colour-flag = 1
                        output.writeShort(255) // red-max
                        output.writeShort(255) // green-max
                        output.writeShort(255) // blue-max
                        output.writeByte(16) // red-shift
                        output.writeByte(8)  // green-shift
                        output.writeByte(0)  // blue-shift
                        output.writeByte(0); output.writeByte(0); output.writeByte(0)

                        // 6. SetEncodings: Raw(0), CopyRect(1), DesktopSize(-223)
                        output.writeByte(2)
                        output.writeByte(0)
                        output.writeShort(3)
                        output.writeInt(0)     // Raw
                        output.writeInt(1)     // CopyRect
                        output.writeInt(-223)  // DesktopSize pseudo-encoding
                        output.flush()
                    }

                    // Request initial full frame
                    sendFramebufferUpdateRequest(incremental = false, width = fbWidth, height = fbHeight)

                    var rowBytes = ByteArray(fbWidth * 4)
                    var rowInts = IntArray(fbWidth)
                    var frames = 0L

                    // 7. Main RFB message loop
                    while (isActive) {
                        val msgType = input.readUnsignedByte()
                        when (msgType) {
                            0 -> { // FramebufferUpdate
                                input.readUnsignedByte() // padding
                                val numRects = input.readUnsignedShort()
                                var resized = false
                                for (r in 0 until numRects) {
                                    val rx = input.readUnsignedShort()
                                    val ry = input.readUnsignedShort()
                                    val rw = input.readUnsignedShort()
                                    val rh = input.readUnsignedShort()
                                    val encoding = input.readInt()

                                    when (encoding) {
                                        -223 -> { // DesktopSize resize
                                            if (rw > 0 && rh > 0) {
                                                fbWidth = rw
                                                fbHeight = rh
                                                reallocateBitmap(fbWidth, fbHeight)
                                                rowBytes = ByteArray(fbWidth * 4)
                                                rowInts = IntArray(fbWidth)
                                                resized = true
                                                _info.value = _info.value.copy(width = fbWidth, height = fbHeight)
                                                onStatusLog("Guest VGA resolution changed to ${fbWidth}x${fbHeight}")
                                            }
                                        }

                                        0 -> { // Raw encoding
                                            if (rw * 4 > rowBytes.size) rowBytes = ByteArray(rw * 4)
                                            if (rw > rowInts.size) rowInts = IntArray(rw)
                                            synchronized(bitmapLock) {
                                                val bmp = framebufferBitmap
                                                for (line in 0 until rh) {
                                                    input.readFully(rowBytes, 0, rw * 4)
                                                    if (bmp != null && ry + line < bmp.height && rx < bmp.width) {
                                                        val copyW = rw.coerceAtMost(bmp.width - rx)
                                                        var bIdx = 0
                                                        for (px in 0 until copyW) {
                                                            val b = rowBytes[bIdx].toInt() and 0xFF
                                                            val g = rowBytes[bIdx + 1].toInt() and 0xFF
                                                            val red = rowBytes[bIdx + 2].toInt() and 0xFF
                                                            rowInts[px] = (0xFF shl 24) or (red shl 16) or (g shl 8) or b
                                                            bIdx += 4
                                                        }
                                                        bmp.setPixels(rowInts, 0, copyW, rx, ry + line, copyW, 1)
                                                    }
                                                }
                                            }
                                        }

                                        1 -> { // CopyRect
                                            val srcX = input.readUnsignedShort()
                                            val srcY = input.readUnsignedShort()
                                            synchronized(bitmapLock) {
                                                val bmp = framebufferBitmap
                                                if (bmp != null && rw > 0 && rh > 0) {
                                                    val copy = Bitmap.createBitmap(
                                                        bmp,
                                                        srcX.coerceIn(0, bmp.width - 1),
                                                        srcY.coerceIn(0, bmp.height - 1),
                                                        rw.coerceAtMost(bmp.width - srcX).coerceAtLeast(1),
                                                        rh.coerceAtMost(bmp.height - srcY).coerceAtLeast(1),
                                                    )
                                                    val c = Canvas(bmp)
                                                    c.drawBitmap(copy, null, Rect(rx, ry, rx + rw, ry + rh), null)
                                                    copy.recycle()
                                                }
                                            }
                                        }

                                        else -> {
                                            throw IllegalStateException("Unsupported RFB encoding: $encoding")
                                        }
                                    }
                                }

                                frames++
                                _info.value = _info.value.copy(frameCounter = frames)
                                synchronized(bitmapLock) {
                                    framebufferBitmap?.let { onFrameReady(it) }
                                }
                                delay(28L) // ~33 FPS cap to keep mobile CPU cool
                                sendFramebufferUpdateRequest(incremental = !resized, width = fbWidth, height = fbHeight)
                            }

                            1 -> { // SetColourMapEntries
                                input.readUnsignedByte()
                                input.readUnsignedShort()
                                val numColors = input.readUnsignedShort()
                                input.skipBytes(numColors * 6)
                            }

                            2 -> Unit // Bell

                            3 -> { // ServerCutText
                                input.skipBytes(3)
                                val len = input.readInt().coerceAtLeast(0)
                                var remaining = len
                                while (remaining > 0) {
                                    val skipped = input.skipBytes(remaining)
                                    if (skipped <= 0) break
                                    remaining -= skipped
                                }
                            }
                        }
                    }
                    break
                } catch (_: Exception) {
                    closeSocketOnly()
                    delay(260L)
                }
            }
            _info.value = _info.value.copy(connected = false)
        }
    }

    fun sendPointerEvent(x: Int, y: Int, buttonMask: Int) {
        val w = _info.value.width
        val h = _info.value.height
        if (w <= 0 || h <= 0 || !_info.value.connected) return
        val clampedX = x.coerceIn(0, w - 1)
        val clampedY = y.coerceIn(0, h - 1)
        scope.launch(Dispatchers.IO) {
            synchronized(sendLock) {
                val out = outStream ?: return@launch
                runCatching {
                    out.writeByte(5) // PointerEvent
                    out.writeByte(buttonMask and 0xFF)
                    out.writeShort(clampedX)
                    out.writeShort(clampedY)
                    out.flush()
                }
            }
        }
    }

    fun sendKeyEvent(keysym: Int, down: Boolean) {
        if (!_info.value.connected) return
        scope.launch(Dispatchers.IO) {
            synchronized(sendLock) {
                val out = outStream ?: return@launch
                runCatching {
                    out.writeByte(4) // KeyEvent
                    out.writeByte(if (down) 1 else 0)
                    out.writeShort(0)
                    out.writeInt(keysym)
                    out.flush()
                }
            }
        }
    }

    fun sendKeyPress(keysym: Int) {
        scope.launch(Dispatchers.IO) {
            sendKeyEvent(keysym, down = true)
            delay(35L)
            sendKeyEvent(keysym, down = false)
        }
    }

    fun sendKeyCombo(modifierKeysym: Int, keyKeysym: Int) {
        scope.launch(Dispatchers.IO) {
            sendKeyEvent(modifierKeysym, down = true)
            delay(25L)
            sendKeyEvent(keyKeysym, down = true)
            delay(35L)
            sendKeyEvent(keyKeysym, down = false)
            delay(20L)
            sendKeyEvent(modifierKeysym, down = false)
        }
    }

    fun sendTextString(text: String) {
        scope.launch(Dispatchers.IO) {
            text.forEach { ch ->
                val keysym = when (ch) {
                    '\n', '\r' -> KEYSYM_RETURN
                    '\t' -> KEYSYM_TAB
                    '\b' -> KEYSYM_BACKSPACE
                    else -> ch.code
                }
                sendKeyEvent(keysym, true)
                delay(18L)
                sendKeyEvent(keysym, false)
                delay(18L)
            }
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        closeSocketOnly()
        _info.value = FramebufferInfo()
    }

    private fun sendFramebufferUpdateRequest(incremental: Boolean, width: Int, height: Int) {
        synchronized(sendLock) {
            val out = outStream ?: return
            out.writeByte(3) // FramebufferUpdateRequest
            out.writeByte(if (incremental) 1 else 0)
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(width)
            out.writeShort(height)
            out.flush()
        }
    }

    private fun reallocateBitmap(width: Int, height: Int) {
        synchronized(bitmapLock) {
            framebufferBitmap?.recycle()
            framebufferBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
    }

    private fun closeSocketOnly() {
        runCatching { outStream?.close() }
        runCatching { socket?.close() }
        outStream = null
        socket = null
    }

    companion object {
        const val KEYSYM_BACKSPACE = 0xFF08
        const val KEYSYM_TAB = 0xFF09
        const val KEYSYM_RETURN = 0xFF0D
        const val KEYSYM_ESCAPE = 0xFF1B
        const val KEYSYM_HOME = 0xFF50
        const val KEYSYM_LEFT = 0xFF51
        const val KEYSYM_UP = 0xFF52
        const val KEYSYM_RIGHT = 0xFF53
        const val KEYSYM_DOWN = 0xFF54
        const val KEYSYM_F6 = 0xFFC3
        const val KEYSYM_CTRL_L = 0xFFE3
        const val KEYSYM_ALT_L = 0xFFE9
    }
}
