package com.nextv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nextv.ui.components.NexTVApp
import com.nextv.ui.theme.NexTVTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Leanback launcher activity hosting the Compose for TV root shell.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NexTVTheme {
                NexTVApp()
            }
        }
    }
}
