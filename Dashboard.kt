package com.kiaplay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

private const val GRID = 24f
private fun snap(v: Float) = Math.round(v * GRID) / GRID

/** Tarjeta que envuelve cada widget. En modo edición se arrastra, se redimensiona (◢) y se borra (✕). */
class WidgetHost(
    ctx: Context,
    val spec: WidgetSpec,
    val widget: KiaWidget,
    private val dash: DashboardView
) : FrameLayout(ctx) {

    var editing = false
        set(v) { field = v; handle.visibility = if (v) VISIBLE else GONE; del.visibility = if (v) VISIBLE else GONE }

    private val handle = badge("◢", Gravity.BOTTOM or Gravity.END)
    private val del = badge("✕", Gravity.TOP or Gravity.END)
    private var lx = 0f; private var ly = 0f

    init {
        // Fondo plano semitransparente: barato de dibujar, se ve limpio.
        background = GradientDrawable().apply { setColor(0xB0101418.toInt()); cornerRadius = ctx.dp(20).toFloat() }
        addView(widget, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(handle); addView(del)
        handle.visibility = GONE; del.visibility = GONE

        del.setOnClickListener { dash.removeWidget(this) }
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lx = e.rawX; ly = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    spec.w = (spec.w + (e.rawX - lx) / dash.width).coerceIn(2 / GRID, 1f - spec.x)
                    spec.h = (spec.h + (e.rawY - ly) / dash.height).coerceIn(2 / GRID, 1f - spec.y)
                    lx = e.rawX; ly = e.rawY; dash.requestLayout()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    spec.w = snap(spec.w).coerceAtLeast(2 / GRID); spec.h = snap(spec.h).coerceAtLeast(2 / GRID)
                    dash.requestLayout(); dash.save()
                }
            }
            true
        }
    }

    private fun badge(t: String, g: Int) = TextView(context).apply {
        text = t; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); gravity = Gravity.CENTER
        background = GradientDrawable().apply { setColor(0xCC2E7DF6.toInt()); cornerRadius = context.dp(18).toFloat() }
        layoutParams = LayoutParams(context.dp(40), context.dp(40), g).apply { setMargins(context.dp(6), context.dp(6), context.dp(6), context.dp(6)) }
    }

    private fun hits(v: View, e: MotionEvent) =
        v.visibility == VISIBLE && e.x >= v.left && e.x <= v.right && e.y >= v.top && e.y <= v.bottom

    // En edición, el arrastre es nuestro; solo dejamos pasar los toques a los dos botones.
    override fun onInterceptTouchEvent(e: MotionEvent) = editing && !hits(handle, e) && !hits(del, e)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!editing) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lx = e.rawX; ly = e.rawY; bringToFront() }
            MotionEvent.ACTION_MOVE -> {
                spec.x = (spec.x + (e.rawX - lx) / dash.width).coerceIn(0f, 1f - spec.w)
                spec.y = (spec.y + (e.rawY - ly) / dash.height).coerceIn(0f, 1f - spec.h)
                lx = e.rawX; ly = e.rawY; dash.requestLayout()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                spec.x = snap(spec.x).coerceIn(0f, 1f - spec.w); spec.y = snap(spec.y).coerceIn(0f, 1f - spec.h)
                dash.requestLayout(); dash.save()
            }
        }
        return true
    }
}

class DashboardView(ctx: Context) : ViewGroup(ctx) {
    private val specs = LayoutStore.load(ctx)
    private val gap = ctx.dp(6)
    var editing = false
        set(v) { field = v; for (i in 0 until childCount) (getChildAt(i) as WidgetHost).editing = v }

    init { specs.forEach { addHost(it) } }

    private fun addHost(s: WidgetSpec) {
        val w = WidgetFactory.create(context, s.type)
        addView(WidgetHost(context, s, w, this).also { it.editing = editing })
    }

    fun addWidget(type: String) {
        val s = WidgetSpec("${type}_${System.currentTimeMillis()}", type, 0.10f, 0.10f, 0.30f, 0.30f)
        specs.add(s); addHost(s); save()
        (getChildAt(childCount - 1) as WidgetHost).widget.onStart()
    }

    fun removeWidget(h: WidgetHost) {
        h.widget.onStop(); specs.remove(h.spec); removeView(h); save()
    }

    fun resetLayout() {
        for (i in 0 until childCount) (getChildAt(i) as WidgetHost).widget.onStop()
        removeAllViews(); specs.clear(); specs.addAll(LayoutStore.defaults())
        specs.forEach { addHost(it) }; save(); startWidgets()
    }

    fun save() = LayoutStore.save(context, specs)
    fun startWidgets() { for (i in 0 until childCount) (getChildAt(i) as WidgetHost).widget.onStart() }
    fun stopWidgets() { for (i in 0 until childCount) (getChildAt(i) as WidgetHost).widget.onStop() }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec); val h = MeasureSpec.getSize(hSpec)
        setMeasuredDimension(w, h)
        for (i in 0 until childCount) {
            val c = getChildAt(i) as WidgetHost
            c.measure(
                MeasureSpec.makeMeasureSpec(((c.spec.w * w) - gap * 2).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(((c.spec.h * h) - gap * 2).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        for (i in 0 until childCount) {
            val c = getChildAt(i) as WidgetHost
            val x = (c.spec.x * w).toInt() + gap; val y = (c.spec.y * h).toInt() + gap
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }
}
