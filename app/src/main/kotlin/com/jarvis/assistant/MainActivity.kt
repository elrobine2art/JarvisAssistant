package com.jarvis.assistant

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jarvis.assistant.accessibility.JarvisAccessibilityService
import com.jarvis.assistant.ui.JarvisViewModel
import com.jarvis.assistant.ui.MainScreen
import com.jarvis.assistant.ui.theme.JarvisAssistantTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            JarvisAssistantTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val viewModel: JarvisViewModel = viewModel()

                    val micPermissionGranted = remember {
                        mutableStateOf(
                            ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        )
                    }

                    val permissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { granted -> micPermissionGranted.value = granted }

                    LaunchedEffect(Unit) {
                        if (!micPermissionGranted.value) {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }

                    // Re-check whether the accessibility service is enabled every time the
                    // activity resumes (the user typically enables it in Settings and comes back).
                    DisposableEffectRefreshOnResume(viewModel)

                    MainScreen(
                        viewModel = viewModel,
                        micPermissionGranted = micPermissionGranted.value,
                        onRequestMicPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onOpenAccessibilitySettings = { openAccessibilitySettings() }
                    )
                }
            }
        }
    }

    /**
     * Attempts to deep-link straight to Jarvis's row inside Settings > Accessibility.
     * Not all OEM Settings apps honor the highlight extras, so we always fall back to the
     * generic accessibility settings list, which is guaranteed to work everywhere.
     */
    private fun openAccessibilitySettings() {
        val serviceComponent = ComponentName(this, JarvisAccessibilityService::class.java)
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(
                ":settings:fragment_args_key",
                serviceComponent.flattenToString()
            )
            putExtra(
                ":settings:show_fragment_args",
                Bundle().apply {
                    putString(":settings:fragment_args_key", serviceComponent.flattenToString())
                }
            )
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }
}

/**
 * Small helper composable that refreshes [JarvisViewModel]'s cached accessibility-service
 * status whenever the activity returns to the foreground (ON_RESUME), without needing to
 * thread a Context/LifecycleOwner import mess into MainScreen itself.
 */
@androidx.compose.runtime.Composable
private fun DisposableEffectRefreshOnResume(viewModel: JarvisViewModel) {
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAccessibilityStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
