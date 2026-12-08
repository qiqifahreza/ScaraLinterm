package com.rootterm.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.rootterm.launcher.data.LinuxWindowRegistry
import kotlin.math.abs

@SuppressLint("ViewConstructor")
class NativeVncSurfaceView(
    context: Context,
    private val displayNum: Int,
    host: String,
    port: Int,
    private val onSizeUpdated: (Int, Int) -> Unit,
    private val onDisconnected: (String) -> Unit
) : SurfaceView(context), SurfaceHolder.Callback {

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val drawLock = Any()
    @Volatile
    private var surfaceReady = false
    var imeBottomPx: Int = 0
        set(value) {
            if (field != value) {
                field = value
                lastBitmap?.let { drawFramebuffer(it, fbWidth, fbHeight) }
            }
        }

    private var fbWidth = 840
    private var fbHeight = 1680
    private var drawnHeight = 1
    private var panOffsetY = 0
    private var lastBitmap: Bitmap? = null
    private val dstRect = Rect()

    // Posisi kursor virtual dalam koordinat framebuffer
    private var cursorX = 420f
    private var cursorY = 840f
    private var cursorInitialized = false

    // State gestur 1 jari & 2 jari
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var lastTapUpTime = 0L
    private var totalMoveDist = 0f
    private var isDraggingLeft = false

    private var twoFingerDown = false
    private var twoFingerMoved = false
    private var twoFingerLastX = 0f
    private var twoFingerLastY = 0f
    private var scrollAccumY = 0f
    private var scrollAccumX = 0f

    private val client = NativeVncClient(
        host = host,
        port = port,
        onFrameReady = { bmp, w, h -> drawFramebuffer(bmp, w, h) },
        onPreviewReady = { bmp -> LinuxWindowRegistry.updatePreview(displayNum, bmp) },
        onDisconnected = onDisconnected
    )

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        client.start()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        dstRect.set(0, 0, width, height)
        if (width > 100 && height > 100) {
            onSizeUpdated(width, height)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        synchronized(drawLock) {
            surfaceReady = false
            lastBitmap = null
        }
        client.stop()
    }

    fun showSoftKeyboard() {
        post {
            isFocusableInTouchMode = true
            requestFocus()
            requestFocusFromTouch()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.restartInput(this)
            val shown = imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
            if (!shown) {
                windowInsetsController?.show(WindowInsets.Type.ime())
            }
        }
    }

    fun toggleSoftKeyboard() {
        post {
            val isVisible = rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            if (isVisible) {
                imm.hideSoftInputFromWindow(windowToken, 0)
                windowInsetsController?.hide(WindowInsets.Type.ime())
            } else {
                showSoftKeyboard()
            }
        }
    }

    fun sendKeySym(keysym: Int) {
        client.sendKeyEvent(true, keysym)
        client.sendKeyEvent(false, keysym)
    }

    private fun drawFramebuffer(bmp: Bitmap, w: Int, h: Int) {
        synchronized(drawLock) {
            lastBitmap = bmp
            if (!surfaceReady || width <= 0 || height <= 0) return
            fbWidth = w
            fbHeight = h
            if (!cursorInitialized) {
                cursorX = w / 2f
                cursorY = h / 2f
                cursorInitialized = true
            }
            val canvas = try {
                holder.lockHardwareCanvas()
            } catch (_: Exception) {
                return
            } ?: return

            try {
                canvas.drawColor(android.graphics.Color.BLACK)
                val scale = minOf(
                    width.toFloat() / w.coerceAtLeast(1),
                    height.toFloat() / h.coerceAtLeast(1)
                )
                var drawW = (w * scale).toInt().coerceAtLeast(1)
                var drawH = (h * scale).toInt().coerceAtLeast(1)
                if (kotlin.math.abs(width - drawW) <= 24 && kotlin.math.abs(height - drawH) <= 24) {
                    drawW = width
                    drawH = height
                }
                val offsetX = (width - drawW) / 2
                drawnHeight = drawH

                // Smart pan saat keyboard muncul agar kursor di bagian bawah tetap terlihat
                val ime = imeBottomPx
                var offsetY = 0
                if (ime > 0) {
                    val cursorScreenY = (cursorY / fbHeight.coerceAtLeast(1)) * drawH
                    val visibleBottom = (height - ime - 60).coerceAtLeast(200)
                    if (cursorScreenY > visibleBottom) {
                        offsetY = -(cursorScreenY - visibleBottom).toInt().coerceIn(0, ime)
                    }
                }
                panOffsetY = offsetY

                dstRect.set(offsetX, offsetY, offsetX + drawW, offsetY + drawH)
                canvas.drawBitmap(bmp, null, dstRect, paint)
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (_: Exception) {
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        requestFocus()
        val now = SystemClock.uptimeMillis()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                downTime = now
                totalMoveDist = 0f
                twoFingerDown = false
                twoFingerMoved = false
                // Double-tap lalu tahan & geser -> Left-button drag
                isDraggingLeft = (now - lastTapUpTime) < 280L
                if (isDraggingLeft) {
                    client.sendPointerEvent(1, cursorX.toInt(), cursorY.toInt())
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount == 2) {
                    twoFingerDown = true
                    twoFingerMoved = false
                    twoFingerLastX = (event.getX(0) + event.getX(1)) / 2f
                    twoFingerLastY = (event.getY(0) + event.getY(1)) / 2f
                    scrollAccumX = 0f
                    scrollAccumY = 0f
                    if (isDraggingLeft) {
                        isDraggingLeft = false
                        client.sendPointerEvent(0, cursorX.toInt(), cursorY.toInt())
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 && twoFingerDown) {
                    val midX = (event.getX(0) + event.getX(1)) / 2f
                    val midY = (event.getY(0) + event.getY(1)) / 2f
                    val dx = midX - twoFingerLastX
                    val dy = midY - twoFingerLastY
                    if (abs(dx) > 4f || abs(dy) > 4f) {
                        twoFingerMoved = true
                    }
                    sendScrollSteps(dx, dy, cursorX.toInt(), cursorY.toInt())
                    twoFingerLastX = midX
                    twoFingerLastY = midY
                } else if (event.pointerCount == 1 && !twoFingerDown) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    totalMoveDist += abs(dx) + abs(dy)

                    val scaleX = fbWidth.toFloat() / width.coerceAtLeast(1)
                    val scaleY = fbHeight.toFloat() / drawnHeight.coerceAtLeast(1)
                    // Sensitivitas trackpad nyaman 1.25x
                    cursorX = (cursorX + dx * scaleX * 1.25f).coerceIn(0f, (fbWidth - 1).toFloat())
                    cursorY = (cursorY + dy * scaleY * 1.25f).coerceIn(0f, (fbHeight - 1).toFloat())

                    val mask = if (isDraggingLeft) 1 else 0
                    client.sendPointerEvent(mask, cursorX.toInt(), cursorY.toInt())
                    lastX = event.x
                    lastY = event.y
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Tap 2 jari tanpa menggeser -> Right Click (mask = 4)
                if (twoFingerDown && event.pointerCount == 2 && !twoFingerMoved) {
                    val cx = cursorX.toInt()
                    val cy = cursorY.toInt()
                    client.sendPointerEvent(4, cx, cy)
                    client.sendPointerEvent(0, cx, cy)
                }
            }

            MotionEvent.ACTION_UP -> {
                val cx = cursorX.toInt()
                val cy = cursorY.toInt()
                if (isDraggingLeft) {
                    isDraggingLeft = false
                    client.sendPointerEvent(0, cx, cy)
                } else if (!twoFingerDown && totalMoveDist < 16f && (now - downTime) < 350L) {
                    // Tap 1 jari -> Left Click (mask = 1) pada posisi kursor
                    client.sendPointerEvent(1, cx, cy)
                    client.sendPointerEvent(0, cx, cy)
                    lastTapUpTime = now
                }
                twoFingerDown = false
            }

            MotionEvent.ACTION_CANCEL -> {
                if (isDraggingLeft) {
                    isDraggingLeft = false
                    client.sendPointerEvent(0, cursorX.toInt(), cursorY.toInt())
                }
                twoFingerDown = false
            }
        }
        return true
    }

    private fun sendScrollSteps(dx: Float, dy: Float, x: Int, y: Int) {
        val step = 24f
        scrollAccumY += dy
        while (scrollAccumY >= step) {
            client.sendPointerEvent(8, x, y)  // Wheel Up
            client.sendPointerEvent(0, x, y)
            scrollAccumY -= step
        }
        while (scrollAccumY <= -step) {
            client.sendPointerEvent(16, x, y) // Wheel Down
            client.sendPointerEvent(0, x, y)
            scrollAccumY += step
        }
        scrollAccumX += dx
        while (scrollAccumX >= step) {
            client.sendPointerEvent(32, x, y) // Wheel Left
            client.sendPointerEvent(0, x, y)
            scrollAccumX -= step
        }
        while (scrollAccumX <= -step) {
            client.sendPointerEvent(64, x, y) // Wheel Right
            client.sendPointerEvent(0, x, y)
            scrollAccumX += step
        }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_NULL
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (!text.isNullOrEmpty()) {
                    client.sendText(text.toString())
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(beforeLength) { sendKeySym(0xFF08) }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                return dispatchKeyEvent(event)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val keysym = mapAndroidKeyToX11(keyCode, event)
        if (keysym != 0) {
            client.sendKeyEvent(true, keysym)
            client.sendKeyEvent(false, keysym)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun mapAndroidKeyToX11(keyCode: Int, event: KeyEvent): Int {
        return when (keyCode) {
            KeyEvent.KEYCODE_DEL -> 0xFF08
            KeyEvent.KEYCODE_TAB -> 0xFF09
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> 0xFF0D
            KeyEvent.KEYCODE_ESCAPE -> 0xFF1B
            KeyEvent.KEYCODE_MOVE_HOME -> 0xFF50
            KeyEvent.KEYCODE_DPAD_LEFT -> 0xFF51
            KeyEvent.KEYCODE_DPAD_UP -> 0xFF52
            KeyEvent.KEYCODE_DPAD_RIGHT -> 0xFF53
            KeyEvent.KEYCODE_DPAD_DOWN -> 0xFF54
            KeyEvent.KEYCODE_PAGE_UP -> 0xFF55
            KeyEvent.KEYCODE_PAGE_DOWN -> 0xFF56
            KeyEvent.KEYCODE_MOVE_END -> 0xFF57
            KeyEvent.KEYCODE_INSERT -> 0xFF63
            KeyEvent.KEYCODE_FORWARD_DEL -> 0xFFFF
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 0xFFBE + (keyCode - KeyEvent.KEYCODE_F1)
            KeyEvent.KEYCODE_SHIFT_LEFT -> 0xFFE1
            KeyEvent.KEYCODE_SHIFT_RIGHT -> 0xFFE2
            KeyEvent.KEYCODE_CTRL_LEFT -> 0xFFE3
            KeyEvent.KEYCODE_CTRL_RIGHT -> 0xFFE4
            KeyEvent.KEYCODE_ALT_LEFT -> 0xFFE9
            KeyEvent.KEYCODE_ALT_RIGHT -> 0xFFEA
            else -> {
                val uni = event.unicodeChar
                if (uni in 0x20..0x7E) uni else if (uni > 0) (0x01000000 or uni) else 0
            }
        }
    }
}
