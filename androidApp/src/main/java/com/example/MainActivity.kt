package com.example

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.i18n.LocaleHelper
import com.example.ui.UrgentCallGuardAppNav
import com.example.ui.theme.UrgentCallGuardTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as UrgentCallGuardApp
        setContent {
            UrgentCallGuardTheme {
                UrgentCallGuardAppNav(container = app.container)
            }
        }
    }
}
