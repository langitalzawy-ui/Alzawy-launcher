package com.alzawy.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.alzawy.launcher.ui.AlzawyApp
import com.alzawy.launcher.ui.AlzawyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AlzawyTheme { AlzawyApp() } }
    }
}
