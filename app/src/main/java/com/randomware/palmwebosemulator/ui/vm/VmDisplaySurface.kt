package com.randomware.palmwebosemulator.ui.vm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.randomware.palmwebosemulator.core.vm.FramebufferInfo
import com.randomware.palmwebosemulator.core.vm.HypervisorStatus
import com.randomware.palmwebosemulator.core.vm.RfbFramebufferClient
import com.randomware.palmwebosemulator.core.vm.VmRunState

/**
 * Hardware-accelerated SurfaceView rendering live QEMU RFB (VNC) framebuffer frames
 * and forwarding 1:1 absolute touch coordinates to QEMU's virtual `usb-tablet`.
 */
class QemuSurfaceView(
    context: Context,
    private val onPointerEvent: (fbX: Int, fbY: Int, buttonMask: Int) -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val renderLock = Any()

    @Volatile
    private var surfaceReady = false

    @Volatile
    private var lastFbWidth = 0

    @Volatile
    private var lastFbHeight = 0

    @Volatile
    private var destRect = RectF()

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        drawBlackFrame()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceReady = true
        if (lastFbWidth > 0 && lastFbHeight > 0) {
            updateDestRect(width, height, lastFbWidth, lastFbHeight)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
    }

    fun renderFrame(bitmap: Bitmap) {
        if (!surfaceReady || bitmap.isRecycled) return
        synchronized(renderLock) {
            val canvas = runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                val vw = canvas.width
                val vh = canvas.height
                if (bitmap.isRecycled || vw <= 0 || vh <= 0) return
                lastFbWidth = bitmap.width
                lastFbHeight = bitmap.height
                updateDestRect(vw, vh, bitmap.width, bitmap.height)
                canvas.drawColor(AndroidColor.BLACK)
                val src = Rect(0, 0, bitmap.width, bitmap.height)
                canvas.drawBitmap(bitmap, src, destRect, drawPaint)
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
        }
    }

    private fun drawBlackFrame() {
        synchronized(renderLock) {
            val canvas = runCatching { holder.lockCanvas() }.getOrNull() ?: return
            try {
                canvas.drawColor(AndroidColor.BLACK)
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
        }
    }

    private fun updateDestRect(viewW: Int, viewH: Int, fbW: Int, fbH: Int) {
        val scale = minOf(viewW.toFloat() / fbW.toFloat(), viewH.toFloat() / fbH.toFloat())
        val drawW = fbW * scale
        val drawH = fbH * scale
        val left = (viewW - drawW) * 0.5f
        val top = (viewH - drawH) * 0.5f
        destRect = RectF(left, top, left + drawW, top + drawH)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val rect = destRect
        val fbW = lastFbWidth
        val fbH = lastFbHeight
        if (fbW <= 0 || fbH <= 0 || rect.width() <= 1f || rect.height() <= 1f) {
            return super.onTouchEvent(event)
        }

        val normX = ((event.x - rect.left) / rect.width()).coerceIn(0f, 1f)
        val normY = ((event.y - rect.top) / rect.height()).coerceIn(0f, 1f)
        val fbX = (normX * (fbW - 1)).toInt()
        val fbY = (normY * (fbH - 1)).toInt()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                onPointerEvent(fbX, fbY, 1)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onPointerEvent(fbX, fbY, 0)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}

@Composable
fun VmDisplaySurface(
    vmName: String,
    hypervisorStatus: HypervisorStatus,
    framebufferInfo: FramebufferInfo,
    isVcpuSuspended: Boolean,
    keyboardBarOpen: Boolean,
    onAttachFrameListener: (((Bitmap) -> Unit)?) -> Unit,
    onPointerEvent: (Int, Int, Int) -> Unit,
    onSendText: (String) -> Unit,
    onSendKeyPress: (Int) -> Unit,
    onSendKeyCombo: (Int, Int) -> Unit,
    onResumeVcpu: () -> Unit,
    onOpenSerialDrawer: () -> Unit,
    onBackToManager: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var surfaceViewRef by remember { mutableStateOf<QemuSurfaceView?>(null) }

    DisposableEffect(surfaceViewRef) {
        val view = surfaceViewRef
        if (view != null) {
            onAttachFrameListener { bmp -> view.renderFrame(bmp) }
        }
        onDispose {
            onAttachFrameListener(null)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    QemuSurfaceView(ctx, onPointerEvent).also { surfaceViewRef = it }
                },
            )

            // Compact top-right resolution & frame HUD badge
            if (framebufferInfo.connected && !isVcpuSuspended) {
                Surface(
                    color = Color(0xAA0B1017),
                    shape = RoundedCornerShape(bottomStart = 10.dp),
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Text(
                        text = "${framebufferInfo.width}x${framebufferInfo.height} • RFB",
                        color = Color(0xFF90CAF9),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            // Booting / connecting overlay
            if (!framebufferInfo.connected &&
                (hypervisorStatus.runState == VmRunState.STARTING || hypervisorStatus.runState == VmRunState.RUNNING)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xD905080D)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Booting $vmName",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Waiting for QEMU TCG VGA framebuffer (RFB)...",
                            color = Color(0xFFAAB8C5),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(onClick = onOpenSerialDrawer) {
                            Text("View Live Serial Boot Logs (ttyS0)")
                        }
                    }
                }
            }

            // vCPU Suspended overlay
            if (isVcpuSuspended) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xBF030508)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = "VM SUSPENDED",
                            color = Color(0xFF4CC9F0),
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            letterSpacing = 2.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "vCPU execution paused via QMP stop",
                            color = Color(0xFFAAB8C5),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onResumeVcpu) {
                            Text("Resume VM (QMP cont)")
                        }
                    }
                }
            }

            // Stopped / Error overlay
            if (hypervisorStatus.runState == VmRunState.ERROR || hypervisorStatus.runState == VmRunState.STOPPED) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xE605080D)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = if (hypervisorStatus.runState == VmRunState.ERROR) "Hypervisor Error" else "VM Powered Off",
                            color = if (hypervisorStatus.runState == VmRunState.ERROR) Color(0xFFFF6B6B) else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        )
                        if (!hypervisorStatus.lastError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = hypervisorStatus.lastError,
                                color = Color(0xFFFFB4B4),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onOpenSerialDrawer) {
                                Text("Inspect Logs")
                            }
                            Button(onClick = onBackToManager) {
                                Text("VM Manager")
                            }
                        }
                    }
                }
            }
        }

        if (keyboardBarOpen) {
            VmVirtualKeyboardBar(
                onSendText = onSendText,
                onSendKeyPress = onSendKeyPress,
                onSendKeyCombo = onSendKeyCombo,
            )
        }
    }
}

