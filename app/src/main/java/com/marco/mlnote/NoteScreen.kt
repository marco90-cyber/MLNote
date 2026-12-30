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

/** Testo che si sta scrivendo in una nota. */
class NoteDraft(private val store: Store, private val id: String, name: MutableState<String>, body: MutableState<String>,
            savedName: MutableState<String>, savedBody: MutableState<String>) {
    var name by name
    var body by body
    private var savedName by savedName
    private var savedBody by savedBody

    /** Salva solo se qui si è scritto qualcosa, per non coprire le modifiche fatte altrove. */
    fun save() {
        if (name == savedName && body == savedBody) return
        savedName = name
        savedBody = body
        store.update(id) { it.copy(name = name, body = body) }
    }

    /** Prende le modifiche arrivate da fuori: dal menu, dal widget o dall'app. */
    fun follow(note: NoteList) {
        if (note.name != savedName) { name = note.name; savedName = note.name }
        if (note.body != savedBody) { body = note.body; savedBody = note.body }
    }
}

/** La nota si salva da sola mentre si scrive e quando si esce. */
@Composable
fun rememberDraft(store: Store, note: NoteList): NoteDraft {
    val name = rememberSaveable(note.id) { mutableStateOf(note.name) }
    val body = rememberSaveable(note.id) { mutableStateOf(note.body) }
    val savedName = rememberSaveable(note.id) { mutableStateOf(note.name) }
    val savedBody = rememberSaveable(note.id) { mutableStateOf(note.body) }
    val draft = remember(note.id) { NoteDraft(store, note.id, name, body, savedName, savedBody) }
    LaunchedEffect(note.name, note.body) { draft.follow(note) }
    LaunchedEffect(draft.name, draft.body) {
        delay(400)
        draft.save()
    }
    DisposableEffect(note.id) { onDispose { draft.save() } }
    return draft
}

@Composable
private fun clearField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)

@Composable
fun NoteTitle(draft: NoteDraft, modifier: Modifier = Modifier) =
    TextField(draft.name, { draft.name = it }, placeholder = { Text("Titolo", style = MaterialTheme.typography.titleLarge) }, singleLine = true,
        textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary), colors = clearField(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        modifier = modifier.fillMaxWidth())

@Composable
fun NoteBody(draft: NoteDraft, modifier: Modifier = Modifier) =
    TextField(draft.body, { draft.body = it }, placeholder = { Text("Scrivi qui…") }, colors = clearField(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = modifier.fillMaxWidth())

/** Nota di testo a tutto schermo. */
@Composable
fun NoteScreen(store: Store, note: NoteList, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val draft = rememberDraft(store, note)
    var menu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun back() {
        draft.save()
        // una nota rimasta vuota non serve a niente, a meno che non sia in un widget
        if (draft.name.isBlank() && draft.body.isBlank() && !NoteWidget.shows(store.ctx, note.id)) store.deleteForever(setOf(note.id))
        onBack()
    }

    LaunchedEffect(Unit) { if (note.name.isEmpty() && note.body.isEmpty()) focus.requestFocus() }
    BackHandler { back() }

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
                        IconButton(onClick = { draft.save(); menu = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
                        ListActions(store, note, menu, onGone = onBack) { menu = false }
                    }
                })
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .paperCard(cardColor(note.color), cardBorder(note.color), 20.dp)
        ) {
            NoteTitle(draft)
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (note.edited > 0) Text(dateText(note.edited), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                note.reminder?.let { Tag(dateText(it.next), Icons.Filled.Notifications) }
            }
            NoteBody(draft, Modifier.weight(1f).focusRequester(focus))
        }
    }
}
