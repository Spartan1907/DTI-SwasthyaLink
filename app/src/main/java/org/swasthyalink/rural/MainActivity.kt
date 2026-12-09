package org.swasthyalink.rural

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.swasthyalink.rural.ui.AppRoot
import org.swasthyalink.rural.ui.theme.SwasthyaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as SwasthyaApp
        setContent {
            SwasthyaTheme { AppRoot(app) }
        }
    }
}