@Composable
private fun VmVirtualKeyboardBar(
    onSendText: (String) -> Unit,
    onSendKeyPress: (Int) -> Unit,
    onSendKeyCombo: (Int, Int) -> Unit,
) {
    var inputText by remember { mutableStateOf("") }

    Surface(
        color = Color(0xFF121822),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item {
                    SmallKeyButton("ESC") { onSendKeyPress(RfbFramebufferClient.KEYSYM_ESCAPE) }
                }
                item {
                    SmallKeyButton("TAB") { onSendKeyPress(RfbFramebufferClient.KEYSYM_TAB) }
                }
                item {
                    SmallKeyButton("CTRL+C") {
                        onSendKeyCombo(RfbFramebufferClient.KEYSYM_CTRL_L, 'c'.code)
                    }
                }
                item {
                    SmallKeyButton("HOME") { onSendKeyPress(RfbFramebufferClient.KEYSYM_HOME) }
                }
                item {
                    SmallKeyButton("F6 Rot") { onSendKeyPress(RfbFramebufferClient.KEYSYM_F6) }
                }
                item {
                    SmallKeyButton("←") { onSendKeyPress(RfbFramebufferClient.KEYSYM_LEFT) }
                }
                item {
                    SmallKeyButton("↑") { onSendKeyPress(RfbFramebufferClient.KEYSYM_UP) }
                }
                item {
                    SmallKeyButton("↓") { onSendKeyPress(RfbFramebufferClient.KEYSYM_DOWN) }
                }
                item {
                    SmallKeyButton("→") { onSendKeyPress(RfbFramebufferClient.KEYSYM_RIGHT) }
                }
                item {
                    SmallKeyButton("BKSP") { onSendKeyPress(RfbFramebufferClient.KEYSYM_BACKSPACE) }
                }
                item {
                    SmallKeyButton("ENTER") { onSendKeyPress(RfbFramebufferClient.KEYSYM_RETURN) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Type into guest VGA/UI...", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (inputText.isNotEmpty()) {
                                onSendText(inputText + "\n")
                                inputText = ""
                            } else {
                                onSendKeyPress(RfbFramebufferClient.KEYSYM_RETURN)
                            }
                        }
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = {
                        if (inputText.isNotEmpty()) {
                            onSendText(inputText + "\n")
                            inputText = ""
                        } else {
                            onSendKeyPress(RfbFramebufferClient.KEYSYM_RETURN)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text("Send", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SmallKeyButton(label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        modifier = Modifier.height(30.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = Color(0xFF1F2B3B),
            contentColor = Color(0xFFE3ECF5),
        ),
    ) {
        Text(label, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}
