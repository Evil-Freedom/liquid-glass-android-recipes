package dev.example.glass.ui.nav

import android.os.Build
import com.example.liquidglass.BlurMethod
import com.example.liquidglass.LiquidGlassTabBar
import com.example.liquidglass.LiquidGlassView

/**
 * 把 [NavGlassSpec] 的材质应用到 QWEA0 的 `LiquidGlassTabBar`。
 *
 * 单独成文件（而不是写进 Spec 对象里），是为了让 `NavGlassSpec` / `NavGlassBarSpec`
 * 保持零 Android / 零库依赖 —— 纯 JVM 单测可以直接断言它们。
 *
 * ## 两条导航走同一个函数（2026-10-29）
 *
 * | 调用方 | scale | 说明 |
 * |---|---|---|
 * | 底栏 `MainActivity` | `1.0f` | 冻结基线，观感一个像素都不变 |
 * | 顶栏 `MainActivity.buildSegmentBar` | `NavGlassSpec.TOP_MATERIAL_SCALE` | 同比收一档 |
 *
 * 过去顶栏是 `applyFrozenNavMaterial` 之后再手写三行覆盖
 * （关动态背景 / saturation 0.45 / glassTint 0x34）。那三行正是
 * "同一个类同屏却是两种玻璃"的根因：动态背景一关，条就不再随背后内容变化，
 * 顶栏读作静态磨砂板、底栏读作活的玻璃。
 *
 * 现在两项导航**只有 scale 一个差异**，其余全部同源。
 */
fun LiquidGlassTabBar.applyNavGlassSpec(
    density: Float,
    /** 1.0 = 底栏冻结值；顶栏传 [NavGlassSpec.TOP_MATERIAL_SCALE] */
    scale: Float = 1f,
) {
    enableDynamicBackground = NavGlassSpec.ENABLE_DYNAMIC_BACKGROUND
    enableBackdropBlur = NavGlassSpec.ENABLE_BACKDROP_BLUR
    // 库的 SMART 在 API<33 走 CPU 路径且硬调 NativeGauss——fork AAR 里根本没有
    // libnativegauss.so，UnsatisfiedLinkError 是 Error，库内 catch(Exception) 接不住，
    // Android 11 真机（K30）实测启动即崩。BOX_BLUR 是纯 Kotlin 实现，33 以下用它。
    blurMethod = if (Build.VERSION.SDK_INT >= 33) BlurMethod.SMART else BlurMethod.BOX_BLUR
    highQualityBlur = NavGlassSpec.HIGH_QUALITY_BLUR
    // 同理：色散在 API<33 走 NativeChromaticDispersion（缺 .so，22:16 实测二次崩溃）。
    // 库内 native 类只有 NativeGauss / NativeChromaticAberration / NativeChromaticDispersion，
    // EdgeHighlight / Shadow 均为纯实现，不用关。
    enableChromaticDispersion =
        NavGlassSpec.ENABLE_CHROMATIC_DISPERSION && Build.VERSION.SDK_INT >= 33
    enableEdgeHighlight = NavGlassSpec.ENABLE_EDGE_HIGHLIGHT
    enableShadow = NavGlassSpec.ENABLE_SHADOW
    // 与冻结前的 dp(6f) 完全同构：先乘密度取整，再转 Float
    refractionHeight = (NavGlassSpec.REFRACTION_HEIGHT_DP * scale * density).toInt().toFloat()
    glassTint = NavGlassSpec.tintFor(scale)
    selectedTintColor = NavGlassSpec.SELECTED_TINT_COLOR
    if (Build.VERSION.SDK_INT < 33) {
        // 色差（aberration）默认开，库内 CPU 路径同样硬调 native（缺 .so，K30 三次崩溃实证）。
        enableChromaticAberration = false
        // 选中 droplet 是私有子 LiquidGlassView，材质不随 bar 同步（库构造只拷几何），
        // 反射补打同样三个开关，否则它仍按默认 SMART/色散/色差走 native 崩。
        dropletGlassView()?.apply {
            blurMethod = BlurMethod.BOX_BLUR
            enableChromaticDispersion = false
            enableChromaticAberration = false
        }
    }
}

private fun LiquidGlassTabBar.dropletGlassView(): LiquidGlassView? = runCatching {
    LiquidGlassTabBar::class.java.getDeclaredField("droplet")
        .apply { isAccessible = true }
        .get(this) as? LiquidGlassView
}.getOrNull()

/**
 * 只应用底栏冻结值。等价于 `applyNavGlassSpec(density, scale = 1f)`。
 *
 * 保留这个函数名是因为 `ui/nav/README.md` 与冻结测试都按它描述契约；
 * 顶栏请直接用 [applyNavGlassSpec]。
 */
fun LiquidGlassTabBar.applyFrozenNavMaterial(density: Float) = applyNavGlassSpec(density, 1f)
