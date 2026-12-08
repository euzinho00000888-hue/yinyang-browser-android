package com.yinyang.browser.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import kotlin.math.min

/**
 * Puxar para recarregar com o yin-yang: o símbolo desce e gira conforme você puxa
 * a página no topo, e ao soltar além do limite a página recarrega.
 */
class PullRefreshLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    var canRefresh: () -> Boolean = { true }
    var onRefresh: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private val indicatorSize = (44 * density).toInt()
    private val threshold = 84 * density
    private val maxPull = 140 * density
    private var pull = 0f

    private val indicator = YinYangView(context).apply {
        layoutParams = LayoutParams(indicatorSize, indicatorSize).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL }
        translationZ = 12 * density
        alpha = 0f
        translationY = -indicatorSize.toFloat()
        isClickable = false
    }

    init { addView(indicator) }

    override fun onStartNestedScroll(child: View, target: View, nestedScrollAxes: Int): Boolean =
        (nestedScrollAxes and View.SCROLL_AXIS_VERTICAL) != 0 && canRefresh()

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) {
        if (pull > 0f && dy > 0) {
            val used = min(dy.toFloat(), pull / 0.5f)
            pull -= used * 0.5f
            consumed[1] = used.toInt()
            render()
        }
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int) {
        if (dyUnconsumed < 0 && canRefresh()) {
            pull = min(maxPull, pull + (-dyUnconsumed) * 0.5f)
            render()
        }
    }

    override fun onStopNestedScroll(child: View) {
        val trigger = pull >= threshold
        pull = 0f
        indicator.animate().translationY(-indicatorSize.toFloat()).alpha(0f).setDuration(180).start()
        indicator.rotation = 0f
        if (trigger) onRefresh()
    }

    private fun render() {
        val progress = (pull / threshold).coerceIn(0f, 1f)
        indicator.animate().cancel()
        indicator.translationY = pull - indicatorSize
        indicator.alpha = progress
        indicator.rotation = pull * 2.6f
    }
}
