package dev.example.glass.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * 触摸弹簧形变 —— 「液体感」的一半来源。
 *
 * vivo 那套液态玻璃的观感，一半来自着色器，一半来自**触摸时玻璃的形变回弹**
 * （dex 里的 `VLiquidSpringAnimationHelper` / `dispatchLiquidTouchEvent`）。
 *
 * 纯 Kotlin 阻尼弹簧，不进 shader：按压时推成负值（压扁），松手后自然回弹，
 * 过冲时短暂拉伸。输出限制 ±0.12，再大就不像玻璃而像橡皮。
 *
 * 推进由 `version` 驱动：`push()` 自增版本号 → 重启 LaunchedEffect → 跑到静止就退出。
 * **静止时不占任何帧**（没有轮询）。
 */
class LiquidSpring(
    private val stiffness: Float = 420f,
    private val damping: Float = 28f
) {
    var value: Float = 0f
        private set
    private var velocity = 0f

    /** push 时自增，用来驱动 Compose 的 LaunchedEffect 重启 */
    var version by mutableIntStateOf(0)
        private set

    fun step(dt: Float): Float {
        velocity += (-stiffness * value - damping * velocity) * dt
        value += velocity * dt
        return value.coerceIn(-0.12f, 0.12f)
    }

    fun push(strength: Float) {
        velocity += strength
        version++
    }

    fun isSettled(): Boolean =
        kotlin.math.abs(value) < 0.0008f && kotlin.math.abs(velocity) < 0.01f

    fun reset() {
        value = 0f
        velocity = 0f
    }
}

@Composable
fun rememberLiquidSpring(): Pair<LiquidSpring, MutableFloatState> {
    val spring = remember { LiquidSpring() }
    val state = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(spring.version) {
        var last = 0L
        while (!spring.isSettled()) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    state.floatValue = spring.step(dt)
                }
                last = now
            }
        }
        state.floatValue = 0f
        spring.reset()
    }
    return spring to state
}
