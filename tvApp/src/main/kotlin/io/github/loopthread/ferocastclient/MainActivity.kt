package io.github.loopthread.ferocastclient

import android.os.Bundle
import io.github.loopthread.ferocastclient.data.storage.AppContextHolder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppContextHolder.context = this

        setContent {
            TvApp()
        }
    }
}
