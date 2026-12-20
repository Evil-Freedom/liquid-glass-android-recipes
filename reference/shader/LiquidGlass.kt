package dev.example.glass.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.sin

/**
 * 液态玻璃：AGSL 位移折射（Android 13+）。
 *
 * ## 为什么自己写
 *
 * `chrisbanes/haze` 2.x 的 `hazeGlass` 能做真折射，但它依赖 Compose 1.12.1，
 * 而 Compose 1.12 的 artifact 要求 **AGP 9.1.0+**（本工程 8.7.3），升 AGP 是整条工具链迁移。
 * 所以直接用系统 `RuntimeShader`（API 33）实现，效果等价、零依赖。
 *
 * ## 结构
 *
 * 1. **导航条**：整屏内容作为采样源，条内按到边缘的距离做位移采样 → 透镜扭曲
 * 2. **选中胶囊**：同一次 pass 里再算一个 SDF，独立折射 + 独立染色 + 自己的高光
 * 3. **动态高光**：光源方向叠加陀螺仪偏移，倾斜手机时光斑会流动
 *
 * 条外像素原样返回（`content.eval(coord)`），所以开销只在条那一块。
 *
 * ## 为什么不用「系统 blur + AGSL 级联」
 *
 * 常见做法是 `createChainEffect(agsl, blur)`，让系统先模糊再让着色器采样模糊结果，
 * 从而省掉手写高斯。但 `createBlurEffect` **没有区域参数**——它模糊的是整个图层。
 * 而着色器对条外像素返回 `content.eval(coord)`，这个 content 已经是模糊的，
 * 结果就是**整屏都被糊掉**。除非能把条那块单独渲进另一个图层，否则这条路走不通。
 */
object LiquidGlass {

