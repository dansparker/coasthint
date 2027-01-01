package io.github.dansparker.coasthint.output

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.net.toUri

/**
 * Shows a small speed limit sign or camera symbol for a few seconds on top of whatever app is in front (Google
 * Maps, OsmAnd). Needs the "display over other apps" permission; without it nothing is shown.
 * Main thread only.
 */
class LimitPopup(context: Context) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var shown: View? = null

    fun showLimit(limitKmh: Int, caption: String) = show(LimitSignView(appContext, limitKmh, caption))

    fun showCamera(caption: String) = show(CameraSignView(appContext, caption))

    private fun show(view: View) {
        hide()
        if (!isAllowed(appContext)) return
        view.setOnClickListener { hide() }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Touches beside the sign and all key input stay with the navigation app.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Left edge, half-way up: clear of the turn banner (top) and the arrival bar (bottom).
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = (MARGIN_DP * appContext.resources.displayMetrics.density).toInt()
        }
        try {
            windowManager.addView(view, params)
        } catch (e: RuntimeException) {
            // Permission revoked in between. The sound must still come.
            Log.w("LimitPopup", "Cannot show the speed limit sign", e)
            return
        }
        shown = view
        handler.postDelayed(::hide, SHOW_MILLIS)
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        shown?.let(windowManager::removeView)
        shown = null
    }

    companion object {
        private const val SHOW_MILLIS = 6_000L
        private const val MARGIN_DP = 12

        fun isAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)

        fun requestIntent(context: Context): Intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
    }
}

/** Dark card with a symbol and a short caption below. All drawing is in dp. */
abstract class PopupCard(context: Context, private val caption: String) : View(context) {
    private val dp = resources.displayMetrics.density
    protected val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension((WIDTH * dp).toInt(), (HEIGHT * dp).toInt())

    override fun onDraw(canvas: Canvas) {
        canvas.scale(dp, dp)
        fill.color = CARD
        canvas.drawRoundRect(0f, 0f, WIDTH, HEIGHT, 16f, 16f, fill)
        drawSymbol(canvas, WIDTH / 2, 8f + RADIUS)
        text.color = Color.WHITE
        text.textSize = 18f
        canvas.drawText(caption, WIDTH / 2, HEIGHT - 12f, text)
    }

    /** Draws the symbol around the centre ([cx], [cy]), at most [RADIUS] away from it. */
    protected abstract fun drawSymbol(canvas: Canvas, cx: Float, cy: Float)

    protected companion object {
        const val WIDTH = 116f
        const val HEIGHT = 142f
        const val RADIUS = 50f
        val CARD = Color.rgb(32, 33, 36)
        val RED = Color.rgb(204, 0, 0)
        val YELLOW = Color.rgb(255, 200, 0)
    }
}

/** Round speed limit sign. */
@SuppressLint("ViewConstructor") // only created in code
class LimitSignView(context: Context, limitKmh: Int, caption: String) : PopupCard(context, caption) {
    private val limit = limitKmh.toString()

    init {
        contentDescription = "$limit, $caption"
    }

    override fun drawSymbol(canvas: Canvas, cx: Float, cy: Float) {
        fill.color = RED
        canvas.drawCircle(cx, cy, RADIUS, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, RADIUS - 9f, fill)
        text.color = Color.BLACK
        text.textSize = if (limit.length > 2) 33f else 44f
        canvas.drawText(limit, cx, cy - (text.ascent() + text.descent()) / 2, text)
    }
}

/** Speed camera: a camera with a flash, clearly different from the round limit sign. */
@SuppressLint("ViewConstructor") // only created in code
class CameraSignView(context: Context, caption: String) : PopupCard(context, caption) {
    private val rays = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = YELLOW
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }

    init {
        contentDescription = caption
    }

    override fun drawSymbol(canvas: Canvas, cx: Float, cy: Float) {
        for (dx in listOf(-22f, 0f, 22f)) canvas.drawLine(cx + dx * 0.7f, cy - 32f, cx + dx, cy - 45f, rays)
        fill.color = YELLOW
        canvas.drawRoundRect(cx - 15f, cy - 25f, cx + 15f, cy - 5f, 5f, 5f, fill)
        canvas.drawRoundRect(cx - 42f, cy - 14f, cx + 42f, cy + 42f, 9f, 9f, fill)
        fill.color = CARD
        canvas.drawCircle(cx, cy + 14f, 21f, fill)
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy + 14f, 15f, fill)
        fill.color = CARD
        canvas.drawCircle(cx, cy + 14f, 8f, fill)
    }
}
