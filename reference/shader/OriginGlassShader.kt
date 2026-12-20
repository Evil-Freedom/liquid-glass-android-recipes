package dev.example.glass.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * OriginOS 7 玻璃着色器 —— 按逆向规格实现。
 *
 * 对应规格项：
 *   · 4.4  四角独立半径 SDF + 3px 抗锯齿
 *   · 4.2  七采样非对称光谱色散（含 alpha 累计）
 *   · 4.3  哈希抖动 ±0.5/255
 *   · 4.4  HSL 域饱和度调整 + 明度注入
 *   · 3.2  内描边高光 / 内阴影
 *
 * 背景纹理来自 [GlassBackdrop]（全局共享），不来自组件自身图层。
 */
object OriginGlassShader {

    const val AGSL = """
uniform shader uBackdrop;      // 全局渲染源（共享）
uniform shader uContent;       // 组件自身内容（文字/图标）

uniform float2 uSize;
uniform float  uRadii[4];      // 左上 / 右上 / 左下 / 右下
uniform float2 uOrigin;        // 组件左上角在纹理中的位置
uniform float  uScale;         // 纹理像素 / 屏幕像素

uniform float  uSaturation;    // 背景饱和度系数，1.0 = 原样
uniform float4 uTint;          // 玻璃底色
uniform float  uTintMix;

uniform float  uDispersion;    // 色散基准偏移（屏幕 px）
uniform float  uBandWidth;     // 色散环带宽度
uniform float  uAA;            // 抗锯齿宽度，规格值 3
uniform float  uBorderWidth;
uniform float4 uBorderColor;   // 兼容：单色描边
uniform float4 uBorderHi;      // 左上描边（受光侧）
uniform float4 uBorderLo;      // 右下描边（背光侧）
uniform float  uCornerN;       // 超椭圆指数：2=普通圆角，4=squircle
uniform float  uGrain;         // 玻璃颗粒噪声（0~0.04）
uniform float  uShadowWidth;   // 内阴影宽度
uniform float  uShadowAlpha;
uniform float  uSheen;         // 玻璃自身斜光（大面积需压到近 0）
uniform float  uTopHi;         // 顶部高光强度
uniform float2 uLightOffset;

const float EDGE = 3.0;

// ---------------- 基础工具 ----------------

float hash21(float2 p) {
    return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
}

// 四角独立半径的圆角矩形 SDF
// 返回 (到边界距离, 该角半径)；半径 0 表示在形状外
float2 cornerField(float2 p) {
    float isRight  = step(uSize.x * 0.5, p.x);
    float isBottom = step(uSize.y * 0.5, p.y);

    float r = mix(
        mix(uRadii[0], uRadii[1], isRight),
        mix(uRadii[2], uRadii[3], isRight),
        isBottom
    );

    float2 c = float2(
        mix(r, uSize.x - r, isRight),
        mix(r, uSize.y - r, isBottom)
    );

    float inX = step(p.x, c.x) * (1.0 - isRight) + step(c.x, p.x) * isRight;
    float inY = step(p.y, c.y) * (1.0 - isBottom) + step(c.y, p.y) * isBottom;
    float inCorner = inX * inY;

    float d = distance(p, c);

    // 到最近竖边 / 横边的距离（0 = 贴边）
    float edgeX = uSize.x * 0.5 - abs(p.x - uSize.x * 0.5);
    float edgeY = uSize.y * 0.5 - abs(p.y - uSize.y * 0.5);

    // 只在「靠近左右边」时才用 edgeX 作为距离判据。
    // 之前写成 step(uSize.x - EDGE, edgeX + uSize.x * 0.5)，条件等价于
    // 「距中线 3px 内」，结果把整块中心当成了边缘带，画面正中留了一条竖线。
    float nearX = (1.0 - inCorner) * (1.0 - step(EDGE, edgeX));
    float nearY = (1.0 - inCorner) * (1.0 - step(EDGE, edgeY));

    float edgeD = mix(edgeY, edgeX, nearX);
    float edgeR = mix(uSize.y * 0.5, uSize.x * 0.5, nearX);
    float safe  = (1.0 - inCorner) * (1.0 - nearX) * (1.0 - nearY);

    float fd = mix(mix(edgeD, 0.0, safe), d, inCorner);
    float fr = mix(mix(edgeR, 1e4, safe), r, inCorner);

    // 超椭圆（squircle）：|x/r|^n + |y/r|^n = 1。n=2 是普通圆角，n=4 是连续圆角。
    // 语义换算：本函数约定 fd=到圆心距离、半径 r，所以 fd = r + sd 才能让下游 (r-fd) 成立。
    if (inCorner > 0.5) {
        float2 q = abs(p - c) / max(r, 1.0);
        float val = pow(pow(q.x, uCornerN) + pow(q.y, uCornerN), 1.0 / uCornerN);
        fd = r + (val - 1.0) * r;
        fr = r;
    }

    float outside = inCorner * step(r + 1.0, fd);
    fd = mix(fd, 0.0, outside);
    fr = mix(fr, 0.0, outside);

    return float2(fd, fr);
}

// ---------------- HSL 融合（规格 4.4）----------------

half3 saturateColor(half3 c, float s) {
    half l = dot(c, half3(0.2126, 0.7152, 0.0722));
    return clamp(mix(half3(l), c, half(s)), 0.0, 1.0);
}

// 把前景色的明度注入背景，保持背景色相不变
half3 luminosityFuse(half3 bg, half3 fg, half amount) {
    float bgL = dot(bg, half3(0.2126, 0.7152, 0.0722));
    float fgL = dot(fg, half3(0.2126, 0.7152, 0.0722));
    half3 shifted = clamp(bg + half3(fgL - bgL), 0.0, 1.0);
    return mix(bg, shifted, half(amount));
}

// ---------------- 采样 ----------------

half4 sampleBackdrop(float2 layerCoord) {
    return uBackdrop.eval(uOrigin + layerCoord * uScale);
}

// ---------------- 七采样非对称色散（规格 4.2）----------------

half4 dispersionSample(float2 p, float dist, float radius) {
    float2 center = uSize * 0.5;
    float2 dir = normalize(p - center + float2(0.0001, 0.0001));

    float rOuter = radius;
    float rInner = max(radius - uBandWidth, 0.0);

    // 环带外不参与色散，直接取背景
    if (dist < rInner || dist > rOuter) {
        return sampleBackdrop(p);
    }

    // 基准内偏，让采样落在玻璃内侧
    float2 base = p + dir * uDispersion;

    // 七次采样，各通道分别累计（原版分母 2 / 4 / 7 / 3）
    half4 cR = sampleBackdrop(base + dir * uDispersion * 1.000);
    half4 cO = sampleBackdrop(base + dir * uDispersion * 0.667);
    half4 cY = sampleBackdrop(base + dir * uDispersion * 0.333);
    half4 cG = sampleBackdrop(base);
    half4 cC = sampleBackdrop(base - dir * uDispersion * 0.333);
    half4 cB = sampleBackdrop(base - dir * uDispersion * 0.667);
    half4 cP = sampleBackdrop(base - dir * uDispersion * 1.000);

    half4 acc = half4(0.0);
    acc.r = cR.r * 0.50 + cO.r * 0.25 + cY.r * 0.25;
    acc.g = (cO.g + cY.g + cG.g + cC.g + cB.g) / 7.0;
    acc.b = cC.b * 0.33 + cB.b * 0.33 + cP.b * 0.33;
    acc.a = (cR.a + cO.a + cY.a + cG.a + cC.a + cB.a + cP.a) / 7.0;

    // 环带内按距离淡入，避免硬边
    float k = smoothstep(rInner, rOuter, dist);
    half4 plain = sampleBackdrop(p);
    plain.a = max(plain.a, 0.001);
    acc.a = max(acc.a, 0.001);
    // 预乘域混合，避免暗边
    return half4(
        mix(plain.rgb * plain.a, acc.rgb * acc.a, half(k)) / max(mix(plain.a, acc.a, half(k)), 0.001),
        mix(plain.a, acc.a, half(k))
    );
}

// ---------------- 主函数 ----------------

half4 main(float2 coord) {
    // 边界保护：RenderEffect 的输出区域可能被放大到父容器，
    // 不裁的话玻璃会画到组件外面去（实测会糊满整屏）。
    if (coord.x < 0.0 || coord.y < 0.0 || coord.x > uSize.x || coord.y > uSize.y) {
        return half4(0.0);
    }

    float2 field = cornerField(coord);
    float dist = field.x;
    float radius = field.y;

    if (radius <= 0.0) {
        return half4(0.0);   // 形状外全透明
    }

    // 1) 背景取样（边缘环带内走色散）
    half4 bg = dispersionSample(coord, dist, radius);

    // 2) 饱和度调整
    bg.rgb = saturateColor(bg.rgb, uSaturation);

    // 3) 明度注入 + 自适应底色叠加
    //
    // 融合 QWEA0 的 adaptiveTint：背景亮 → 加深染色（保证文字可读）；
    // 背景暗 → 减淡染色（保持通透）。固定 alpha 在两种背景下必有一边难看。
    float bgLum = dot(bg.rgb, half3(0.2126, 0.7152, 0.0722));
    float adapt = mix(1.45, 0.72, clamp(bgLum * 2.2, 0.0, 1.0));
    half3 col = luminosityFuse(bg.rgb, uTint.rgb, uTintMix * 0.6);
    col = mix(col, uTint.rgb, clamp(uTint.a * adapt, 0.0, 0.85));

    // 4) 内描边高光：贴边一圈提亮，模拟玻璃厚度
    float edgeT = clamp((radius - dist) / max(uBorderWidth * 3.0, 1.0), 0.0, 1.0);
    float diag = clamp((coord.x + coord.y) / max(uSize.x + uSize.y, 1.0), 0.0, 1.0);
    half4 rim = half4(mix(uBorderHi.rgb, uBorderLo.rgb, half(diag)),
                      mix(uBorderHi.a,   uBorderLo.a,   half(diag)));
    col += (1.0 - edgeT) * rim.rgb * rim.a;

    // 5) 内阴影：贴内壁一圈压暗，制造体积
    float shadowT = clamp((radius - dist) / max(uShadowWidth, 1.0), 0.0, 1.0);
    col *= (1.0 - (1.0 - shadowT) * uShadowAlpha);

    // 5.5) 玻璃自身斜光：与背景无关，保证在纯暗底上也能读出"这是玻璃"。
    // 真实玻璃除了折射背景，还会把环境光散射在自身表面。
    // 左上强、右下弱，与描边的受光方向一致。
    float sheenT = clamp((coord.x / max(uSize.x, 1.0)) * 0.62 +
                         (coord.y / max(uSize.y, 1.0)) * 0.38, 0.0, 1.0);
    col += half3((1.0 - sheenT) * uSheen);

    // 6) 顶部高光（随陀螺仪流动）
    float hl = smoothstep(uSize.y * 0.45, 0.0, coord.y + uLightOffset.y * 12.0) * uTopHi;
    col += hl;

        // 7) 前景内容（图层内容是预乘的，先还原再混合）
    half4 fg = uContent.eval(coord);
    half3 fgRGB = fg.rgb / max(fg.a, 0.001);
    col = mix(col, fgRGB, fg.a);

    // 8) 抗锯齿（规格 3px）
    float aa = smoothstep(radius - uAA, radius + 1.0, dist);
    half alpha = half(1.0 - aa);

    // 9) 哈希抖动，消除色带（规格 ±0.5/255）
    float n = hash21(coord);
    col = clamp(col + half3((n - 0.5) / 255.0), 0.0, 1.0);
    col *= half3(1.0) - half3((n - 0.5) * uGrain);

    // 10) 预乘输出
    return half4(col * alpha, alpha);
}
"""

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 33

