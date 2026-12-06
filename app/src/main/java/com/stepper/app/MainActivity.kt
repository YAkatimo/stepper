package com.stepper.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Stairs
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stepper.app.ui.StepperViewModel
import com.stepper.app.ui.screens.CalibrationScreen
import com.stepper.app.ui.screens.HistoryScreen
import com.stepper.app.ui.screens.WorkoutScreen
import com.stepper.app.ui.theme.StepperTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StepperTheme {
                StepperApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepperApp(viewModel: StepperViewModel = viewModel()) {
    val context = LocalContext.current
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var ignoringBatteryOpt by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    val snapshot by viewModel.snapshot.collectAsState()
    val capabilities by viewModel.capabilities.collectAsState()
    val sessions by viewModel.sessions.collectAsState()
    val config by viewModel.config.collectAsState()
    val waveform by viewModel.accelWaveform.collectAsState()
    val previewAccel by viewModel.previewVerticalAccel.collectAsState()

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    var hasPermissions by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasPermissions = requiredPermissions.all { perm ->
            result[perm] == true ||
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val titles = listOf("梯步 · 爬楼锻炼", "锻炼记录", "校准与调试")

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(titles[selectedTab]) })
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Stairs, contentDescription = "锻炼") },
                    label = { Text("锻炼") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = "记录") },
                    label = { Text("记录") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "校准") },
                    label = { Text("校准") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> WorkoutScreen(
                    snapshot = snapshot,
                    capabilities = capabilities,
                    extraLoadKg = config.extraLoadKg,
                    hasRequiredPermissions = hasPermissions,
                    isIgnoringBatteryOptimizations = ignoringBatteryOpt,
                    onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                    onRequestBatteryWhitelist = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                        ignoringBatteryOpt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                    },
                    onExtraLoadChange = { newLoad ->
                        viewModel.updateConfig(config.copy(extraLoadKg = newLoad))
                    },
                    onStart = {
                        if (!hasPermissions) {
                            permissionLauncher.launch(requiredPermissions)
                        } else {
                            viewModel.startWorkout()
                        }
                    },
                    onTogglePause = { viewModel.togglePause() },
                    onCompleteSet = { viewModel.completeCurrentSet() },
                    onStop = { viewModel.stopWorkout() }
                )
                1 -> HistoryScreen(
                    sessions = sessions,
                    onDeleteSession = { viewModel.deleteSession(it) }
                )
                2 -> CalibrationScreen(
                    config = config,
                    capabilities = capabilities,
                    waveform = waveform,
                    liveVerticalAccel = if (snapshot.isRunning) snapshot.verticalAccelMps2 else previewAccel,
                    onConfigChange = { viewModel.updateConfig(it) },
                    onStartPreview = { viewModel.startCalibrationPreview() },
                    onStopPreview = { viewModel.stopCalibrationPreview() }
                )
            }
        }
    }
}
