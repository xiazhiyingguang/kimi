package com.wanderpop.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import com.wanderpop.app.ui.buddy.BuddyApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val light = SystemBarStyle.light(0, 0)
        enableEdgeToEdge(statusBarStyle = light, navigationBarStyle = light)
        setContent { BuddyApp() }
    }
}
