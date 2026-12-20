package dev.example.glass.ui.nav

/**
 * 导航胶囊的**唯一材质口径** —— 顶栏与底栏共用这一份。
 *
 * ## 为什么有这个东西（2026-10-29 重构）
 *
 * 底栏这条导航是用户明确认可的部件（"非常完美"）。它用的是 QWEA0 的
 * `LiquidGlassTabBar`（本地 fork AAR），不经过我们自己的 shader 管线。
 *
 * 顶栏（显示页 4 段 / 设置页 3 段）用的是**同一个组件类**，但过去是各配一套：
 * 顶栏为了压住背后的紫蓝光晕，额外覆盖了三项观感值
 * （`enableDynamicBackground = false` / `saturation = 0.45` / `glassTint = 0x34FFFFFF`）。
 * 结果同一个类、同一份 AAR，同屏并排仍能读出"两种玻璃"。
 *
 * 现在改为**单一来源 + 单一比例**：
 *
 * ```
 * 底栏：applyNavGlassSpec(scale = 1.00)   ← 冻结基线，一个数都不许动
 * 顶栏：applyNavGlassSpec(scale = 0.94)   ← 唯一允许的差异：条矮了 22%，材质同比收一档
 * ```
 *
 * 除 `scale` 之外，两项导航的材质、几何比例、选中胶囊比例**完全同源**，改一处两边一起变。
 *
 * ## 纪律
 *
 * **只接受 bugfix，不接受新特性。** 任何改动都要重跑导航区域截图的逐像素对比
 * （做法见 `ui/nav/README.md`）。
 *
 * 本文件刻意**零 Android 依赖**（只有常量与计算），纯 JVM 单测可直接断言它。
 */
object NavGlassSpec {

    // ════════════════════════════════════════════════════════════
    //  一、几何比例（两条导航共用的"模具"）
    // ════════════════════════════════════════════════════════════

    /**
     * 胶囊相对槽高的比例。底栏实测：槽 62dp、胶囊 54dp → 0.8710。
     *
     * 这个比例**必须由底栏推出**，不能被顶栏反向污染 —— 顶栏的胶囊尺寸
     * 就是"槽高 × 该比例"，任何一边改动都会同步到另一边。
     */
    const val CAPSULE_HEIGHT_RATIO: Float = 54f / 62f

    /** 槽外侧左右边距（dp）。底栏冻结值 12；顶栏同样取 12 —— 两条导航对齐同一条竖线。 */
    const val SLOT_SIDE_MARGIN_DP: Float = 12f

    /**
     * 槽与胶囊之间的内缩（dp）。底栏实测 4dp（槽顶 758.0 → 胶囊顶 762.0）。
     *
     * 顶栏过去是"外层容器 padding 4dp + 条自己撑满"，与底栏的"条内缩 4dp"
     * 是两种不同机制，换算出来的胶囊又矮又偏。现在统一用后者。
     */
    const val INNER_PAD_DP: Float = 4f

    /** 列间距（dp）。两条导航都是 8dp。 */
    const val COLUMN_GAP_DP: Float = 8f

    /**
     * 槽圆角相对槽高的比例。底栏 62dp 高 → 22dp 圆角 → 0.3548。
     * 顶栏 40dp 高 → 14.2dp，仍是同一套「同一比例族」而不是另一档圆角。
     */
    const val CORNER_HEIGHT_RATIO: Float = 22f / 62f

    /**
     * 顶栏槽高（dp）。2026-10-29 定稿 **40dp**。
     *
     * 演变：48 → 62（图标+文字两行）→ 50 → 44 → **40**。
     *
     * 62dp 那版的教训：droplet 高 = 62 × 0.871 = 54dp，条内缩只有 4dp，
     * 圆弧半径 27dp 在离条顶 4dp 处就得收，弧顶被条边裁成直角方块。
     * 之后一路收窄：顶栏是**页内分段器**，视觉权重应当比底部主导航（62dp）
     * 低一档；44dp 仍嫌厚（14sp 大字顶满），40dp + 11sp 后文字上下各留
     * 约 4dp 惰性边距，才回到"细胶囊分段器"的气质。
     *
     * 注意：**这个值不等于底栏槽高**，所以"等高"那条结论作废；
     * 两条导航仍是同一个 Spec、同一套材质，只是槽高各按自己的版式取。
     */
    const val TOP_BAR_HEIGHT_DP: Float = 40f

