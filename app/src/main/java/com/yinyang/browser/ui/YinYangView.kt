package com.yinyang.browser.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.google.android.material.color.MaterialColors

/** Símbolo yin-yang desenhado em Canvas; gira enquanto a página carrega. */
class YinYangView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val oval = RectF()
    private var animator: ValueAnimator? = null
    private var wantSpin = false

    /** Duração de uma volta completa, em ms. */
    var spinDuration: Long = 1600L

    /** Quando true, inverte as cores (usado nas abas privadas, "Yang"). */
    var inverted: Boolean = false
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val stroke = maxOf(1.5f, size / 40f)
        val r = size / 2f - stroke
        if (r <= 0f) return
        val light = if (inverted) Color.BLACK else Color.WHITE
        val dark = if (inverted) Color.WHITE else Color.BLACK
        ring.strokeWidth = stroke
        ring.color = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutline, Color.GRAY).let {
            Color.argb(255, Color.red(it).coerceAtLeast(110), Color.green(it).coerceAtLeast(110), Color.blue(it).coerceAtLeast(110))
        }

        fill.color = light
        canvas.drawCircle(cx, cy, r, fill)
        fill.color = dark
        oval.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(oval, -90f, 180f, true, fill)          // metade direita escura
        canvas.drawCircle(cx, cy + r / 2f, r / 2f, fill)      // cauda escura (embaixo)
        fill.color = light
        canvas.drawCircle(cx, cy - r / 2f, r / 2f, fill)      // cabeça clara (em cima)
        fill.color = dark
        canvas.drawCircle(cx, cy - r / 2f, r / 6f, fill)      // ponto escuro na parte clara
        fill.color = light
        canvas.drawCircle(cx, cy + r / 2f, r / 6f, fill)      // ponto claro na parte escura
        canvas.drawCircle(cx, cy, r, ring)
    }

    fun setSpinning(spin: Boolean) {
        wantSpin = spin
        if (spin) startAnim() else stopAnim()
    }

    private fun startAnim() {
        if (animator?.isRunning == true || !isAttachedToWindow) return
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = spinDuration
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { rotation = it.animatedValue as Float }
            start()
        }
    }

    private fun stopAnim() {
        animator?.cancel()
        animator = null
        rotation = 0f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (wantSpin) startAnim()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
