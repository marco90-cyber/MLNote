@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLTheme

/** Sceglie quale nota mostrare nel widget, quando lo si mette o dopo. */
class PickNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
        setResult(RESULT_CANCELED, result) // uscendo senza scegliere il widget non viene messo
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        enableEdgeToEdge()
        val store = Store.get(this)
        fun pick(id: String) {
            NoteWidget.choose(this, widget, id)
            setResult(RESULT_OK, result)
            finish()
        }
        setContent {
            MLTheme {
                val cs = MaterialTheme.colorScheme
                val notes = store.lists.filter { it.isNote && it.active }.sortedByDescending { it.pinned }
                Scaffold(containerColor = cs.surface, topBar = { TopAppBar(title = { Text("Scegli una nota") }) }) { pad ->
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 16.dp)) {
                        item {
                            Row(Modifier.fillMaxWidth().paperCard(cs.primaryContainer, cs.primaryContainer)
                                .clickable { pick(store.addList(NoteList(name = "", isNote = true))) }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Add, null, tint = cs.onPrimaryContainer)
                                Text("Nuova nota", Modifier.padding(start = 12.dp), color = cs.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        items(notes, key = { it.id }) { n ->
                            Column(Modifier.fillMaxWidth().paperCard(cardColor(n.color), cardBorder(n.color)).clickable { pick(n.id) }.padding(14.dp)) {
                                Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                                    color = tintOf(n.color), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (n.text.isNotEmpty()) Text(n.text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Finestrella sopra la Home per modificare la nota del widget. Android non permette di scrivere dentro un widget. */
class EditNoteActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store.get(this)
        val id = intent.getStringExtra(Reminders.EXTRA_LIST)
        setContent {
            MLTheme {
                val note = store.find(id)?.takeIf { it.trashedAt == null }
                if (note == null) {
                    LaunchedEffect(Unit) { finish() }
                    return@MLTheme
                }
                Tinted(note.color) {
                    val draft = rememberDraft(store, note)
                    fun close() {
                        draft.save()
                        finish()
                    }
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))
                        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Chiudi") { close() }
                        .safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()
                            .paperCard(cardColor(note.color), cardBorder(note.color), 24.dp)
                            // un tocco sulla scheda non deve chiuderla
                            .clickable(remember { MutableInteractionSource() }, null) {}
                            .padding(top = 8.dp, bottom = 8.dp)) {
                            NoteTitle(draft)
                            NoteBody(draft, Modifier.weight(1f, fill = false).heightIn(min = 160.dp))
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    draft.save()
                                    startActivity(Intent(this@EditNoteActivity, MainActivity::class.java).putExtra(Reminders.EXTRA_LIST, note.id)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                                    finish()
                                }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Apri nell’app", tint = MaterialTheme.colorScheme.primary) }
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { close() }) { Text("Fatto") }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Se si va altrove la finestrella non resta aperta dietro: il testo è già salvato. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }
}
