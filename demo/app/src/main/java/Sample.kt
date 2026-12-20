package dev.example.glassdemo

import android.content.Context
import android.graphics.*
import android.view.View


/** Synthetic content only. The navigation and lens are drawn entirely by the AAR. */
class Sample(context: Context) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xff60ebc7.toInt(), 0xffbca6ff.toInt(), 0xff7ebdff.toInt(),
        0xffffbc78.toInt(), 0xffff92b8.toInt())
    private var page = 0
    private var grid = false
    private var title = ""
    fun show(i: Int, name: String, test: Boolean) {
        page = i
        title = name
        grid = test
        contentDescription = "当前页面 $name"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val w = width / d
        c.scale(d, d)
        c.drawColor(0xff0b0e14.toInt())
        val accent = colors[page]
        fun label(s: String, x: Float, y: Float, size: Float, color: Int) {
            ink.color = color
            ink.textSize = size
            c.drawText(s, x, y, ink)
        }
        if (grid) {
            for (i in 0..(w.toInt() / 12)) {
                ink.color = if (i % 4 == 0) accent else 0xff74859b.toInt()
                c.drawRect(i*12f, 0f, i*12f+2, 1650f, ink)
            }
            ink.color = 0xff7388a3.toInt()
            for (i in 0..137) c.drawRect(0f, i*12f, w, i*12f+1, ink)
            return
        }
        label("SETTINGS     /     0${page+1}", 22f, 44f, 13f, accent)
        label(title, 20f, 106f, 38f, Color.WHITE)
        label("上下滚动观察折射，拖动底栏切换", 22f, 138f, 14f, 0xffaab7ca.toInt())
        val groups = listOf(
            listOf("无线网络", "移动网络", "个人热点", "流量管理"),
            listOf("蓝牙开关", "配对设备", "附近设备", "连接偏好"),
            listOf("屏幕亮度", "深色模式", "字体大小", "屏幕刷新率"),
            listOf("媒体音量", "通知铃声", "触摸反馈", "勿扰模式"),
            listOf("语言和输入", "日期和时间", "无障碍", "系统更新")
        )
        repeat(5) { i ->
            val section = (page+i)%5
            val y = 166f + i*289f
            ink.color = 0xff171f2b.toInt()
            c.drawRoundRect(16f, y, w-16, y+273, 24f, 24f, ink)
            groups[section].forEachIndexed { j, name ->
                val row = y + 34f + 68*j
                val tone = colors[(section+j)%5]
                ink.color = tone
                ink.alpha = 48
                c.drawCircle(52f, row, 17f, ink)
                ink.color = tone
                c.drawCircle(52f, row, 7f, ink)
                label(name, 86f, row+6f, 16f, Color.WHITE)
                label("›", w-52, row+7f, 24f, 0xff91a5b9.toInt())
                if (j<3) {
                    ink.color = 0xff283341.toInt()
                    c.drawRect(86f, row+34, w-34, row+35, ink)
                }
            }
        }
    }
}
