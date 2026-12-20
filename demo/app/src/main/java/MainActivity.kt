package dev.example.glassdemo

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.liquidglass.LiquidGlassTabBar
import dev.example.glass.ui.nav.NavGlassBarSpec
import dev.example.glass.ui.nav.applyNavGlassSpec

class MainActivity : Activity() {
    private val titles = listOf("网络", "蓝牙", "显示", "声音", "设置")
    private val icons = listOf(R.drawable.ic_nav_network, R.drawable.ic_nav_bluetooth,
        R.drawable.ic_nav_display, R.drawable.ic_nav_sound, R.drawable.ic_nav_settings)
    private var index = 0
    private var grid = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        index = state?.getInt("tab") ?: 0
        grid = state?.getBoolean("grid") ?: false
        val root = FrameLayout(this)
        val density = resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()
        val content = FrameLayout(this)
        val sample = Sample(this).apply { minimumHeight = dp(1650f) }
        val scroll = ScrollView(this)
        scroll.addView(sample, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(scroll)
        val toggle = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(0xffe4fffa.toInt())
            setBackgroundColor(0xff233042.toInt())
        }
        content.addView(toggle, FrameLayout.LayoutParams(dp(92f), dp(40f), Gravity.END).apply {
            topMargin = dp(20f)
            rightMargin = dp(20f)
        })
        fun render() {
            toggle.text = if (grid) "返回预览" else "折射网格"
            sample.show(index, titles[index], grid)
        }
        toggle.setOnClickListener { grid = !grid; render() }
        render()
        root.addView(content)
        val bar = LiquidGlassTabBar(this).apply {
            applyNavGlassSpec(density, scale = 1f)
            backdropSource = content
            val items = titles.mapIndexed { i, name ->
                LiquidGlassTabBar.TabItem(name, requireNotNull(getDrawable(icons[i])))
            }
            setTabs(items)
            onTabSelected = { i -> index = i; render() }
        }
        val wrapper = FrameLayout(this)
        val pad = dp(NavGlassBarSpec.WRAPPER_PADDING_DP)
        wrapper.setPadding(pad, pad, pad, pad)
        wrapper.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        root.addView(wrapper, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
            leftMargin = dp(NavGlassBarSpec.SIDE_MARGIN_DP)
            rightMargin = leftMargin
            bottomMargin = dp(NavGlassBarSpec.BOTTOM_MARGIN_DP)
        })
        root.setOnApplyWindowInsetsListener { view, insets ->
            val safe = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, view)
                .getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(root)
        bar.post { bar.selectedIndex = index }
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("tab", index)
        out.putBoolean("grid", grid)
        super.onSaveInstanceState(out)
    }
}
