package com.g2ray.control

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.g2ray.control.data.AccountStore
import com.g2ray.control.ui.MainScreen
import com.g2ray.control.ui.theme.G2RayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val accountStore = AccountStore(applicationContext)
        setContent {
            G2RayTheme {
                MainScreen(accountStore = accountStore)
            }
        }
    }
}
