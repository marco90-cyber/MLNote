@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.marco.mlnote

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLHaptics
import com.marco.mltheme.MLThemeSettings

/** Quello che si è scelto nella schermata principale: resta quando si apre una lista e si torna. */
class HomeState(notes: Boolean = false, query: String = "", bell: Boolean = false, pinned: Boolean = false) {
    var notes by mutableStateOf(notes)
    var query by mutableStateOf(query)
    var bell by mutableStateOf(bell)
    var pinned by mutableStateOf(pinned)

    companion object {
        val Saver = listSaver<HomeState, Any>(
            save = { listOf(it.notes, it.query, it.bell, it.pinned) },
            restore = { HomeState(it[0] as Boolean, it[1] as String, it[2] as Boolean, it[3] as Boolean) })
    }
}

@Composable
fun HomeScreen(store: Store, state: HomeState, scroll: LazyStaggeredGridState, onOpen: (String, String?) -> Unit, onPage: (String) -> Unit) {
    val looks = Looks.get(LocalContext.current)
    val cs = MaterialTheme.colorScheme
    var adding by remember { mutableStateOf(false) }
    val active = store.lists.filter { it.active }
    val shown = active.filter { it.isNote == state.notes && (!state.bell || it.reminder != null) && (!state.pinned || it.pinned) }
        .sortedByDescending { it.pinned }
    val hits = remember(store.lists, state.query) { search(store.lists, state.query) }

    fun new() {
        if (state.notes) onOpen(store.addList(NoteList(name = "", isNote = true)), null) else adding = true
    }

    Scaffold(
        containerColor = cs.surface,
        floatingActionButton = {
            FloatingActionButton(onClick = { new() }, shape = CircleShape, containerColor = cs.primary, contentColor = cs.onPrimary) {
                Icon(Icons.Filled.Add, if (state.notes) "Nuova nota" else "Nuova lista")
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            Header(if (state.notes) "Note" else "Liste", onPage)
            Tabs(state.notes, active.count { !it.isNote }, active.count { it.isNote }) { state.notes = it }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).height(48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField(state.query, Modifier.weight(1f)) { state.query = it }
                Row(Modifier.fillMaxHeight().paperCard(cs.surfaceContainer, cs.outlineVariant, 24.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PillButton(if (state.bell) Icons.Filled.Notifications else Icons.Outlined.Notifications, "Solo con promemoria", state.bell) { state.bell = !state.bell }
                    PillButton(if (state.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Solo fissate", state.pinned) { state.pinned = !state.pinned }
                    PillButton(if (looks.grid) Icons.Filled.ViewAgenda else Icons.Filled.GridView,
                        if (looks.grid) "Vedi a schede larghe" else "Vedi a griglia", false) { looks.grid = !looks.grid }
                }
            }
            val bottom = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = pad.calculateBottomPadding() + 96.dp)
            when {
                state.query.isNotBlank() -> Hits(hits, bottom, onOpen)
                shown.isEmpty() -> Empty(
                    if (state.notes) Icons.Filled.Description else Icons.Filled.Checklist,
                    when {
                        state.bell && state.pinned -> "Niente di fissato con un promemoria."
                        state.bell -> "Nessun promemoria."
                        state.pinned -> "Niente di fissato."
                        state.notes -> "Nessuna nota.\nTocca + per scriverne una."
                        else -> "Nessuna lista.\nTocca + per crearne una."
                    })
                else -> LazyVerticalStaggeredGrid(
                    if (looks.grid) StaggeredGridCells.Adaptive(160.dp) else StaggeredGridCells.Adaptive(340.dp),
                    Modifier.fillMaxSize(), state = scroll, contentPadding = bottom,
                    verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(shown, key = { it.id }) { l ->
                        ListCard(store, l, Modifier.animateItem()) { onOpen(l.id, null) }
                    }
                }
            }
        }
    }
    if (adding) StyleDialog("Nuova lista", NoteList(name = ""), onDismiss = { adding = false }) {
        adding = false
        onOpen(store.addList(it), null)
    }
}

@Composable
private fun Header(title: String, onPage: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val theme = MLThemeSettings.get(LocalContext.current)
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("MLNote", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = cs.primary)
        }
        Row(Modifier.height(40.dp).paperCard(cs.surfaceContainer, cs.outlineVariant, 20.dp)) {
            listOf(Triple("light", Icons.Filled.LightMode, "Tema chiaro"), Triple("dark", Icons.Filled.DarkMode, "Tema scuro"),
                Triple("auto", Icons.Filled.Contrast, "Tema automatico")).forEach { (key, icon, label) ->
                val on = theme.theme == key
                Box(
                    Modifier.fillMaxHeight().width(40.dp).background(if (on) cs.primary else Color.Transparent)
                        .selectable(on, role = Role.RadioButton) { theme.theme = key },
                    contentAlignment = Alignment.Center
                ) { Icon(icon, label, Modifier.size(18.dp), tint = if (on) cs.onPrimary else cs.onSurfaceVariant) }
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
            DropdownMenu(menu, { menu = false }) {
                listOf(Triple("scan", Icons.Filled.DocumentScanner, "Leggi scontrino"), Triple("archive", Icons.Filled.Archive, "Archivio"),
                    Triple("trash", Icons.Filled.Delete, "Cestino"), Triple("settings", Icons.Filled.Settings, "Impostazioni")).forEach { (key, icon, label) ->
                    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; onPage(key) })
                }
            }
        }
    }
}

