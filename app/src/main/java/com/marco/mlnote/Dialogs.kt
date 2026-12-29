@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.marco.mlnote

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)

/** Menu con le azioni di una lista o nota, uguale nella schermata principale e dentro. [extra]: voci in più in cima. */
@Composable
fun ListActions(store: Store, l: NoteList, open: Boolean, onGone: () -> Unit = {}, extra: (@Composable () -> Unit)? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val undo = LocalUndo.current
    var styling by rememberSaveable { mutableStateOf(false) }
    var reminding by rememberSaveable { mutableStateOf(false) }
    val kind = if (l.isNote) "Nota" else "Lista"
    DropdownMenu(open, onDismiss) {
        if (l.trashedAt != null) {
            DropdownMenuItem(text = { Text("Ripristina") }, leadingIcon = { Icon(Icons.Filled.RestoreFromTrash, null) },
                onClick = { onDismiss(); store.untrash(l.id) })
            return@DropdownMenu
        }
        extra?.invoke()
        DropdownMenuItem(text = { Text(if (l.pinned) "Togli dalle fissate" else "Fissa in alto") },
            leadingIcon = { Icon(if (l.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, null) },
            onClick = { onDismiss(); store.update(l.id, touch = false) { it.copy(pinned = !it.pinned) } })
        DropdownMenuItem(text = { Text("Promemoria") }, leadingIcon = { Icon(Icons.Filled.Notifications, null) },
            onClick = { onDismiss(); reminding = true })
        DropdownMenuItem(text = { Text("Nome, colore e icona") }, leadingIcon = { Icon(Icons.Filled.Palette, null) },
            onClick = { onDismiss(); styling = true })
        DropdownMenuItem(text = { Text("Condividi") }, leadingIcon = { Icon(Icons.Filled.Share, null) },
            onClick = { onDismiss(); share(ctx, l) })
        DropdownMenuItem(text = { Text(if (l.archived) "Togli dall’archivio" else "Archivia") },
            leadingIcon = { Icon(if (l.archived) Icons.Filled.Unarchive else Icons.Filled.Archive, null) },
            onClick = {
                onDismiss()
                store.update(l.id, touch = false) { it.copy(archived = !l.archived) }
                undo(if (l.archived) "$kind tolta dall’archivio" else "$kind archiviata") {
                    store.update(l.id, touch = false) { it.copy(archived = l.archived) }
                }
                onGone()
            })
        DropdownMenuItem(text = { Text("Sposta nel cestino") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
            onClick = {
                onDismiss()
                store.trash(l.id)
                undo("$kind nel cestino") { store.untrash(l.id) }
                onGone()
            })
    }
    if (styling) StyleDialog("Nome, colore e icona", l, onDismiss = { styling = false }) { new ->
        styling = false
        store.update(l.id, touch = false) { it.copy(name = new.name, color = new.color, icon = new.icon) }
    }
    if (reminding) ReminderDialog(l.reminder, onDismiss = { reminding = false }) { new ->
        reminding = false
        store.update(l.id, touch = false) { it.copy(reminder = new) }
    }
}

@Composable
fun StyleDialog(title: String, start: NoteList, onDismiss: () -> Unit, onOk: (NoteList) -> Unit) {
    var name by rememberSaveable { mutableStateOf(start.name) }
    var color by rememberSaveable { mutableStateOf(start.color) }
    var icon by rememberSaveable { mutableStateOf(start.icon) }
    val valid = start.isNote || name.isNotBlank()
    fun ok() {
        if (valid) onOk(start.copy(name = name.trim(), color = color, icon = icon))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = sentences, keyboardActions = KeyboardActions(onDone = { ok() }))
                StylePicker(color, icon, { color = it }, { icon = it })
            }
        },
        confirmButton = { TextButton(onClick = { ok() }, enabled = valid) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}

/** Pallini dei colori e icone fra cui scegliere. */
@Composable
fun StylePicker(color: String, icon: String, onColor: (String) -> Unit, onIcon: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf("" to "Colore del tema") + TINTS.map { it.key to it.label }).forEach { (key, label) ->
                val on = color == key
                Box(
                    Modifier.size(42.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { onColor(key) }
                        .border(2.dp, if (on) cs.onSurface else cs.surfaceContainerHigh, CircleShape).padding(5.dp)
                        .clip(CircleShape).background(tintOf(key)).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center
                ) { if (on) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = cs.surface) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ICONS.forEach { (key, vector) ->
                val on = icon == key
                // toccando di nuovo l'icona scelta si torna a quella normale
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (on) tintOf(color) else cs.surfaceContainerHighest)
                        .selectable(on, role = Role.RadioButton) { onIcon(if (on) "" else key) },
                    contentAlignment = Alignment.Center
                ) { Icon(vector, "Icona ${ICON_NAMES[key]}", Modifier.size(22.dp), tint = if (on) cs.surface else cs.onSurfaceVariant) }
            }
        }
    }
}

