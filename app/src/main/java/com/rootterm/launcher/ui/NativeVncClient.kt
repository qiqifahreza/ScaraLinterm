package com.rootterm.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import android.os.SystemClock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

class NativeVncClient(
    private val host: String,
    private val port: Int,
    private val onFrameReady: (Bitmap, Int, Int) -> Unit,
    private val onPreviewReady: ((Bitmap) -> Unit)? = null,
    private val onDisconnected: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    @Volatile
    private var socket: Socket? = null
    @Volatile
    private var writerThread: Thread? = null
    private val writeQueue = LinkedBlockingQueue<ByteArray>()
    private var framebuffer: Bitmap? = null
    private var fbCanvas: Canvas? = null
    private var fbWidth = 0
    private var fbHeight = 0

    private var rawBuffer = ByteArray(1024 * 1024)
    private var pixelBuffer = IntArray(256 * 1024)
    private var lastPreviewTimestamp = 0L

    fun start() {
        if (!running.compareAndSet(false, true)) return

        Thread {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            } catch (_: Exception) {
            }

            try {
                val sock = Socket(host, port).apply {
                    tcpNoDelay = true
                    receiveBufferSize = 1024 * 1024
                }
                socket = sock
                val input = DataInputStream(BufferedInputStream(sock.getInputStream(), 512 * 1024))
                val output = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 16 * 1024))

                val serverVer = ByteArray(12)
                input.readFully(serverVer)
                output.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
                output.flush()

                val numSec = input.readUnsignedByte()
                if (numSec == 0) {
                    val len = input.readInt()
                    val reason = ByteArray(len)
                    input.readFully(reason)
                    throw IllegalStateException(String(reason))
                }
                val secTypes = ByteArray(numSec)
                input.readFully(secTypes)
                if (!secTypes.contains(1.toByte())) {
                    throw IllegalStateException("VNC server requires authentication")
                }
                output.writeByte(1)
                output.flush()

                val secResult = input.readInt()
                if (secResult != 0) throw IllegalStateException("VNC authentication failed: $secResult")

                output.writeByte(1)
                output.flush()

                val initW = input.readUnsignedShort()
                val initH = input.readUnsignedShort()
                val pf = ByteArray(16)
                input.readFully(pf)
                val nameLen = input.readInt()
                if (nameLen > 0) input.skipBytes(nameLen)

                allocateFramebuffer(initW, initH)

                val setPf = byteArrayOf(
                    0, 0, 0, 0,
                    32, 24, 0, 1,
                    0, 255.toByte(), 0, 255.toByte(), 0, 255.toByte(),
                    16, 8, 0,
                    0, 0, 0
                )
                output.write(setPf)

                val encOut = DataOutputStream(output)
                encOut.writeByte(2)
                encOut.writeByte(0)
                encOut.writeShort(3)
                encOut.writeInt(1)     // CopyRect
                encOut.writeInt(0)     // Raw
                encOut.writeInt(-223)  // DesktopSize
                encOut.flush()

                val writer = Thread {
                    try {
                        while (running.get()) {
                            val pkt = writeQueue.take()
                            synchronized(output) {
                                output.write(pkt)
                                while (writeQueue.isNotEmpty()) {
                                    output.write(writeQueue.poll() ?: break)
                                }
                                output.flush()
                            }
                        }
                    } catch (_: Exception) {
                    }
                }.apply { isDaemon = true; start() }
                writerThread = writer

                requestUpdate(output, incremental = false, w = fbWidth, h = fbHeight)

                while (running.get()) {
                    val msgType = input.readUnsignedByte()
                    when (msgType) {
                        0 -> {
                            input.readUnsignedByte()
                            val numRects = input.readUnsignedShort()
                            var resized = false
                            for (r in 0 until numRects) {
                                val rx = input.readUnsignedShort()
                                val ry = input.readUnsignedShort()
                                val rw = input.readUnsignedShort()
                                val rh = input.readUnsignedShort()
                                val encoding = input.readInt()

                                when (encoding) {
                                    0 -> {
                                        val byteCount = rw * rh * 4
                                        if (byteCount > 0) {
                                            if (rawBuffer.size < byteCount) {
                                                rawBuffer = ByteArray(byteCount)
                                            }
                                            input.readFully(rawBuffer, 0, byteCount)
                                            blitRawRect(rx, ry, rw, rh)
                                        }
                                    }
                                    1 -> {
                                        val sx = input.readUnsignedShort()
                                        val sy = input.readUnsignedShort()
                                        copyRect(sx, sy, rx, ry, rw, rh)
                                    }
                                    -223 -> {
                                        allocateFramebuffer(rw, rh)
                                        resized = true
                                    }
                                    else -> {
                                        throw IllegalStateException("Unsupported encoding: $encoding")
                                    }
                                }
                            }
                            // Pipeline request frame berikutnya sebelum menggambar ke GPU
                            requestUpdate(output, incremental = !resized, w = fbWidth, h = fbHeight)
                            if (!resized) {
                                framebuffer?.let { fb ->
                                    onFrameReady(fb, fbWidth, fbHeight)
                                    val now = SystemClock.uptimeMillis()
                                    if (onPreviewReady != null && now - lastPreviewTimestamp > 700L) {
                                        lastPreviewTimestamp = now
                                        onPreviewReady.invoke(fb)
                                    }
                                }
                            }
                        }
                        1 -> {
                            input.readUnsignedByte()
                            input.readUnsignedShort()
                            val n = input.readUnsignedShort()
                            input.skipBytes(n * 6)
                        }
                        2 -> {}
                        3 -> {
                            input.skipBytes(3)
                            val len = input.readInt()
                            if (len > 0) input.skipBytes(len)
                        }
                    }
                }
                writer.interrupt()
            } catch (e: Exception) {
                if (running.get()) {
                    onDisconnected(e.message ?: "VNC connection closed")
                }
            } finally {
                stop()
            }
        }.apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    private fun allocateFramebuffer(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        if (w == fbWidth && h == fbHeight && framebuffer != null) return
        fbWidth = w
        fbHeight = h
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        framebuffer = bmp
        fbCanvas = Canvas(bmp)
    }

    private fun blitRawRect(rx: Int, ry: Int, rw: Int, rh: Int) {
        val fb = framebuffer ?: return
        val count = rw * rh
        if (pixelBuffer.size < count) pixelBuffer = IntArray(count)
        var bi = 0
        for (i in 0 until count) {
            val b = rawBuffer[bi].toInt() and 0xFF
            val g = rawBuffer[bi + 1].toInt() and 0xFF
            val r = rawBuffer[bi + 2].toInt() and 0xFF
            pixelBuffer[i] = -0x1000000 or (r shl 16) or (g shl 8) or b
            bi += 4
        }
        fb.setPixels(pixelBuffer, 0, rw, rx, ry, rw, rh)
    }

    private fun copyRect(sx: Int, sy: Int, dx: Int, dy: Int, w: Int, h: Int) {
        val fb = framebuffer ?: return
        val canvas = fbCanvas ?: return
        if (w <= 0 || h <= 0) return
        val slice = Bitmap.createBitmap(fb, sx, sy, w, h)
        canvas.drawBitmap(slice, dx.toFloat(), dy.toFloat(), null)
        slice.recycle()
    }

    private fun requestUpdate(output: DataOutputStream, incremental: Boolean, w: Int, h: Int) {
        synchronized(output) {
            output.writeByte(3)
            output.writeByte(if (incremental) 1 else 0)
            output.writeShort(0)
            output.writeShort(0)
            output.writeShort(w)
            output.writeShort(h)
            output.flush()
        }
    }

    fun sendPointerEvent(buttonMask: Int, x: Int, y: Int) {
        if (!running.get() || fbWidth <= 0 || fbHeight <= 0) return
        val cx = x.coerceIn(0, fbWidth - 1)
        val cy = y.coerceIn(0, fbHeight - 1)
        val pkt = byteArrayOf(
            5,
            buttonMask.toByte(),
            (cx shr 8).toByte(), (cx and 0xFF).toByte(),
            (cy shr 8).toByte(), (cy and 0xFF).toByte()
        )
        writeQueue.offer(pkt)
    }

    fun sendKeyEvent(down: Boolean, keysym: Int) {
        if (!running.get()) return
        val pkt = byteArrayOf(
            4,
            if (down) 1 else 0,
            0, 0,
            (keysym shr 24).toByte(),
            ((keysym shr 16) and 0xFF).toByte(),
            ((keysym shr 8) and 0xFF).toByte(),
            (keysym and 0xFF).toByte()
        )
        writeQueue.offer(pkt)
    }

    fun sendText(text: String) {
        for (ch in text) {
            val code = ch.code
            val keysym = when (code) {
                '\n'.code -> 0xFF0D
                '\t'.code -> 0xFF09
                in 0x20..0x7E -> code
                else -> 0x01000000 or code
            }
            sendKeyEvent(true, keysym)
            sendKeyEvent(false, keysym)
        }
    }

    fun stop() {
        if (running.getAndSet(false)) {
            writerThread?.interrupt()
            writerThread = null
            writeQueue.clear()
            try {
                socket?.close()
            } catch (_: Exception) {
            }
            socket = null
        }
    }
}
