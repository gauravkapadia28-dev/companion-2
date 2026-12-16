package com.companion2.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.companion2.app.ui.Companion2Root

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Everything in this app is private: keep it out of recents thumbnails and screenshots.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val runtime = (application as Companion2Application).runtime
        setContent {
            MaterialTheme {
                Companion2Root(runtime)
            }
        }
    }
}
