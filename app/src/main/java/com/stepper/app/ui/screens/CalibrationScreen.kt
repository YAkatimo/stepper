package com.stepper.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stepper.app.data.CalibrationConfig
import com.stepper.app.data.SensorCapabilities
import kotlin.math.roundToInt

@Composable
fun CalibrationScreen(
    config: CalibrationConfig,
    capabilities: SensorCapabilities,
    waveform: List<Float>,
    liveVerticalAccel: Float,
    onConfigChange: (CalibrationConfig) -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit
) {
    DisposableEffect(Unit) {
        onStartPreview()
        onDispose { onStopPreview() }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Real-time elevator waveform card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("垂直加速度实时波形 (m/s²)", fontWeight = FontWeight.Bold)
                    Text(
                        text = String.format("%+.2f", liveVerticalAccel),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "实测方法：带着手机坐一次电梯，下行启动瞬间曲线会跌破红色虚线（失重），到站刹停会冲过蓝色虚线（超重）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                VerticalWaveformChart(
                    samples = waveform,
                    downThreshold = config.elevatorDownThresholdMps2,
                    brakeThreshold = config.elevatorBrakeThresholdMps2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                )
            }
        }

        // Calibration settings
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("参数与阈值校准", fontWeight = FontWeight.Bold)

                // Steps per floor
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("每层楼台阶数")
                        Text("${config.stepsPerFloor} 步/层", fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = config.stepsPerFloor.toFloat(),
                        onValueChange = {
                            onConfigChange(config.copy(stepsPerFloor = it.roundToInt()))
                        },
                        valueRange = 10f..30f,
                        steps = 19
                    )
                }

                // Weight
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("体重（用于估算热量）")
                        Text("${config.userWeightKg.roundToInt()} kg", fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = config.userWeightKg,
                        onValueChange = {
                            onConfigChange(config.copy(userWeightKg = it.roundToInt().toFloat()))
                        },
                        valueRange = 40f..130f
                    )
                }

                // Extra load
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("额外负重（沙袋/背包）")
                        Text(
                            if (config.extraLoadKg > 0f) "+${config.extraLoadKg.roundToInt()} kg" else "无负重",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = config.extraLoadKg,
                        onValueChange = {
                            onConfigChange(config.copy(extraLoadKg = it.roundToInt().toFloat()))
                        },
                        valueRange = 0f..50f
                    )
                }

                // Auto-split pause timeout
                Column {
                    val autoSplitSec = (config.inactivityToCompleteSetMs / 1000L).toInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("静止自动切组（兜底）")
                        Text("$autoSplitSec 秒", fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = autoSplitSec.toFloat(),
                        onValueChange = {
                            onConfigChange(config.copy(inactivityToCompleteSetMs = it.roundToInt() * 1000L))
                        },
                        valueRange = 8f..45f
                    )
                }

                // Elevator down threshold
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("电梯下行启动阈值（红线）")
                        Text(
                            String.format("%.2f m/s²", config.elevatorDownThresholdMps2),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = config.elevatorDownThresholdMps2,
                        onValueChange = {
                            val snapped = (it * 20f).roundToInt() / 20f
                            onConfigChange(config.copy(elevatorDownThresholdMps2 = snapped))
                        },
                        valueRange = -0.8f..-0.08f
                    )
                }

                // Elevator brake threshold
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("电梯刹停超重阈值（蓝线）")
                        Text(
                            String.format("+%.2f m/s²", config.elevatorBrakeThresholdMps2),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = config.elevatorBrakeThresholdMps2,
                        onValueChange = {
                            val snapped = (it * 20f).roundToInt() / 20f
                            onConfigChange(config.copy(elevatorBrakeThresholdMps2 = snapped))
                        },
                        valueRange = 0.08f..0.8f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("轻微震动提示")
                        Text(
                            "整层、识别到电梯、开始新组时轻震提示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.hapticEnabled,
                        onCheckedChange = {
                            onConfigChange(config.copy(hapticEnabled = it))
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        onConfigChange(
                            CalibrationConfig(
                                stepsPerFloor = config.stepsPerFloor,
                                userWeightKg = config.userWeightKg,
                                extraLoadKg = config.extraLoadKg,
                                hapticEnabled = config.hapticEnabled
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("恢复默认电梯与切组阈值")
                }
            }
        }

        // Hardware capabilities
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("本机传感器检测", fontWeight = FontWeight.Bold)
                SensorRow("计步器 (STEP_DETECTOR)", capabilities.hasStepDetector)
                SensorRow("线性加速度 (LINEAR_ACCELERATION)", capabilities.hasLinearAcceleration)
                SensorRow("重力传感器 (GRAVITY)", capabilities.hasGravity)
                SensorRow("加速度计 (ACCELEROMETER)", capabilities.hasAccelerometer)
                SensorRow("气压计 (PRESSURE)", capabilities.hasBarometer)
            }
        }
    }
}

@Composable
private fun SensorRow(name: String, available: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(name, style = MaterialTheme.typography.bodySmall)
        Text(
            text = if (available) "支持" else "无",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = if (available) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VerticalWaveformChart(
    samples: List<Float>,
    downThreshold: Float,
    brakeThreshold: Float,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)

    Canvas(modifier = modifier) {
        val minRange = -0.8f
        val maxRange = 0.8f
        fun mapY(v: Float): Float {
            val clamped = v.coerceIn(minRange, maxRange)
            val norm = (clamped - minRange) / (maxRange - minRange)
            return size.height * (1f - norm)
        }

        // Zero baseline
        val zeroY = mapY(0f)
        drawLine(
            color = zeroColor,
            start = Offset(0f, zeroY),
            end = Offset(size.width, zeroY),
            strokeWidth = 2f
        )

        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
        // Down threshold (red)
        val downY = mapY(downThreshold)
        drawLine(
            color = Color(0xFFEF4444),
            start = Offset(0f, downY),
            end = Offset(size.width, downY),
            strokeWidth = 2.5f,
            pathEffect = dash
        )
        // Brake threshold (blue)
        val brakeY = mapY(brakeThreshold)
        drawLine(
            color = Color(0xFF38BDF8),
            start = Offset(0f, brakeY),
            end = Offset(size.width, brakeY),
            strokeWidth = 2.5f,
            pathEffect = dash
        )

        if (samples.size >= 2) {
            val path = Path()
            val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
            samples.forEachIndexed { index, value ->
                val x = index * stepX
                val y = mapY(value)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 4f)
            )
        }
    }
}
