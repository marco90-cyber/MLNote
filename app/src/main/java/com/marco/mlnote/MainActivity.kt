package com.marco.mlnote

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.marco.mltheme.MLTheme
import com.marco.mltheme.MLThemeSettings
import androidx.compose.foundation.isSystemInDarkTheme

import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // icone delle barre di sistema leggibili anche quando il tema scelto è diverso da quello di Android
            val mode = MLThemeSettings.get(LocalContext.current).theme
            val dark = if (mode == "auto") isSystemInDarkTheme() else mode == "dark"
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MLTheme { App() }
        }
    }
}

@Composable
private fun App() {
    val store = Store.get(LocalContext.current)
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    val open = store.lists.find { it.id == openId }
    when {
        scanning -> {
            BackHandler { scanning = false }
            ReceiptScreen(store, openId, onBack = { scanning = false }) {
                openId = it
                scanning = false
            }
        }
        settings -> {
            BackHandler { settings = false }
            SettingsScreen(store) { settings = false }
        }
        open != null -> {
            BackHandler { openId = null }
            ListScreen(store, open, onScan = { scanning = true }) { openId = null }
        }
        else -> HomeScreen(store, onOpen = { openId = it }, onScan = { scanning = true }, onSettings = { settings = true })
    }
}

fun share(ctx: Context, list: NoteList) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, list.name)
        .putExtra(Intent.EXTRA_TEXT, shareText(list))
    ctx.startActivity(Intent.createChooser(send, "Condividi lista"))
}

fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
