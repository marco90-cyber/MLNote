@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLThemeSettingsGroup
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.time.LocalDate

private val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)

@Composable
fun HomeScreen(store: Store, onOpen: (String) -> Unit, onScan: () -> Unit, onSettings: () -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("MLNote", fontWeight = FontWeight.SemiBold) }, actions = {
                IconButton(onClick = onScan) { Icon(Icons.Filled.DocumentScanner, "Leggi scontrino") }
                IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Impostazioni") }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Nuova lista") })
        }
    ) { pad ->
        if (store.lists.isEmpty()) Empty("Nessuna lista.\nCreane una con “Nuova lista”.", Modifier.padding(pad))
        else LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(store.lists, key = { it.id }) { l ->
                Card(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { onOpen(l.id) }) {
                    Column(Modifier.padding(20.dp)) {
                        Text(l.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Counter(l)
                    }
                }
            }
        }
    }
    if (adding) NameDialog("Nuova lista", "", onDismiss = { adding = false }) {
        adding = false
        onOpen(store.addList(it))
    }
}

@Composable
private fun Counter(l: NoteList) {
    val missing = if (l.missingCents > 0) " · mancano ${euro(l.missingCents)}" else ""
    Text(
        if (l.items.isEmpty()) "Ancora vuota" else "Ne hai ${l.owned} su ${l.items.size}$missing",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
    )
    val progress = if (l.items.isEmpty()) 0f else l.owned.toFloat() / l.items.size
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Empty(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ListScreen(store: Store, list: NoteList, onScan: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var pasting by rememberSaveable { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current

    fun add() {
        if (text.isBlank()) return
        store.putItem(list.id, Item(name = text.trim()))
        text = ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    IconButton(onClick = onScan) { Icon(Icons.Filled.DocumentScanner, "Leggi scontrino") }
                    IconButton(onClick = { share(ctx, list) }) { Icon(Icons.Filled.Share, "Condividi") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Rinomina") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Togli tutte le spunte") }, onClick = {
                                menu = false
                                store.update(list.id) { l -> l.copy(items = l.items.map { it.checked(false) }) }
                            })
                            DropdownMenuItem(text = { Text("Elimina lista") }, onClick = { menu = false; deleting = true })
                        }
                    }
                })
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                OutlinedTextField(
                    value = text,
                    // incollando più righe si apre l'anteprima dell'elenco
                    onValueChange = { if ('\n' in it) { pasting = it; text = "" } else text = it },
                    leadingIcon = {
                        IconButton(onClick = { pasting = clipboard.getText()?.text.orEmpty() }) {
                            Icon(Icons.Filled.ContentPaste, "Incolla un elenco")
                        }
                    },
                    placeholder = { Text("Aggiungi una voce") },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = sentences,
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    trailingIcon = { IconButton(onClick = { add() }) { Icon(Icons.Filled.Add, "Aggiungi") } },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp)
                )
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Counter(list) }
            if (list.items.isEmpty()) Empty("Scrivi qui sotto la prima voce.")
            else {
                val scroll = rememberLazyListState()
                val reorder = rememberReorderableLazyListState(scroll) { from, to -> store.moveItem(list.id, from.key, to.key) }
                LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                    items(list.items, key = { it.id }) { item ->
                        ReorderableItem(reorder, key = item.id) { dragging ->
                            Surface(shadowElevation = if (dragging) 6.dp else 0.dp, tonalElevation = if (dragging) 6.dp else 0.dp) {
                                // Surface sovrappone i figli: la Column mette il sottomenu sotto la voce
                                val handle = Modifier.draggableHandle()
                                Column {
                                    ItemRow(store, item,
                                        handle = handle,
                                        onChange = { store.putItem(list.id, it) },
                                        onClick = { editingId = item.id })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pasting?.let { start ->
        PasteDialog(start, onDismiss = { pasting = null }) {
            store.addItems(list.id, it)
            pasting = null
        }
    }

    list.items.find { it.id == editingId }?.let { item ->
        ItemEditor(store, item,
            onDismiss = { editingId = null },
            onSave = { store.putItem(list.id, it); editingId = null },
            onDelete = { store.deleteItem(list.id, item); editingId = null })
    }
    if (renaming) NameDialog("Rinomina lista", list.name, onDismiss = { renaming = false }) { name ->
        store.update(list.id) { it.copy(name = name) }
        renaming = false
    }
    if (deleting) Confirm("Eliminare “${list.name}” con tutte le voci?", onDismiss = { deleting = false }) {
        deleting = false
        store.deleteList(list.id)
        onBack()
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
private fun PasteDialog(initial: String, onDismiss: () -> Unit, onOk: (List<Item>) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val items = remember(text) { parseItems(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Incolla un elenco") },
        text = {
            OutlinedTextField(text, { text = it }, label = { Text("Una voce per riga") }, minLines = 5, maxLines = 10,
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
        confirmButton = { TextButton(onClick = onOk) { Text("Elimina") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}

@Composable
fun SettingsScreen(store: Store, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) toast(ctx, if (store.export(uri)) "Backup salvato" else "Backup non riuscito")
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) toast(ctx, if (store.restore(uri)) "Liste ripristinate" else "Questo file non è un backup valido")
    }
    val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
    MLSettingsScaffold("Impostazioni", onBack) {
        MLThemeSettingsGroup()
        Spacer(Modifier.height(12.dp))
        MLGroup("Backup") {
            MLNavRow("Salva un backup", "Liste e foto in un file zip", icon = Icons.Filled.Save) {
                save.launch("MLNote-${LocalDate.now()}.zip")
            }
            MLNavRow("Ripristina un backup", "Aggiunge le liste; quelle già presenti vengono sostituite", icon = Icons.Filled.Restore) {
                load.launch(arrayOf("application/zip", "application/octet-stream"))
            }
        }
        Text("MLNote $version", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp))
    }
}