    /**
     * 创建一个着色器实例。**必须在 composable 里 remember**，
     * 不要放进 graphicsLayer 闭包——那是绘制阶段，每帧都会执行。
     */
    @RequiresApi(33)
    @Composable
    fun rememberShader(): RuntimeShader = remember { RuntimeShader(AGSL) }

    /** 玻璃的几何与材质参数 */
    data class Params(
        val cornerRadius: Dp = 16.dp,
        val cornerTopStart: Dp? = null,
        val cornerTopEnd: Dp? = null,
        val cornerBottomStart: Dp? = null,
        val cornerBottomEnd: Dp? = null,
        // 首版是「提亮」思路（White 0.10），在 ~60 的底色上提亮过多，玻璃像磨砂塑料。
        // 改成「压暗 + 提对比」：深色底 + 高饱和 + 更强的边缘与内阴影。
        val saturation: Float = 1.40f,
        /**
         * 小件饱和度。导航/按钮/chip 沿用现值 0.45 ——
         * 它们面积小、边缘占比大，提到 1.4 会过饱和；而卡片大面积铺开时
         * 0.45 会把背景抽成中性灰（实测 sat 2–7），正是"发虚"的来源。
         *
         * 口径对照：iOS `saturate(180%)` / OriginOS `uSaturation ≥ 1` —— 玻璃是**提纯**，不是抽灰。
         */
        val saturationSmall: Float = 0.45f,
        /** 判定「小件」的短边阈值（dp）。62dp 导航条 → 小件；≥100dp 卡片 → 大面。 */
        val edgeThresholdDp: Float = 72f,
        /**
         * 大面斜光。着色器里原本写死 0.075 —— 在 62dp 的条上是一道高光，
         * 在 150dp 的卡上就是整面 +19 灰的"面纱"。
         */
        val sheen: Float = 0.020f,
        /** 大面顶部高光。写死 0.16 会让卡片顶部 +41 灰。 */
        val topHighlight: Float = 0.060f,
        /** 小件的斜光 / 顶部高光：保留现值，维持小控件观感。 */
        val sheenSmall: Float = 0.075f,
        val topHighlightSmall: Float = 0.160f,
        val tint: Color = Color(0xFF0E1118),
        val tintAlpha: Float = 0.30f,
        val tintMix: Float = 0.14f,
        val dispersionPx: Float = 22f,
        val bandWidthPx: Float = 32f,
        val borderHi: Color = Color(0x99FFFFFF),
        val borderLo: Color = Color(0x22FFFFFF),
        val cornerN: Float = 4.0f,
        val grain: Float = 0.02f,
        val borderWidthPx: Float = 1.2f,
        val borderColor: Color = Color.White,
        val borderAlpha: Float = 0.55f,
        val shadowWidthPx: Float = 16f,
        val shadowAlpha: Float = 0.26f,
        val lightOffset: Offset = Offset.Zero,
    )

}

