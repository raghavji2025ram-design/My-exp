package com.example

import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.PosterBoxScreen
import com.example.ui.PosterViewModel

class MainActivity : ComponentActivity() {

    private val posterViewModel: PosterViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleIncomingIntent(intent)
        setContent {
            PosterBoxScreen(viewModel = posterViewModel)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val widgetCategoryName = intent.getStringExtra(com.example.widget.MyExpWidgetProvider.EXTRA_OPEN_CATEGORY)
        if (!widgetCategoryName.isNullOrBlank()) {
            runCatching { com.example.model.MediaCategory.valueOf(widgetCategoryName) }
                .getOrNull()
                ?.let { category ->
                    posterViewModel.openCategoryFromWidget(category)
                }
        }
        if (intent.action != Intent.ACTION_SEND) return
        if (intent.type != "text/plain") return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: return
        if (sharedText.isNotBlank()) {
            posterViewModel.handleSharedMusicText(sharedText)
        }
    }
}
