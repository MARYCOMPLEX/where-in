package com.foodagent.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.foodagent.app.feature.chat.ChatScreen
import com.foodagent.app.feature.chat.ChatViewModel
import com.foodagent.app.ui.theme.FoodAgentTheme
import com.foodagent.app.ui.theme.JiangnanInkSplashOverlay

class MainActivity : ComponentActivity() {

    companion object {
        // Play the Jiangnan Ink Bloom launch reveal once per cold process launch
        // so rotation or configuration changes never replay the splash.
        @Volatile
        private var hasPlayedColdSplash: Boolean = false
    }

    private val chatViewModel: ChatViewModel by lazy {
        ViewModelProvider(this)[ChatViewModel::class.java]
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Foreground research still runs even if user declines notification permission.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Immediately hand off from Android 12+ Xuan-paper starting window to our Compose
        // V04 Jiangnan Ink Bloom animation without any system fade or default icon pop.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        configureDisplayCutoutAndEdgeToEdge()

        val shouldPlayColdSplash = !hasPlayedColdSplash && savedInstanceState == null
        if (shouldPlayColdSplash) {
            hasPlayedColdSplash = true
        } else {
            requestNotificationPermissionIfNeeded()
        }

        setContent {
            FoodAgentTheme {
                var showInkSplash by remember { mutableStateOf(shouldPlayColdSplash) }
                Box(modifier = Modifier.fillMaxSize()) {
                    ChatScreen(viewModel = chatViewModel)
                    if (showInkSplash) {
                        JiangnanInkSplashOverlay(
                            onFinished = {
                                showInkSplash = false
                                requestNotificationPermissionIfNeeded()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        chatViewModel.onAppForegroundChanged(true)
    }

    override fun onPause() {
        chatViewModel.onAppForegroundChanged(false)
        super.onPause()
    }

    private fun configureDisplayCutoutAndEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
