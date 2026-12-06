package com.stepper.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Elevator
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stepper.app.data.ClimbingPhase
import com.stepper.app.data.SensorCapabilities
import com.stepper.app.data.WorkoutSnapshot

@Composable
fun WorkoutScreen(
    snapshot: WorkoutSnapshot,
    capabilities: SensorCapabilities,
    extraLoadKg: Float,
    hasRequiredPermissions: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    onRequestPermissions: () -> Unit,
    onRequestBatteryWhitelist: () -> Unit,
    onExtraLoadChange: (Float) -> Unit,
    onStart: () -> Unit,
    onTogglePause: () -> Unit,
    onCompleteSet: () -> Unit,
    onStop: () -> Unit
) {
    var pocketLock by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasRequiredPermissions) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("需要运动与通知权限", fontWeight = FontWeight.Bold)
                        Text(
                            "用于锁屏放裤兜时持续读取计步器与加速度计",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onRequestPermissions) {
                        Text("授权")
                    }
                }
            }
        }

        if (!isIgnoringBatteryOptimizations) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("防止息屏休眠断连", fontWeight = FontWeight.Bold)
                        Text(
                            "请允许忽略电池优化，确保锁屏放兜里时传感器持续工作",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onRequestBatteryWhitelist) {
                        Text("去设置")
                    }
                }
            }
        }

        // Sensor mode banner
        val modeLabel = if (capabilities.hasBarometer) {
            "传感器模式：气压计 + IMU 融合"
        } else {
            "传感器模式：IMU 步态 + 垂直加速度识别（无气压计）"
        }
        Text(
            text = modeLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Phase status badge
        PhaseStatusCard(snapshot = snapshot)

        // Quick extra load selector
        ExtraLoadBar(
            extraLoadKg = extraLoadKg,
            onExtraLoadChange = onExtraLoadChange
        )

        // Main Hero Metrics
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "累计爬升",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = String.format("%.1f", snapshot.estimatedTotalFloors),
                        fontSize = 60.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = " 层",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    HeroSubMetric(
                        label = "有效爬楼",
                        value = formatDuration(snapshot.activeDurationSeconds)
                    )
                    HeroSubMetric(
                        label = "总用时",
                        value = formatDuration(snapshot.totalDurationSeconds)
                    )
                    HeroSubMetric(
                        label = "当前组",
                        value = "第 ${snapshot.currentSetIndex} 组"
                    )
                }
            }
        }

        // Secondary 3-column metrics
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallMetricCard(
                label = "总步数/台阶",
                value = "${snapshot.totalSteps}",
                sub = "本组 ${snapshot.currentSetSteps} 步",
                modifier = Modifier.weight(1f)
            )
            SmallMetricCard(
                label = "当前步频",
                value = "${snapshot.currentCadenceSpm}",
                sub = "步 / 分钟",
                modifier = Modifier.weight(1f)
            )
            SmallMetricCard(
                label = "估算热量",
                value = String.format("%.0f", snapshot.estimatedCaloriesKcal),
                sub = if (extraLoadKg > 0f) "含负重 +${extraLoadKg.toInt()}kg" else "kcal",
                modifier = Modifier.weight(1f)
            )
        }

        // Completed sets chips
        if (snapshot.completedSets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "已完成组数 (${snapshot.completedSets.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(snapshot.completedSets) { set ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = "第 ${set.setIndex} 组",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${String.format("%.1f", set.estimatedFloors)}层 · ${formatDuration(set.durationSeconds)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // Controls
        if (!snapshot.isRunning) {
            Button(
                onClick = onStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("开始爬楼锻炼", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            if (pocketLock) {
                OutlinedButton(
                    onClick = { pocketLock = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("已防误触锁定 · 点击解锁控制")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTogglePause,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            if (snapshot.isPausedManually) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (snapshot.isPausedManually) "继续" else "暂停")
                    }

                    FilledTonalButton(
                        onClick = onCompleteSet,
                        enabled = snapshot.currentSetSteps >= 5,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("切下一组")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { pocketLock = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("放兜防误触")
                    }

                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("结束并保存")
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseStatusCard(snapshot: WorkoutSnapshot) {
    val (bgColor, dotColor, title, subtitle) = when {
        !snapshot.isRunning -> Quad(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "准备就绪",
            "点击开始后放入口袋，自动识别爬楼与坐电梯下楼"
        )
        snapshot.isPausedManually -> Quad(
            Color(0xFF334155),
            Color(0xFFF59E0B),
            "已手动暂停",
            "点击继续恢复传感器监控"
        )
        snapshot.phase == ClimbingPhase.CLIMBING -> Quad(
            Color(0xFF14532D),
            Color(0xFF22C55E),
            "第 ${snapshot.currentSetIndex} 组 · 正在爬楼",
            "整层轻微震动提示"
        )
        snapshot.phase == ClimbingPhase.ELEVATOR_DOWN -> Quad(
            Color(0xFF0C4A6E),
            Color(0xFF38BDF8),
            if (snapshot.elevatorBrakeDetected) "电梯即将到达一楼" else "检测到电梯下行中",
            "到达后直接开爬，自动进入第 ${snapshot.currentSetIndex} 组"
        )
        else -> Quad(
            Color(0xFF1E293B),
            Color(0xFFF59E0B),
            "暂停 / 等待中",
            "继续迈步将续记本组，乘电梯下行将自动切组"
        )
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                )
            }
            Icon(
                imageVector = if (snapshot.phase == ClimbingPhase.ELEVATOR_DOWN) {
                    Icons.Default.Elevator
                } else {
                    Icons.Default.Stairs
                },
                contentDescription = null,
                tint = dotColor
            )
        }
    }
}

@Composable
private fun HeroSubMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SmallMetricCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(text = value, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun ExtraLoadBar(
    extraLoadKg: Float,
    onExtraLoadChange: (Float) -> Unit
) {
    val presets = listOf(0f, 5f, 10f, 15f, 20f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "当前负重",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (extraLoadKg > 0f) "+${extraLoadKg.toInt()} kg" else "无负重",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (extraLoadKg > 0f) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(presets) { preset ->
                val selected = extraLoadKg.toInt() == preset.toInt()
                FilterChip(
                    selected = selected,
                    onClick = { onExtraLoadChange(preset) },
                    label = {
                        Text(if (preset == 0f) "无负重" else "+${preset.toInt()} kg")
                    }
                )
            }
        }
    }
}

fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
