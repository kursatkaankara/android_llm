package io.github.kursatkaankara.localllm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.kursatkaankara.localllm.ui.AppRoot
import io.github.kursatkaankara.localllm.ui.theme.LocalLlmTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            LocalLlmTheme {
                AppRoot()
            }
        }
    }
}
