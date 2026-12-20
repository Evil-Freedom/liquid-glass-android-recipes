package dev.example.glass.ui.nav

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.example.liquidglass.LiquidGlassTabBar

/**
 * 顶栏 tab 标签的三项版式修正：**撑满行盒 + 居中 + 字号收小**。
 *
 * ## 为什么要做（2026-10-29 实测）
 *
 * `LiquidGlassTabBar.setTabs()` 对两种 TabItem 走两条分支：
 *
 * ```java
 * if (item.getIcon() != null) {
 *     root.setGravity(17);              // ← 17 = Gravity.CENTER，只在这一支里设
 *     TextView label = new TextView(ctx);
 *     label.setTextSize(10f);           // 图标版字号 10sp
 * } else {
 *     TextView label = new TextView(ctx);   // 纯文字分支：
 *     label.setTextSize(14f);           // ← 没设 gravity、字号 14sp、行盒只有 8dp
 * }
 * ```
 *
 * 纯文字分支的三个问题（全部实测复现过）：
 *
 * 1. **列盒上下 padding 各 12dp + 行盒被压剩 8dp** → 反编译确认纯文字分支调
 *    `root.setPadding(dp4, dp12, dp4, dp12)`（按"图标+文字双行"设计的）；
 *    40dp 单行条里列盒内容区只剩 32−24 = **8dp**，11sp 文字自然行高约 16sp，
 *    **上下都被裁掉** —— 这就是"内容显示不全/被裁切"。
 *    uiautomator 实测：列盒 [32,120][211,184]（64px），TextView 只有 **16px**。
 *    修法：上下 padding 清零（保留左右 4dp 作文字与胶囊端的呼吸位），
 *    再让文字盒 `MATCH_PARENT` 撑满列盒。
 *    （droplet 取的是**列盒**的尺寸，改 padding/文字盒不影响胶囊几何。）
 * 2. **没设 gravity** → TextView 退回默认左对齐，文字贴列边画，
 *    而选中胶囊按整列铺 → 看起来「文字贴在胶囊左边」。
 *    实测（「设置」页三段）：无障碍列中心 389.5、字中心 319.5，**偏左 35dp**。
 *    修法：TextView `gravity = CENTER`（盒撑满后即水平垂直双居中）。
 * 3. **字号 14sp** → 在 40dp 细条里顶得满满。底栏图标版是 10sp，
 *    顶栏没有图标辅助、纯靠文字表意，取 **11sp**。
 *
 * ## 为什么不用改 AAR
 *
 * `updateTabStyles()` 在每次选中切换时只重设 `setTextColor`，
 * **不碰 gravity / textSize / layoutParams / padding** —— 所以这里设一次就
 * 永久生效。改 AAR 反而会破坏 `.sha256` 冻结校验。
 */
fun LiquidGlassTabBar.polishTabLabels() {
    // 结构：LiquidGlassTabBar(FrameLayout)
    //         ├── tabsRow (LinearLayout, horizontal)
    //         │     └── TabHolder.root (LinearLayout)  × N
    //         │           └── TextView (label)
    //         └── droplet (LiquidGlassView)
    val row = (0 until childCount)
        .map { getChildAt(it) }
        .firstOrNull { it is LinearLayout } as? LinearLayout ?: return

    // ① 行与列**显式撑满**条的内区。
    //
    // 库原本靠「列盒 12dp 上下 padding + 8dp 文字盒」凑出 32dp 行高；
    // 一旦把 padding 清零、文字盒改 MATCH_PARENT，列盒就退化成 wrap_content
    // ——实测塌成 35px（应 64px），droplet 跟着变矮、整条内容往上浮，
    // 看起来就是"选中胶囊没居中"。所以这里必须把高度钉死成 MATCH_PARENT，
    // 由条自己的固定高度（40dp）减去内部 padding 决定。
    row.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
    row.layoutParams = row.layoutParams

    for (i in 0 until row.childCount) {
        val cell = row.getChildAt(i) as? ViewGroup ?: continue
        cell.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
        cell.layoutParams = cell.layoutParams
        // ② 列盒上下 padding 清零（库按双行版式写死的 12dp），保留左右 4dp
        cell.setPadding(cell.paddingLeft, 0, cell.paddingRight, 0)
        for (j in 0 until cell.childCount) {
            val label = cell.getChildAt(j) as? TextView ?: continue
            // ③ 文字盒**宽高都撑满列盒**：
            //    宽度必须是 MATCH_PARENT —— 若保持库默认的 wrap_content，
            //    文字盒只是列里的一小块、贴在左边，`gravity` 在盒内居中也没用，
            //    看起来就是"选中胶囊里的字没居中"（用户实测反馈）。
            //    撑满之后 gravity=CENTER 才是"在整列里居中"。
            label.layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT
            label.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            label.layoutParams = label.layoutParams
            // ④ 盒内水平 + 垂直居中（左右 padding 各 4dp 对称，居中即列居中）
            label.gravity = Gravity.CENTER
            // ⑤ 字号：库写死 14sp 偏大 → 11sp 又偏小 → 定 12sp
            label.textSize = 12f   // setTextSize(float) 默认单位就是 sp
        }
    }
}
