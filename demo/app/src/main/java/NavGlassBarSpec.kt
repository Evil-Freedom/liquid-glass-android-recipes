package dev.example.glass.ui.nav

/**
 * 底部导航胶囊的**冻结规格** —— 现在只是 [NavGlassSpec] 的一层别名。
 *
 * ## 为什么还留着这个名字
 *
 * `NavGlassBarFreezeTest` 与 `ui/nav/README.md` 都按 `NavGlassBarSpec.XXX` 引用，
 * 而冻结测试本身是护栏，不该为了改名被顺手改一遍。
 *
 * ## 与 2026-10-24 冻结版的关系
 *
 * 数值**一个没动**，只是搬进了 [NavGlassSpec]（顶栏底栏共用同一份）。
 * 原先那个"顶栏专属偏差"的说法已经作废 —— 见 [applyNavGlassSpec] 的说明。
 *
 * 冻结日期：2026-10-24 · 统一日期：2026-10-29
 */
object NavGlassBarSpec {

    // ---- 材质（全部转出到 NavGlassSpec）----
    const val ENABLE_DYNAMIC_BACKGROUND: Boolean = NavGlassSpec.ENABLE_DYNAMIC_BACKGROUND
    const val ENABLE_BACKDROP_BLUR: Boolean = NavGlassSpec.ENABLE_BACKDROP_BLUR
    const val HIGH_QUALITY_BLUR: Boolean = NavGlassSpec.HIGH_QUALITY_BLUR
    const val ENABLE_CHROMATIC_DISPERSION: Boolean = NavGlassSpec.ENABLE_CHROMATIC_DISPERSION
    const val ENABLE_EDGE_HIGHLIGHT: Boolean = NavGlassSpec.ENABLE_EDGE_HIGHLIGHT
    const val REFRACTION_HEIGHT_DP: Float = NavGlassSpec.REFRACTION_HEIGHT_DP
    const val GLASS_TINT: Int = NavGlassSpec.GLASS_TINT
    const val SELECTED_TINT_COLOR: Int = NavGlassSpec.SELECTED_TINT_COLOR

    // ---- 布局 ----
    const val WRAPPER_PADDING_DP: Float = NavGlassSpec.INNER_PAD_DP
    const val SIDE_MARGIN_DP: Float = NavGlassSpec.SLOT_SIDE_MARGIN_DP
    const val BOTTOM_MARGIN_DP: Float = 20f

    // ---- 采样源 ----
    // 由 MainActivity 绑定 独立内容层。
    // 不在这里持有 View 引用：冻结的是"指向页面内容"这个语义，不是某个实例。
}
