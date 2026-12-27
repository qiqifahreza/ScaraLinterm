package com.rootterm.launcher.ui

import androidx.core.graphics.withSave
import androidx.core.graphics.createBitmap
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.termux.terminal.TerminalSession
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import java.util.concurrent.ConcurrentHashMap

class TerminalPreviewHelper(private val context: Context) {

    private class DoubleBuffer(val w: Int, val h: Int) {
        val bmpA: Bitmap = createBitmap(w, h)
        val bmpB: Bitmap = createBitmap(w, h)
        val imgA: ImageBitmap = bmpA.asImageBitmap()
        val imgB: ImageBitmap = bmpB.asImageBitmap()
        val canvasA = Canvas(bmpA)
        val canvasB = Canvas(bmpB)
        var useA = true
    }

    private val buffers = ConcurrentHashMap<Int, DoubleBuffer>()
    private var snapshotView: TerminalView? = null

    private fun getOrCreateView(): TerminalView {
        return snapshotView ?: TerminalView(context, null).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            val px = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                11.5f,
                context.resources.displayMetrics
            ).toInt()
            setTextSize(px)
            setTerminalViewClient(object : TerminalViewClient {
                override fun onScale(scale: Float): Float = 1.0f
                override fun onSingleTapUp(e: MotionEvent?) {}
                override fun shouldBackButtonBeMappedToEscape(): Boolean = false
                override fun shouldEnforceCharBasedInput(): Boolean = true
                override fun shouldUseCtrlSpaceWorkaround(): Boolean = true
                override fun isTerminalViewSelected(): Boolean = false
                override fun copyModeChanged(copyMode: Boolean) {}
                override fun onKeyDown(keyCode: Int, e: android.view.KeyEvent?, session: TerminalSession?): Boolean = false
                override fun onKeyUp(keyCode: Int, e: android.view.KeyEvent?): Boolean = false
                override fun onLongPress(event: MotionEvent?): Boolean = false
                override fun readControlKey(): Boolean = false
                override fun readAltKey(): Boolean = false
                override fun readShiftKey(): Boolean = false
                override fun readFnKey(): Boolean = false
                override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean = false
                override fun onEmulatorSet() {
                    mEmulator?.mColors?.mCurrentColors?.set(TextStyle.COLOR_INDEX_BACKGROUND, AndroidColor.TRANSPARENT)
                    mEmulator?.mColors?.mCurrentColors?.set(TextStyle.COLOR_INDEX_FOREGROUND, AndroidColor.WHITE)
                }
                override fun logError(tag: String?, message: String?) {}
                override fun logWarn(tag: String?, message: String?) {}
                override fun logInfo(tag: String?, message: String?) {}
                override fun logDebug(tag: String?, message: String?) {}
                override fun logVerbose(tag: String?, message: String?) {}
                override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
                override fun logStackTrace(tag: String?, e: Exception?) {}
            })
            snapshotView = this
        }
    }

    fun captureSessionPreview(
        workspaceId: Int,
        session: TerminalSession,
        termWidthPx: Int,
        termHeightPx: Int
    ): ImageBitmap? {
        if (termWidthPx <= 0 || termHeightPx <= 0) return null
        return try {
            val tv = getOrCreateView()
            tv.measure(
                View.MeasureSpec.makeMeasureSpec(termWidthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(termHeightPx, View.MeasureSpec.EXACTLY)
            )
            tv.layout(0, 0, termWidthPx, termHeightPx)
            if (tv.currentSession !== session) {
                tv.attachSession(session)
            }
            tv.mEmulator?.mColors?.mCurrentColors?.set(TextStyle.COLOR_INDEX_BACKGROUND, AndroidColor.TRANSPARENT)
            tv.mEmulator?.mColors?.mCurrentColors?.set(TextStyle.COLOR_INDEX_FOREGROUND, AndroidColor.WHITE)

            val previewW = 220
            val previewH = ((220f * termHeightPx) / termWidthPx).toInt().coerceIn(140, 480)
            var db = buffers[workspaceId]
            if (db == null || db.w != previewW || db.h != previewH) {
                db = DoubleBuffer(previewW, previewH)
                buffers[workspaceId] = db
            }

            val canvas = if (db.useA) db.canvasA else db.canvasB
            val img = if (db.useA) db.imgA else db.imgB
            db.useA = !db.useA

            canvas.withSave {
                canvas.drawColor(0xFF090D12.toInt())
                val scale = previewW.toFloat() / termWidthPx.toFloat()
                canvas.scale(scale, scale)
                tv.draw(canvas)
            }
            img
        } catch (_: Exception) {
            null
        }
    }

    fun releaseWorkspace(workspaceId: Int) {
        buffers.remove(workspaceId)
    }
}
