package com.bharatinfohub.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bharatinfohub.app.ui.BharatGlassTheme
import com.bharatinfohub.app.ui.MasterSearchScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BharatGlassTheme {
                MasterSearchScreen()
            }
        }
    }
}