/**
 * 挂载玻璃图层（顶层扩展，供组件库直接 import）。
 *
 * @param originPx 组件左上角在屏幕坐标系中的位置，由 onGloballyPositioned 提供。
 *                 着色器用它把本地坐标映射到共享纹理——没有这个参数，
 *                 所有组件会采样到同一块纹理的同一个位置。
 */
@RequiresApi(33)
fun Modifier.glassLayer(
    shader: RuntimeShader,
        backdrop: GlassBackdrop,
    params: OriginGlassShader.Params,
        originPx: Offset,
    ): Modifier = this.graphicsLayer {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@graphicsLayer

        // GraphicsLayerScope 本身实现了 Density，直接 toPx()
        val r0 = (params.cornerTopStart ?: params.cornerRadius).toPx()
        val r1 = (params.cornerTopEnd ?: params.cornerRadius).toPx()
        val r2 = (params.cornerBottomStart ?: params.cornerRadius).toPx()
        val r3 = (params.cornerBottomEnd ?: params.cornerRadius).toPx()

        shader.setInputShader("uBackdrop", backdrop.shader)
        shader.setFloatUniform("uSize", w, h)
        shader.setFloatUniform("uRadii", floatArrayOf(r0, r1, r2, r3))
        shader.setFloatUniform("uOrigin", originPx.x * backdrop.scale, originPx.y * backdrop.scale)
        shader.setFloatUniform("uScale", backdrop.scale)
        // 饱和度按**短边**分档：
        //   小件（≤72dp：导航/按钮/chip）走 saturationSmall，保持现值不被过饱和；
        //   大面（卡片/面板）走 saturation，提纯背景色，避免大面积灰雾。
        // 分档放在绘制阶段算 —— 组件无需知道自己多大，也不会因为尺寸变化触发重组。
        val shortSideDp = minOf(w, h).toDp().value
        val isSmall = shortSideDp <= params.edgeThresholdDp
        shader.setFloatUniform(
            "uSaturation",
            if (isSmall) params.saturationSmall else params.saturation
        )
        shader.setFloatUniform("uSheen", if (isSmall) params.sheenSmall else params.sheen)
        shader.setFloatUniform(
            "uTopHi",
            if (isSmall) params.topHighlightSmall else params.topHighlight
        )
        shader.setFloatUniform("uTint", params.tint.red, params.tint.green, params.tint.blue, params.tintAlpha)
        shader.setFloatUniform("uTintMix", params.tintMix)
        shader.setFloatUniform("uDispersion", params.dispersionPx)
        shader.setFloatUniform("uBandWidth", params.bandWidthPx)
        shader.setFloatUniform("uAA", 3f)   // 规格值
        shader.setFloatUniform("uBorderWidth", params.borderWidthPx)
        shader.setFloatUniform("uBorderHi", params.borderHi.red, params.borderHi.green, params.borderHi.blue, params.borderHi.alpha)
        shader.setFloatUniform("uBorderLo", params.borderLo.red, params.borderLo.green, params.borderLo.blue, params.borderLo.alpha)
        shader.setFloatUniform("uCornerN", params.cornerN)
        shader.setFloatUniform("uGrain", params.grain)
        shader.setFloatUniform("uBorderColor", params.borderColor.red, params.borderColor.green, params.borderColor.blue, params.borderAlpha)
        shader.setFloatUniform("uShadowWidth", params.shadowWidthPx)
        shader.setFloatUniform("uShadowAlpha", params.shadowAlpha)
        shader.setFloatUniform("uLightOffset", params.lightOffset.x, params.lightOffset.y)

        renderEffect = RenderEffect
            .createRuntimeShaderEffect(shader, "uContent")
            .asComposeRenderEffect()
    }