@Composable
private fun Tabs(notes: Boolean, lists: Int, texts: Int, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh).padding(4.dp)) {
        listOf(Triple(false, Icons.Filled.Checklist, "Liste" to lists), Triple(true, Icons.Filled.Edit, "Note" to texts)).forEach { (key, icon, label) ->
            val on = notes == key
            val back by animateColorAsState(if (on) (if (isDark()) cs.primaryContainer else cs.surfaceContainer) else Color.Transparent, label = "linguetta")
            val ink = if (on) cs.primary else cs.onSurfaceVariant
            Row(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(back)
                    .selectable(on, role = Role.Tab) { onChange(key) },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint = ink)
                Text(label.first, Modifier.padding(horizontal = 8.dp), color = ink, fontWeight = FontWeight.SemiBold)
                Tag("${label.second}")
            }
        }
    }
}

@Composable
private fun SearchField(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    BasicTextField(value, onChange, modifier, singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface), cursorBrush = SolidColor(cs.primary),
        decorationBox = { field ->
            Row(Modifier.fillMaxSize().paperCard(cs.surfaceContainer, cs.outlineVariant, 24.dp).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = cs.primary)
                Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    if (value.isEmpty()) Text("Cerca", color = cs.onSurfaceVariant)
                    field()
                }
                if (value.isNotEmpty()) IconButton(onClick = { onChange(""); focus.clearFocus() }) { Icon(Icons.Filled.Close, "Cancella ricerca") }
            }
        })
}

@Composable
private fun PillButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) cs.primaryContainer else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(20.dp), tint = cs.primary) }
}

@Composable
fun Empty(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(40.dp), tint = cs.primary)
        }
        Text(text, Modifier.padding(top = 20.dp), textAlign = TextAlign.Center, color = cs.onSurfaceVariant)
    }
}

/** Scheda di una lista o nota, con l'anteprima. Tenendola premuta si aprono le azioni. */
@Composable
fun ListCard(store: Store, l: NoteList, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().paperCard(cardColor(l.color), cardBorder(l.color))
                .combinedClickable(onClick = onClick, onLongClickLabel = "Azioni", onLongClick = { MLHaptics.press(view); menu = true })
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.padding(end = if (l.pinned) 24.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!l.isNote || l.icon.isNotEmpty()) {
                    Icon(l.vector(), null, Modifier.size(20.dp), tint = tintOf(l.color))
                    Spacer(Modifier.width(8.dp))
                }
                Text(l.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = tintOf(l.color), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (l.isNote) {
                // senza titolo, la prima riga è già scritta sopra
                val body = if (l.name.isBlank()) l.body.trim().substringAfter('\n', "") else l.body
                if (body.isNotBlank()) Text(body.trim(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface,
                    maxLines = 6, overflow = TextOverflow.Ellipsis)
            } else Preview(l)
            if (l.edited > 0 || l.reminder != null || l.items.isNotEmpty()) Info(l)
        }
        if (l.pinned) Icon(Icons.Filled.Bookmark, "Fissata", tint = tintOf(l.color),
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp).size(22.dp))
        ListActions(store, l, menu) { menu = false }
    }
}

