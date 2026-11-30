package dev.zen.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZenShellScreen()
        }
    }
}

@Composable
private fun ZenShellScreen() {
    MaterialTheme(
        colorScheme =
        darkColorScheme(
            background = Color(0xFF0D0F0E),
            surface = Color(0xFF0D0F0E),
            onBackground = Color(0xFFE6E8E6),
            onSurface = Color(0xFFE6E8E6),
        ),
    ) {
        Scaffold { innerPadding ->
            Box(
                modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Zen",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
    }
}
