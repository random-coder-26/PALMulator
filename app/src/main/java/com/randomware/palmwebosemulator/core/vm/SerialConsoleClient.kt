package com.randomware.palmwebosemulator.core.vm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

data class SerialLogLine(
    val id: Long,
    val text: String,
    val isHostNote: Boolean = false,
)

/**
 * Connects to QEMU's UART0 (`ttyS0` / `ttyAMA0`) TCP chardev socket to stream real
 * bootloader, Linux kernel `printk`/`dmesg`, `upstart`, and `LunaSysMgr` boot logs,
 * and allows interactive shell input directly into the running guest VM.
 */
class SerialConsoleClient(private val scope: CoroutineScope) {

    private val nextId = AtomicLong(1L)
    private val ansiRegex = Regex("\u001B\\[[0-9;?]*[A-Za-z]")

    private var socket: Socket? = null
    private var outputStream: OutputStream? = null
    private var readerJob: Job? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _lines = MutableStateFlow<List<SerialLogLine>>(emptyList())
    val lines: StateFlow<List<SerialLogLine>> = _lines.asStateFlow()

    fun clear() {
        _lines.value = emptyList()
    }

    fun appendHostNote(message: String) {
        appendLine("[HOST] $message", isHostNote = true)
    }

    fun connect(host: String = "127.0.0.1", port: Int) {
        disconnect()
        readerJob = scope.launch(Dispatchers.IO) {
            var attempts = 0
            while (isActive && attempts < 45) {
                attempts++
                try {
                    val s = Socket()
                    s.connect(InetSocketAddress(host, port), 800)
                    s.soTimeout = 0
                    socket = s
                    outputStream = s.getOutputStream()
                    _connected.value = true
                    appendHostNote("UART0 serial console attached (127.0.0.1:$port)")

                    val input = s.getInputStream()
                    val buf = ByteArray(4096)
                    val lineBuilder = StringBuilder()

                    while (isActive) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        for (i in 0 until read) {
                            val ch = (buf[i].toInt() and 0xFF).toChar()
                            when (ch) {
                                '\n' -> {
                                    flushLine(lineBuilder)
                                }
                                '\r' -> Unit
                                else -> {
                                    lineBuilder.append(ch)
                                    if (lineBuilder.length >= 240) {
                                        flushLine(lineBuilder)
                                    }
                                }
                            }
                        }
                        // Flush interactive shell prompts like `/ # ` that don't end with '\n'
                        if (lineBuilder.isNotEmpty() && (lineBuilder.endsWith("# ") || lineBuilder.endsWith("$ ") || lineBuilder.endsWith("login: "))) {
                            flushLine(lineBuilder)
                        }
                    }
                    if (lineBuilder.isNotEmpty()) flushLine(lineBuilder)
                    break
                } catch (_: Exception) {
                    closeSocketOnly()
                    delay(220L)
                }
            }
            _connected.value = false
        }
    }

    fun sendLine(command: String) {
        scope.launch(Dispatchers.IO) {
            val out = outputStream ?: return@launch
            runCatching {
                out.write((command + "\r\n").toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    fun sendRawBytes(bytes: ByteArray) {
        scope.launch(Dispatchers.IO) {
            val out = outputStream ?: return@launch
            runCatching {
                out.write(bytes)
                out.flush()
            }
        }
    }

    fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        closeSocketOnly()
        _connected.value = false
    }

    private fun flushLine(sb: StringBuilder) {
        val cleaned = ansiRegex.replace(sb.toString(), "").trimEnd()
        sb.setLength(0)
        if (cleaned.isNotEmpty()) {
            appendLine(cleaned, isHostNote = false)
        }
    }

    private fun appendLine(text: String, isHostNote: Boolean) {
        val entry = SerialLogLine(id = nextId.getAndIncrement(), text = text, isHostNote = isHostNote)
        _lines.update { cur ->
            val next = cur + entry
            if (next.size > MAX_LINES) next.takeLast(MAX_LINES) else next
        }
    }

    private fun closeSocketOnly() {
        runCatching { outputStream?.close() }
        runCatching { socket?.close() }
        outputStream = null
        socket = null
    }

    companion object {
        private const val MAX_LINES = 800
    }
}