@Composable
private fun Preview(l: NoteList) {
    val cs = MaterialTheme.colorScheme
    if (l.items.isEmpty()) return Text("Ancora vuota", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
    val top = l.grouped().sortedBy { it.have }.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        top.forEach {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (it.have) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, Modifier.size(16.dp),
                    tint = if (it.have) tintOf(l.color) else cs.outline)
                Text(it.name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (it.have) cs.onSurfaceVariant else cs.onSurface,
                    textDecoration = if (it.have) TextDecoration.LineThrough else null)
            }
        }
        val more = l.items.size - top.size
        if (more > 0) Text(if (more == 1) "e un’altra" else "e altre $more", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
    ProgressLine(l.owned, l.items.size, tintOf(l.color))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Info(l: NoteList) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (l.edited > 0) Text(dateText(l.edited), Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        l.reminder?.let { Tag(dateText(it.next), Icons.Filled.Notifications) }
        if (l.items.isNotEmpty()) Tag("${l.owned} su ${l.items.size}", Icons.Filled.Check)
        if (l.missingCents > 0) Tag(euro(l.missingCents))
    }
}

@Composable
private fun Hits(hits: List<Hit>, pad: PaddingValues, onOpen: (String, String?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (hits.isEmpty()) return Empty(Icons.Filled.SearchOff, "Non ho trovato niente.")
    LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = pad,
        verticalItemSpacing = 6.dp, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(hits, key = { it.list.id + (it.item?.id ?: "") }) { (l, item) ->
            Row(
                Modifier.fillMaxWidth().paperCard(cardColor(l.color), cardBorder(l.color)).clickable { onOpen(l.id, item?.id) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(l.vector(), null, Modifier.size(22.dp), tint = tintOf(l.color))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(item?.name ?: l.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val where = if (item == null) (if (l.isNote) "Nota" else "Lista") else listOf(l.title, item.category).filter { it.isNotEmpty() }.joinToString(" · ")
                    Text(if (l.archived) "$where · in archivio" else where, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                if (item != null) Text(if (item.have) "Ce l’hai" else "Manca", style = MaterialTheme.typography.labelMedium,
                    color = if (item.have) cs.tertiary else cs.onSurfaceVariant)
            }
        }
    }
}

/** Archivio e cestino. */
@Composable
fun FolderScreen(store: Store, trash: Boolean, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val lists = store.lists.filter { if (trash) it.trashedAt != null else it.archived && it.trashedAt == null }
        .sortedByDescending { it.trashedAt ?: it.edited }
    var chosen by remember { mutableStateOf<NoteList?>(null) }
    var emptying by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text(if (trash) "Cestino" else "Archivio", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = { if (trash && lists.isNotEmpty()) TextButton(onClick = { emptying = true }) { Text("Svuota") } })
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            if (lists.isEmpty()) Empty(if (trash) Icons.Filled.Delete else Icons.Filled.Archive, if (trash) "Il cestino è vuoto." else "Niente in archivio.")
            else {
                if (trash) Text("Dopo ${Store.TRASH_DAYS} giorni si elimina tutto da solo.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(340.dp), Modifier.fillMaxSize(), verticalItemSpacing = 10.dp,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = pad.calculateBottomPadding() + 16.dp)) {
                    items(lists, key = { it.id }) { l ->
                        ListCard(store, l, Modifier.animateItem()) { if (trash) chosen = l else onOpen(l.id) }
                    }
                }
            }
        }
    }
    chosen?.let { l ->
        AlertDialog(onDismissRequest = { chosen = null }, title = { Text(l.title) }, text = { Text("È nel cestino. Vuoi rimetterla a posto?") },
            confirmButton = { TextButton(onClick = { store.untrash(l.id); chosen = null }) { Text("Ripristina") } },
            dismissButton = {
                TextButton(onClick = { store.deleteForever(setOf(l.id)); chosen = null }) {
                    Text("Elimina per sempre", color = MaterialTheme.colorScheme.error)
                }
            })
    }
    if (emptying) Confirm("Eliminare per sempre tutto quello che c’è nel cestino?", onDismiss = { emptying = false }) {
        emptying = false
        store.deleteForever(lists.map { it.id }.toSet())
    }
}
