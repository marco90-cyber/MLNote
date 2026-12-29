@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLHaptics
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** Riga sullo schermo: il titolo di una categoria (con [item] null) o una voce. */
private class Line(val category: String, val item: Item?) {
    val key get() = item?.id ?: "categoria:$category"
}

@Composable
fun ListScreen(store: Store, list: NoteList, focus: String?, onScan: () -> Unit, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val undo = LocalUndo.current
    val clipboard = LocalClipboardManager.current
    var menu by remember { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var pasting by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    // categoria in cui finiscono le voci aggiunte da qui
    var category by rememberSaveable { mutableStateOf("") }
    var flash by rememberSaveable { mutableStateOf(focus) }

    val categories = list.categories
    val shown = list.shown(filter)
    val lines = buildList {
        val titled = categories.any { it.isNotEmpty() }
        shown.forEachIndexed { i, item ->
            if (titled && (i == 0 || shown[i - 1].category != item.category)) add(Line(item.category, null))
            add(Line(item.category, item))
        }
    }
    val movable = filter == Filter.ALL && list.sort == "manual"
    val scroll = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(scroll) { from, to -> store.moveItem(list.id, from.key, to.key) }

    LaunchedEffect(Unit) {
        val i = lines.indexOfFirst { it.item != null && it.item.id == flash }
        if (i >= 0) {
            scroll.scrollToItem(i + 1) // prima c'è il riepilogo
            delay(1800)
        }
        flash = null
    }

    fun put(item: Item) {
        val before = list.owned
        store.putItem(list.id, item)
        val after = store.find(list.id) ?: return
        if (after.owned == after.items.size && before < after.owned) MLHaptics.confirm(view)
    }

    fun add() {
        if (text.isBlank()) return
        store.putItem(list.id, Item(name = text.trim(), category = category))
        text = ""
        if (filter == Filter.HAVE) filter = Filter.ALL
    }

    fun delete(item: Item) {
        val index = list.items.indexOfFirst { it.id == item.id }
        store.deleteItem(list.id, item)
        undo("“${item.name}” eliminata") { store.restoreItem(list.id, item, index) }
    }

    Scaffold(
        containerColor = cs.surface,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(list.vector(), null, Modifier.size(24.dp), tint = cs.primary)
                        Text(list.name, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold, color = cs.primary)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    IconButton(onClick = onScan) { Icon(Icons.Filled.DocumentScanner, "Leggi scontrino") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
                        ListActions(store, list, menu, onGone = onBack, extra = {
                            DropdownMenuItem(text = { Text("Nuova categoria") }, leadingIcon = { Icon(Icons.Filled.Category, null) },
                                onClick = { menu = false; naming = true })
                            DropdownMenuItem(text = { Text("Togli tutte le spunte") }, leadingIcon = { Icon(Icons.Filled.RemoveDone, null) },
                                enabled = list.items.any { i -> i.have || i.subs.any { it.have } },
                                onClick = {
                                    menu = false
                                    val old = list.items
                                    store.update(list.id) { l -> l.copy(items = l.items.map { it.checked(false) }) }
                                    undo("Spunte tolte") {
                                        // rimette solo le spunte, senza toccare le altre modifiche
                                        store.update(list.id) { l -> l.copy(items = l.items.map { i -> old.find { it.id == i.id }?.let { o -> i.copy(have = o.have, subs = o.subs) } ?: i }) }
                                    }
                                })
                            HorizontalDivider(color = cs.outlineVariant)
                        }) { menu = false }
                    }
                })
        },
        bottomBar = {
            Surface(color = cs.surfaceContainer) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(vertical = 10.dp)) {
                    val names = (categories + category).filter { it.isNotEmpty() }.distinct()
                    if (names.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(category.isEmpty(), { category = "" }, { Text("Senza categoria") })
                        names.forEach { c -> FilterChip(category == c, { category = c }, { Text(c) }) }
                    }
                    OutlinedTextField(
                        value = text,
                        // incollando più righe si apre l'anteprima dell'elenco
                        onValueChange = { if ('\n' in it) { pasting = it; text = "" } else text = it },
                        leadingIcon = {
                            IconButton(onClick = { pasting = clipboard.getText()?.text.orEmpty() }) { Icon(Icons.Filled.ContentPaste, "Incolla un elenco") }
                        },
                        placeholder = { Text(if (category.isEmpty()) "Aggiungi una voce" else "Aggiungi in $category", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        keyboardOptions = sentences,
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        trailingIcon = {
                            FilledIconButton(onClick = { add() }, enabled = text.isNotBlank(), modifier = Modifier.padding(end = 4.dp)) { Icon(Icons.Filled.Add, "Aggiungi") }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                    )
                }
            }
        }
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad), state = scroll,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "riepilogo") {
                Summary(list, filter, onFilter = { filter = it }) { sort -> store.update(list.id, touch = false) { it.copy(sort = sort) } }
            }
            if (lines.isEmpty()) item(key = "vuota") {
                Empty(if (filter == Filter.MISSING && list.items.isNotEmpty()) Icons.Filled.DoneAll else list.vector(), when {
                    list.items.isEmpty() -> "Scrivi qui sotto la prima voce."
                    filter == Filter.MISSING -> "Hai già tutto!"
                    else -> "Non hai ancora spuntato niente."
                }, Modifier.animateItem())
            }
            items(lines, key = { it.key }, contentType = { it.item == null }) { line ->
                val item = line.item
                if (item == null) Row(Modifier.animateItem().fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 2.dp)) {
                    val group = list.items.filter { it.category == line.category }
                    Text(line.category.ifEmpty { "Senza categoria" }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${group.count { it.have }} su ${group.size}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                } else ReorderableItem(reorder, key = item.id) { dragging ->
                    val handle = if (movable) Modifier.draggableHandle(onDragStarted = { MLHaptics.press(view) }) else null
                    SwipeRow(item.have, onCheck = { put(item.checked(!item.have)) }, onDelete = { delete(item) }) {
                        ItemRow(store, item, dragging, focused = item.id == flash, handle = handle, onChange = ::put, onClick = { editingId = item.id })
                    }
                }
            }
        }
    }

    pasting?.let { start ->
        PasteDialog(start, onDismiss = { pasting = null }) { new ->
            store.addItems(list.id, new.map { if (it.category.isEmpty()) it.copy(category = category) else it })
            pasting = null
        }
    }
    list.items.find { it.id == editingId }?.let { item ->
        ItemEditor(store, item, categories.filter { it.isNotEmpty() },
            onDismiss = { editingId = null },
            onSave = { put(it); editingId = null },
            onDelete = { delete(item); editingId = null })
    }
    if (naming) NameDialog("Nuova categoria", "", onDismiss = { naming = false }) {
        category = it
        naming = false
    }
}