private val longDay = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ITALIAN)

@Composable
fun ReminderDialog(current: Reminder?, onDismiss: () -> Unit, onOk: (Reminder?) -> Unit) {
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    val start = remember { current?.let { Instant.ofEpochMilli(it.next).atZone(zone).toLocalDateTime() } ?: LocalDate.now().plusDays(1).atTime(9, 0) }
    var day by rememberSaveable { mutableLongStateOf(start.toLocalDate().toEpochDay()) }
    var minute by rememberSaveable { mutableIntStateOf(start.hour * 60 + start.minute) }
    var repeat by rememberSaveable { mutableStateOf(current?.repeat ?: "no") }
    var picking by rememberSaveable { mutableStateOf("") }
    val date = LocalDate.ofEpochDay(day)
    val time = LocalTime.of(minute / 60, minute % 60)
    val chosen = Reminder(date.atTime(time).atZone(zone).toInstant().toEpochMilli(), repeat).after(System.currentTimeMillis())
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) toast(ctx, "Senza il permesso per le notifiche il promemoria non si vede")
        onOk(chosen)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Notifications, null) },
        title = { Text("Promemoria") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picking = "day" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text(longDay.format(date))
                }
                OutlinedButton(onClick = { picking = "time" }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Schedule, null); Spacer(Modifier.width(8.dp)); Text(time.toString())
                }
                Text("Ripeti", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    REPEATS.forEach { (key, label) -> FilterChip(repeat == key, { repeat = key }, { Text(label) }) }
                }
                if (chosen == null) Text("Questo momento è già passato.", color = MaterialTheme.colorScheme.error)
                if (current != null) TextButton(onClick = { onOk(null) }) { Text("Togli il promemoria", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen != null, onClick = {
                if (Build.VERSION.SDK_INT >= 33 && !Reminders.allowed(ctx)) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else onOk(chosen)
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })

    if (picking == "day") {
        // il calendario di Material lavora in UTC
        val state = rememberDatePickerState(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { picking = "" }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                picking = ""
            }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { picking = "" }) { Text("Annulla") } }) { DatePicker(state) }
    }
    if (picking == "time") {
        val state = rememberTimePickerState(minute / 60, minute % 60, is24Hour = true)
        AlertDialog(onDismissRequest = { picking = "" },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
            confirmButton = { TextButton(onClick = { minute = state.hour * 60 + state.minute; picking = "" }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = "" }) { Text("Annulla") } })
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    fun ok() {
        if (name.isNotBlank()) onOk(name.trim())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true,
                keyboardOptions = sentences, keyboardActions = KeyboardActions(onDone = { ok() }))
        },
        confirmButton = { TextButton(onClick = { ok() }, enabled = name.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}

@Composable
fun PasteDialog(initial: String, onDismiss: () -> Unit, onOk: (List<Item>) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val items = remember(text) { parseItems(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Incolla un elenco") },
        text = {
            OutlinedTextField(text, { text = it }, label = { Text("Una voce per riga") }, minLines = 5, maxLines = 10,
                supportingText = { Text("Una riga come “Frutta:” fa da categoria") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            TextButton(onClick = { onOk(items) }, enabled = items.isNotEmpty()) {
                Text(if (items.size == 1) "Aggiungi 1 voce" else "Aggiungi ${items.size} voci")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}

@Composable
fun Confirm(text: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onOk) { Text("Elimina", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}