    const val SHADER = """
uniform shader content;
uniform float2 bandTopLeft;
uniform float2 bandSize;
uniform float corner;
uniform float3 tintColor;
uniform float tintMix;
uniform float blurStep;
uniform float refractPx;
uniform float2 uLightOffset;

uniform float2 capTopLeft;
uniform float2 capSize;
uniform float capCorner;
uniform float3 capTint;
uniform float capMix;
uniform float capOn;
uniform float capDeform;

float sdRoundRect(float2 p, float2 halfSize, float r) {
    float2 q = abs(p) - (halfSize - float2(r, r));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

float gw(int i) {
    if (i == 0 || i == 4) return 0.0545;
    if (i == 1 || i == 3) return 0.2442;
    return 0.4026;
}

half4 gauss(float2 uv, float step) {
    half4 acc = half4(0.0);
    for (int i = 0; i < 5; i++) {
        for (int j = 0; j < 5; j++) {
            float2 o = float2(float(i - 2), float(j - 2)) * step;
            acc += content.eval(uv + o) * (gw(i) * gw(j));
        }
    }
    return acc;
}

half4 main(float2 coord) {
    // ---------------- 导航条 ----------------
    float2 p = coord - bandTopLeft;
    float2 c = bandSize * 0.5;
    float d = sdRoundRect(p - c, c, corner);
    if (d > 0.5) return content.eval(coord);

    float inside = clamp(-d / 20.0, 0.0, 1.0);
    float2 dir = normalize((p - c) + float2(0.0001, 0.0001));

    // 抛物线透镜：边缘位移最大，向中心按 sqrt(1 - inside^2) 衰减，
    // 比线性衰减更接近水滴表面张力（中心几乎不变形，边缘收得急）。
    float lens = sqrt(max(0.0, 1.0 - inside * inside));

    // 色散：R / G / B 用不同的折射量（红光偏折小、蓝光偏折大）
    float2 uvR = coord + dir * lens * (refractPx * 1.16);
    float2 uvG = coord + dir * lens * refractPx;
    float2 uvB = coord + dir * lens * (refractPx * 0.90);

    half4 acc = gauss(uvG, blurStep);
    acc = half4(content.eval(uvR).r, acc.g, content.eval(uvB).b, acc.a);

    float3 col = mix(float3(acc.rgb), tintColor, tintMix);

    // 高光：顶部亮带 + 边缘 rim + 菲涅尔（随光源方向与倾斜变化）
    float2 lightDir = normalize(float2(0.707, -0.707) + uLightOffset);
    float hl = smoothstep(24.0, 0.0, p.y + uLightOffset.y * 12.0) * 0.12;
    // rim 必须**只在边缘**：smoothstep(0, 4, -d) 在内部是 1，等于给整条加了一层灰雾。
    // 取反之后才是「边缘亮、内部透明」。
    float rim = (1.0 - smoothstep(0.0, 4.0, -d)) * 0.20;
    float fresnel = max(0.0, dot(dir, lightDir)) * (1.0 - smoothstep(0.0, 10.0, -d)) * 0.28;
    col = col + float3(hl + rim + fresnel);

    // ---------------- 选中胶囊 ----------------
    if (capOn > 0.5) {
        // 触摸形变：以中心为锚，横向拉 / 纵向压（capDeform 由弹簧驱动）
        float2 capCenter = capTopLeft + capSize * 0.5;
        float2 capHalf = capSize * 0.5 * float2(1.0 + capDeform, 1.0 - capDeform);
        float2 pb = coord - capCenter;
        float dc = sdRoundRect(pb, capHalf, capCorner);

        if (dc < 0.5) {
            float insC = clamp(-dc / 14.0, 0.0, 1.0);
            float2 dirC = normalize(pb + float2(0.0001, 0.0001));
            float lensC = sqrt(max(0.0, 1.0 - insC * insC));

            float2 uvC_R = coord + dirC * lensC * (refractPx * 1.6 * 1.15);
            float2 uvC_G = coord + dirC * lensC * (refractPx * 1.6);
            float2 uvC_B = coord + dirC * lensC * (refractPx * 1.6 * 0.85);

            half4 accC = gauss(uvC_G, blurStep * 0.7);
            accC = half4(
                content.eval(uvC_R).r,
                accC.g,
                content.eval(uvC_B).b,
                accC.a
            );

            float3 capCol = mix(float3(accC.rgb), capTint, capMix);
            float hlC = smoothstep(20.0, 0.0, pb.y + capHalf.y + uLightOffset.y * 8.0) * 0.28;
            float rimC = (1.0 - smoothstep(0.0, 3.0, -dc)) * 0.32;
            capCol = capCol + float3(hlC + rimC, hlC + rimC, hlC + rimC);

            // 内阴影：只压**下半部**的内壁。上半部已有 rim 提亮，
            // 上下同时压会变成一圈均匀的灰边，反而没有厚度感。
            float lower = smoothstep(-capHalf.y, capHalf.y, pb.y);
            float inner = (1.0 - smoothstep(0.0, 7.0, -dc)) * 0.26 * lower;
            capCol = capCol * (1.0 - inner);

            col = capCol;
        }
    }

    // 抖动：大半径模糊必然产生色带（浮点精度 + 8bit 输出的固有问题）。
    // ±0.5/255 的哈希噪声是唯一低成本的解法，深色主题下收益尤其明显。
    float n = fract(sin(dot(coord, float2(12.9898, 78.233))) * 43758.5453);
    col = clamp(col + (n - 0.5) * (1.0 / 255.0), 0.0, 1.0);

    return half4(col, 1.0);
}
"""

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 33

    @RequiresApi(33)
    fun newShader(): RuntimeShader = RuntimeShader(SHADER)

    /**
     * 静态几何（像素值，随密度换算一次）。放在这里避免每帧重算 dp→px。
     */
    data class Metrics(
        val marginPx: Float,
        val barHeightPx: Float,
        val bottomPx: Float,
        val innerPadPx: Float,
        val gapPx: Float,
        val cornerPx: Float,
        val refractPx: Float,
        val blurStepPx: Float,
        val tint: FloatArray,
        val tintMix: Float,
        val capTint: FloatArray,
        val capMix: Float,
        val tabCount: Int
    )