/** Riepilogo in cima: quante ne hai, quanto manca, filtri e ordine. */
@Composable
private fun Summary(list: NoteList, filter: Filter, onFilter: (Filter) -> Unit, onSort: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var sorting by remember { mutableStateOf(false) }
    val total = list.items.size
    Column(Modifier.padding(top = 4.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.primaryContainer).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                AnimatedContent(list.owned, label = "contatore", transitionSpec = {
                    val way = if (targetState > initialState) 1 else -1
                    (slideInVertically { way * it } + fadeIn()) togetherWith (slideOutVertically { -way * it } + fadeOut())
                }) { Text("$it", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer) }
                Text(if (total > 0 && list.owned == total) " su $total · hai tutto!" else " su $total", Modifier.weight(1f).padding(bottom = 4.dp),
                    style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                if (list.missingCents > 0) Text("mancano ${euro(list.missingCents)}", Modifier.padding(bottom = 5.dp),
                    style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer)
            }
            ProgressLine(list.owned, total, cs.primary, height = 10.dp)
            list.reminder?.let { Tag(dateText(it.next), Icons.Filled.Notifications) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == Filter.ALL, { onFilter(Filter.ALL) }, { Text("Tutte $total") })
                FilterChip(filter == Filter.MISSING, { onFilter(Filter.MISSING) }, { Text("Mancanti ${total - list.owned}") })
                FilterChip(filter == Filter.HAVE, { onFilter(Filter.HAVE) }, { Text("Ce l’ho ${list.owned}") })
            }
            Box {
                IconButton(onClick = { sorting = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, "Ordina", tint = if (list.sort == "manual") cs.onSurfaceVariant else cs.primary)
                }
                DropdownMenu(sorting, { sorting = false }) {
                    SORTS.forEach { (key, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { sorting = false; onSort(key) },
                            leadingIcon = { RadioButton(list.sort == key, null) })
                    }
                }
            }
        }
    }
}
