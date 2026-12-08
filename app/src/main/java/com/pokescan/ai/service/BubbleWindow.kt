package com.pokescan.ai.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.view.WindowManager.LayoutParams
import android.widget.*
import com.pokescan.ai.R
import de.hdodenhof.circleimageview.CircleImageView
import kotlin.math.*

@SuppressLint("ClickableViewAccessibility")
class BubbleWindow(private val context: Context, tap: () -> Unit, close: () -> Unit) {
    private val wm = context.getSystemService(WindowManager::class.java)!!
    private val metrics get() = context.resources.displayMetrics
    private fun dp(n: Int) = (n * metrics.density).roundToInt()
    private val accent = Color.rgb(99, 245, 208)
    private val subColor = Color.rgb(206, 219, 238)
    private val root = FrameLayout(context)
    private val params = LayoutParams(
        dp(56), dp(56), LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.LEFT }
    private var x = metrics.widthPixels - dp(72)
    private var y = dp(132)
    private val icon = CircleImageView(context).apply {
        setImageResource(R.drawable.pokescan)
        alpha = .88f
        contentDescription = "Capturar partida"
        setOnClickListener { tap() }
    }
    private val spinner = ProgressBar(context).apply {
        indeterminateTintList = android.content.res.ColorStateList.valueOf(accent)
        setPadding(dp(8), dp(8), dp(8), dp(8))
    }
    private val titleView = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(accent)
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setSingleLine(true)
        setHorizontallyScrolling(false)
        maxLines = 1
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        setAutoSizeTextTypeUniformWithConfiguration(10, 20, 1, TypedValue.COMPLEX_UNIT_SP)
    }
    private val subView = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(subColor)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        visibility = View.GONE
    }
    private val messageBox = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(6), dp(12), dp(6))
        addView(titleView, LinearLayout.LayoutParams(-1, -2))
        addView(subView, LinearLayout.LayoutParams(-1, -2))
    }
    private val card = GradientDrawable().apply {
        cornerRadius = dp(20).toFloat()
        setColor(Color.rgb(16, 24, 38))
        setStroke(dp(1), accent)
    }
    private var initialX = 0f
    private var initialY = 0f
    private var originX = 0
    private var originY = 0
    private var dragged = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        listOf(icon, spinner, messageBox, titleView, subView).forEach { v ->
            v.setOnLongClickListener { close(); true }
        }
        icon.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = event.rawX
                    initialY = event.rawY
                    originX = x
                    originY = y
                    dragged = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialX
                    val dy = event.rawY - initialY
                    if (hypot(dx, dy) > slop) {
                        dragged = true
                        v.cancelLongPress()
                        x = (originX + dx).roundToInt().coerceIn(0, max(0, metrics.widthPixels - dp(56)))
                        y = (originY + dy).roundToInt().coerceIn(0, max(0, metrics.heightPixels - dp(56)))
                        position(wide = false, tall = false)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragged) {
                    v.isPressed = false
                    return@setOnTouchListener true
                }
            }
            false
        }
        wm.addView(root, params)
        idle()
    }

    private fun position(wide: Boolean, tall: Boolean) {
        val height = if (tall) dp(78) else dp(56)
        params.width = if (wide) metrics.widthPixels - dp(16) else dp(56)
        params.height = height
        params.x = if (wide) dp(8) else x
        params.y = y.coerceIn(0, max(0, metrics.heightPixels - height))
        wm.updateViewLayout(root, params)
    }

    private fun show(view: View, wide: Boolean, tall: Boolean = false) {
        root.removeAllViews()
        root.background = if (view == icon) null else card
        position(wide, tall)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        root.visibility = View.VISIBLE
    }

    fun idle() = show(icon, wide = false)
    fun hide() { root.visibility = View.INVISIBLE }
    fun loading() = show(spinner, wide = false)

    fun message(title: String, subtitle: String = "", action: (() -> Unit)? = null) {
        titleView.text = title
        val hasSub = subtitle.isNotBlank()
        subView.text = subtitle
        subView.visibility = if (hasSub) View.VISIBLE else View.GONE
        messageBox.setOnClickListener { action?.invoke() }
        messageBox.alpha = 0f
        show(messageBox, wide = true, tall = hasSub)
        messageBox.animate().alpha(1f).setDuration(120).start()
    }

    fun remove() { wm.removeViewImmediate(root) }
}