    /**
     * 每帧变化的量。由 `graphicsLayer` 闭包在绘制阶段读取 ——
     * 读的是 snapshot state，只失效图层，不触发重组。
     */
    data class Frame(
        val size: IntSize,
        val progress: Float,
        val gyro: Offset,
        val prevIdx: Int,
        val curIdx: Int,
        /** 弹簧形变量，-0.12..0.12 */
        val deform: Float = 0f
    )

    /**
     * 把一帧的状态写进 shader 的 uniform。
     * 在 `graphicsLayer` 闭包里调用 = 绘制阶段，0 重组。
     */
    @RequiresApi(33)
    fun apply(shader: RuntimeShader, m: Metrics, f: Frame) {
        val bandLeft = m.marginPx
        val bandTop = f.size.height - m.barHeightPx - m.bottomPx
        val bandW = f.size.width - m.marginPx * 2f

        shader.setFloatUniform("bandTopLeft", bandLeft, bandTop)
        shader.setFloatUniform("bandSize", bandW, m.barHeightPx)
        shader.setFloatUniform("corner", m.cornerPx)
        shader.setFloatUniform("tintColor", m.tint[0], m.tint[1], m.tint[2])
        shader.setFloatUniform("tintMix", m.tintMix)
        shader.setFloatUniform("blurStep", m.blurStepPx)
        shader.setFloatUniform("refractPx", m.refractPx)
        shader.setFloatUniform("uLightOffset", f.gyro.x, f.gyro.y)

        // 5 等分（含间隙）
        val innerW = bandW - m.innerPadPx * 2f
        val tabW = (innerW - m.gapPx * (m.tabCount - 1)) / m.tabCount
        val t = f.progress
        val ease = 1f - (1f - t) * (1f - t)
        val fromX = bandLeft + m.innerPadPx + f.prevIdx.coerceAtLeast(0) * (tabW + m.gapPx)
        val toX = bandLeft + m.innerPadPx + f.curIdx.coerceAtLeast(0) * (tabW + m.gapPx)
        val centerX = fromX + (toX - fromX) * ease
        val capW = tabW * (1f + 0.30f * sin(PI.toFloat() * t))
        val capLeft = centerX + (tabW - capW) / 2f

        shader.setFloatUniform("capOn", if (f.curIdx >= 0) 1f else 0f)
        shader.setFloatUniform("capTopLeft", capLeft, bandTop + m.innerPadPx)
        shader.setFloatUniform("capSize", capW, m.barHeightPx - m.innerPadPx * 2f)
        shader.setFloatUniform("capCorner", m.cornerPx)
        shader.setFloatUniform("capTint", m.capTint[0], m.capTint[1], m.capTint[2])
        shader.setFloatUniform("capMix", m.capMix)
        shader.setFloatUniform("capDeform", f.deform)
    }

    /**
     * 挂载玻璃图层。
     *
     * uniform 在 `graphicsLayer` 闭包里写 —— 这是**绘制/图层更新阶段**，
     * 不在组合阶段，所以切 tab 动画期间不会触发 AppNav 重组。
     *
     * @param frame 每帧读一次的状态快照（size / progress / gyro / idx）
     */
    fun Modifier.glassLayer(
        shader: RuntimeShader?,
        ready: Boolean,
        metrics: Metrics,
        frame: () -> Frame
    ): Modifier =
        if (Build.VERSION.SDK_INT >= 33 && shader != null && ready) applyEffect(shader, metrics, frame)
        else this

    @RequiresApi(33)
    private fun Modifier.applyEffect(
        shader: RuntimeShader,
        metrics: Metrics,
        frame: () -> Frame
    ): Modifier = graphicsLayer {
        val f = frame()
        if (f.size.width > 0 && f.size.height > 0) {
            apply(shader, metrics, f)
            renderEffect = RenderEffect
                .createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
        }
    }
}
