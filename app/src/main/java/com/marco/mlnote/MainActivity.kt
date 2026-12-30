package com.marco.mlnote

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.marco.mltheme.MLTheme
import com.marco.mltheme.MLThemeSettings
import com.marco.mltheme.Motion
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Lista da aprire, chiesta toccando un promemoria. */
    private val asked = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) asked.value = intent.getStringExtra(Reminders.EXTRA_LIST)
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
            MLTheme { App(asked) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Reminders.EXTRA_LIST)?.let { asked.value = it }
    }
}

/** Mostra in basso un messaggio con "Annulla". */
val LocalUndo = staticCompositionLocalOf<(String, () -> Unit) -> Unit> { { _, _ -> } }

@Composable
private fun App(asked: MutableState<String?>) {
    val store = Store.get(LocalContext.current)
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    // "", "settings", "scan", "archive" o "trash"
    var page by rememberSaveable { mutableStateOf("") }
    var scanning by rememberSaveable { mutableStateOf(false) }
    val homeState = rememberSaveable(saver = HomeState.Saver) { HomeState() }
    val homeScroll = rememberLazyStaggeredGridState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun open(id: String, item: String? = null) {
        openId = id
        focus = item
    }

    LaunchedEffect(asked.value) {
        val id = asked.value ?: return@LaunchedEffect
        asked.value = null
        if (store.find(id)?.trashedAt == null && store.find(id) != null) {
            scanning = false
            page = ""
            open(id)
        }
    }

    val route = when {
        scanning -> "scan"
        store.find(openId) != null -> "open:$openId"
        else -> page
    }
    val undo: (String, () -> Unit) -> Unit = { text, action ->
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            if (snack.showSnackbar(text, "Annulla", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) action()
        }
    }

    val ctx = LocalContext.current
    // il widget segue tema e colori scelti nell'app
    val theme = MLThemeSettings.get(ctx)
    LaunchedEffect(theme.theme, theme.accent) { NoteWidget.refresh(ctx) }

    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) { update = Updater.autoCheck(ctx, Looks.get(ctx)) }
    update?.let { UpdateDialog(it) { update = null } }

    CompositionLocalProvider(LocalUndo provides undo) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            AnimatedContent(route, label = "schermata", transitionSpec = {
                // si va avanti verso destra, si torna indietro verso sinistra
                val way = if (depth(targetState) >= depth(initialState)) 1 else -1
                (slideInHorizontally(tween(Motion.PAGE_SNAP, easing = Motion.EmphasizedDecelerate)) { way * it / 6 } + fadeIn(tween(Motion.PAGE_SNAP))) togetherWith
                    (slideOutHorizontally(tween(Motion.PAGE_SNAP)) { -way * it / 6 } + fadeOut(tween(Motion.FADE)))
            }) { r ->
                when {
                    r == "scan" -> {
                        BackHandler { scanning = false }
                        ReceiptScreen(store, openId, onBack = { scanning = false }) {
                            open(it)
                            scanning = false
                        }
                    }
                    r == "settings" -> {
                        BackHandler { page = "" }
                        SettingsScreen(store) { page = "" }
                    }
                    r == "archive" || r == "trash" -> {
                        BackHandler { page = "" }
                        FolderScreen(store, trash = r == "trash", onOpen = { open(it) }) { page = "" }
                    }
                    r.startsWith("open:") -> {
                        // null mentre la schermata esce, se la lista è stata appena eliminata
                        val list = store.find(r.removePrefix("open:"))
                        val back = { openId = null }
                        if (list != null) Tinted(list.color) {
                            if (list.isNote) NoteScreen(store, list, back)
                            else {
                                BackHandler(onBack = back)
                                ListScreen(store, list, focus, onScan = { scanning = true }, onBack = back)
                            }
                        }
                    }
                    else -> HomeScreen(store, homeState, homeScroll, onOpen = ::open, onPage = {
                        if (it == "scan") scanning = true else page = it
                    })
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                // sopra il campo per aggiungere le voci e le categorie
                .padding(bottom = if (route.startsWith("open:")) 132.dp else 80.dp))
        }
    }
}

private fun depth(route: String) = when {
    route.isEmpty() -> 0
    route == "scan" -> 3
    route.startsWith("open:") -> 2
    else -> 1
}

fun share(ctx: Context, list: NoteList) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, list.title)
        .putExtra(Intent.EXTRA_TEXT, shareText(list))
    ctx.startActivity(Intent.createChooser(send, if (list.isNote) "Condividi nota" else "Condividi lista"))
}

fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
