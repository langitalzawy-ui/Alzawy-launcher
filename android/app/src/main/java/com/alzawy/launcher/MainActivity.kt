package com.alzawy.launcher

import android.graphics.Color
import android.os.Bundle
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.alzawy.launcher.ui.AlzawyApp
import com.alzawy.launcher.ui.AlzawyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent { AlzawyTheme { AlzawyApp() } }
        // Catat waktu frame pertama + RAM setelah frame benar-benar digambar (tanpa menahan frame itu).
        val decor = window.decorView
        val observer = decor.viewTreeObserver
        observer.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                decor.post {
                    Perf.logFirstFrame(this@MainActivity)
                    if (observer.isAlive) observer.removeOnDrawListener(this)
                }
            }
        })
    }
}
