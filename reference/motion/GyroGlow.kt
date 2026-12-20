package dev.example.glass.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext

/**
 * 陀螺仪偏移：给液态玻璃的高光提供「随手机倾斜流动」的输入。
 *
 * 用 `TYPE_ROTATION_VECTOR` 而不是 `TYPE_GYROSCOPE`：
 * 后者给的是角速度，松手就归零，光斑会弹回原位；前者给的是姿态，倾斜多少就偏多少。
 *
 * 输出归一化到 [-0.8, 0.8]，并做一阶低通滤波（α = 0.1）压掉手抖。
 * 传感器在组件离开组合时注销，不会常驻耗电。
 */
@Composable
fun rememberGyroOffset(): State<Offset> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (manager == null || sensor == null) {
            onDispose { }
        } else {
            var curX = 0f
            var curY = 0f
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
                    val rot = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(rot, event.values)
                    val ori = FloatArray(3)
                    SensorManager.getOrientation(rot, ori)

                    // ori: [azimuth, pitch, roll]
                    val targetX = (ori[2] * 0.5f).coerceIn(-0.8f, 0.8f)   // roll → 水平
                    val targetY = (-ori[1] * 0.5f).coerceIn(-0.8f, 0.8f)  // pitch → 垂直

                    curX += (targetX - curX) * 0.1f
                    curY += (targetY - curY) * 0.1f
                    state.value = Offset(curX, curY)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            onDispose { manager.unregisterListener(listener) }
        }
    }
    return state
}
