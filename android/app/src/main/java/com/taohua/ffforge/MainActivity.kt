package com.taohua.ffforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.taohua.ffforge.core.FFForgeAppHost
import com.taohua.ffforge.ui.App
import com.taohua.ffforge.ui.FFForgeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val manager = (application as FFForgeAppHost).manager
        setContent {
            FFForgeTheme {
                App(manager = manager)
            }
        }
    }
}