    /** 顶栏距屏幕顶部（状态栏除外）的距离（dp）。原型 s3/s4/s6/s7/s8 实测。 */
    const val TOP_BAR_TOP_MARGIN_DP: Float = 56f

    // ════════════════════════════════════════════════════════════
    //  二、材质（底栏冻结基线，顶栏同值 + scale）
    // ════════════════════════════════════════════════════════════

    const val ENABLE_DYNAMIC_BACKGROUND: Boolean = true
    const val ENABLE_BACKDROP_BLUR: Boolean = true
    const val HIGH_QUALITY_BLUR: Boolean = true
    const val ENABLE_CHROMATIC_DISPERSION: Boolean = true
    const val ENABLE_EDGE_HIGHLIGHT: Boolean = true
    const val ENABLE_SHADOW: Boolean = true

    /**
     * 折射采样高度 40dp 时，条在屏幕最底部会向屏幕外取像素，读到上一帧残留缓冲
     * → 底部出现紫色"文字残影"。压到 6dp：保留边缘形变，不再越界采样。
     */
    const val REFRACTION_HEIGHT_DP: Float = 6f

    /**
     * 0x2A（16% 白）。路线 B 下曾试过 0x3C + blurAmount 0.12：
     * 残影没有改善（std 30.7→29.7），只是把导航推亮（86.7→98.4），已回滚。
     *
     * 注意：模拟器截图里的"文字残影"很可能是 MuMu 合成伪影
     * （同类现象：截图正中那条竖线）。真机截图里导航是干净的。
     */
    const val GLASS_TINT: Int = 0x2AFFFFFF

    /** 选中胶囊的染色。与底栏同一个 alpha（0x2E = 18% 白）—— 这是"选中件更亮"的那一档。 */
    const val SELECTED_TINT_COLOR: Int = 0x2EFFFFFF

    /**
     * 顶栏材质同比收一档时用的系数。
     *
     * 1.00 = 底栏（冻结）；0.94 = 顶栏。
     *
     * **只影响折射高度与 tint alpha 两个"绝对厚度"量**，不影响开关、
     * 不影响饱和度、不影响色散强度。
     *
     * 2026-10-29 复核：顶栏槽高由 62 降到 50 之后，边缘占比重新变紧，
     * 按比例再微收 0.94 正好把两条并排时的"厚度差"抹平，值不变。
     */
    const val TOP_MATERIAL_SCALE: Float = 0.94f

    // ════════════════════════════════════════════════════════════
    //  三、由比例推出的成品值
    // ════════════════════════════════════════════════════════════

    /** 顶栏胶囊高度（dp）= 槽高 × 底栏比例 */
    fun topCapsuleHeightDp(): Float = TOP_BAR_HEIGHT_DP * CAPSULE_HEIGHT_RATIO

    /** 顶栏槽圆角（dp）= 槽高 × 底栏比例 */
    fun topCornerRadiusDp(): Float = TOP_BAR_HEIGHT_DP * CORNER_HEIGHT_RATIO

    /**
     * 顶栏顶距 + 槽高 = 顶栏**下沿**（dp，不含状态栏 inset）。
     *
     * 这个数是全 App 唯一的口径：`MainActivity` 用它摆条，
     * `SegmentScaffold` 用它算出内容要让出的高度，`AppNav` 用它定位顶栏模糊带。
     * 过去这三处各写一个魔数（56 / 72 / 106），改尺寸时必然漏改一处。
     */
    fun topBarBottomDp(): Float = TOP_BAR_TOP_MARGIN_DP + TOP_BAR_HEIGHT_DP

    /**
     * 顶栏材质 tint 的成品值（按 scale 收一档后仍钳在合法 alpha 区间）。
     *
     * `glassTint` 是 ARGB int，只有高 8 位是 alpha，所以"同比"只作用于 alpha。
     */
    fun tintFor(scale: Float): Int {
        val a = ((GLASS_TINT ushr 24) and 0xFF) * scale
        return ((a.toInt().coerceIn(0, 255)) shl 24) or (GLASS_TINT and 0x00FFFFFF)
    }
}
