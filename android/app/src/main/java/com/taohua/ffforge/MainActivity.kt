package com.taohua.ffforge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.taohua.ffforge.core.AppLanguage
import com.taohua.ffforge.core.Appearance
import com.taohua.ffforge.core.FFForgeAppHost
import com.taohua.ffforge.core.Lang
import com.taohua.ffforge.core.ThemeMode
import com.taohua.ffforge.ui.App
import com.taohua.ffforge.ui.FFForgeTheme
import com.taohua.ffforge.ui.LocalAppLanguage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val manager = (application as FFForgeAppHost).manager
        val appContext = applicationContext
        setContent {
            val systemDark = isSystemInDarkTheme()
            var themeMode by remember { mutableStateOf(Appearance.mode) }
            var language by remember { mutableStateOf(Lang.current) }
            FFForgeTheme(darkTheme = Appearance.isDark(themeMode, systemDark)) {
                CompositionLocalProvider(LocalAppLanguage provides language) {
                    App(
                        manager = manager,
                        themeMode = themeMode,
                        onCycleTheme = {
                            val next = ThemeMode.next(themeMode)
                            Appearance.set(appContext, next)
                            themeMode = next
                        },
                        onToggleLanguage = {
                            val next = if (Lang.current == AppLanguage.EN) {
                                AppLanguage.ZH
                            } else {
                                AppLanguage.EN
                            }
                            Lang.set(appContext, next)
                            language = next
                        },
                    )
                }
            }
        }
    }
}
