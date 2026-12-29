@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Nota di testo: si salva da sola mentre si scrive. */
@Composable
fun NoteScreen(store: Store, note: NoteList, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var name by rememberSaveable(note.id) { mutableStateOf(note.name) }
    var body by rememberSaveable(note.id) { mutableStateOf(note.body) }
    var menu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    var savedName by rememberSaveable(note.id) { mutableStateOf(note.name) }

    fun save() {
        savedName = name
        store.update(note.id) { it.copy(name = name, body = body) }
    }
    fun back() {
        save()
        // una nota rimasta vuota non serve a niente
        if (name.isBlank() && body.isBlank()) store.deleteForever(setOf(note.id))
        onBack()
    }

    LaunchedEffect(name, body) {
        delay(400)
        save()
    }
    // il nome si può cambiare anche dal menu
    LaunchedEffect(note.name) { if (note.name != savedName) { name = note.name; savedName = name } }
    DisposableEffect(note.id) { onDispose { save() } }
    LaunchedEffect(Unit) { if (note.name.isEmpty() && note.body.isEmpty()) focus.requestFocus() }
    BackHandler { back() }

    val clear = TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)

    Scaffold(
        containerColor = cs.surface,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = { back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    IconButton(onClick = { store.update(note.id, touch = false) { it.copy(pinned = !it.pinned) } }) {
                        Icon(if (note.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (note.pinned) "Togli dalle fissate" else "Fissa in alto")
                    }
                    Box {
                        IconButton(onClick = { save(); menu = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
                        ListActions(store, note, menu, onGone = onBack) { menu = false }
                    }
                })
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .paperCard(cardColor(note.color), cardBorder(note.color), 20.dp)
        ) {
            TextField(name, { name = it }, placeholder = { Text("Titolo", style = MaterialTheme.typography.titleLarge) }, singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, color = cs.primary), colors = clear,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth())
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (note.edited > 0) Text(dateText(note.edited), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                note.reminder?.let { Tag(dateText(it.next), Icons.Filled.Notifications) }
            }
            TextField(body, { body = it }, placeholder = { Text("Scrivi qui…") }, colors = clear,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focus))
        }
    }
}
