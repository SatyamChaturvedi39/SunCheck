package com.suncheck.edge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suncheck.edge.ui.Dashboard

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Night else Day) {
                Dashboard(viewModel())
            }
        }
    }
}

private val Day = lightColorScheme(
    primary = Color(0xFF775000), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFFFDEA5),
    onPrimaryContainer = Color(0xFF352400), secondary = Color(0xFF215D73),
    secondaryContainer = Color(0xFFCCEAF5), onSecondaryContainer = Color(0xFF082F3D),
    background = Color(0xFFF4F7FA), onBackground = Color(0xFF102237),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF102237),
    surfaceVariant = Color(0xFFE8EFF5), onSurfaceVariant = Color(0xFF43556A), outline = Color(0xFF6E8092),
)

private val Night = darkColorScheme(
    primary = Color(0xFFFFC97A), onPrimary = Color(0xFF322200), primaryContainer = Color(0xFF4E350D),
    onPrimaryContainer = Color(0xFFFFDCA3), secondary = Color(0xFF9DD5ED),
    secondaryContainer = Color(0xFF163C50), onSecondaryContainer = Color(0xFFD7F1FA),
    background = Color(0xFF0B1523), onBackground = Color(0xFFF0F5FC),
    surface = Color(0xFF142334), onSurface = Color(0xFFF0F5FC),
    surfaceVariant = Color(0xFF213347), onSurfaceVariant = Color(0xFFC0CCDB), outline = Color(0xFF8297AB),
)
