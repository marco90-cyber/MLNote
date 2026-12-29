@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import com.marco.mltheme.Motion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val subsSaver = listSaver<List<Sub>, String>(
    save = { list -> list.flatMap { listOf(it.id, it.name, it.have.toString()) } },
    restore = { saved -> saved.chunked(3).map { Sub(it[0], it[1], it[2].toBoolean()) } }
)

@Composable
private fun rememberPhoto(file: File, size: Int): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, file, size) {
        value = withContext(Dispatchers.IO) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, o)
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
    }
    return image
}

/** Numero di avanzamento, animato. */
@Composable
fun ProgressLine(owned: Int, total: Int, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val part by animateFloatAsState(if (total == 0) 0f else owned.toFloat() / total, tween(Motion.ALL_APPS_OPEN, easing = Motion.Emphasized), label = "avanzamento")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(color.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(part).clip(CircleShape).background(color))
    }
}

/** Voce della lista: scheda chiara, che prende il colore del tema quando ce l'hai. [handle] null se ora non si può spostare. */
@Composable
fun ItemRow(store: Store, item: Item, dragging: Boolean, focused: Boolean, handle: Modifier?, onChange: (Item) -> Unit, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var zoom by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    val details = listOfNotNull(
        if (item.subs.isEmpty()) null else "${item.subs.count { it.have }} su ${item.subs.size}",
        if (item.qty > 1) "×${item.qty}" else null,
        item.cents?.let { euro(it) },
        item.note.ifBlank { null }
    ).joinToString(" · ")
    val photo = item.photo?.let { File(store.photos, it) }
    val back by animateColorAsState(if (item.have) cs.primary.copy(alpha = 0.12f).compositeOver(cs.surfaceContainer) else cs.surfaceContainer, label = "fondo voce")
    val edge by animateColorAsState(
        if (dragging || focused) cs.primary else if (item.have) cs.primary.copy(alpha = 0.45f).compositeOver(cs.surfaceContainer) else cs.outlineVariant,
        label = "bordo voce")
    val ink by animateColorAsState(if (item.have) cs.onSurfaceVariant else cs.onSurface, label = "testo voce")
    Column(Modifier.shadow(if (dragging) 8.dp else 0.dp, RoundedCornerShape(16.dp)).paperCard(back, edge)) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(end = if (handle == null) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // trattino = ne hai solo una parte
            val state = when {
                item.have -> ToggleableState.On
                item.subs.any { it.have } -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
            }
            Check(state, item.name) { onChange(item.checked(!item.have)) }
            Column(Modifier.weight(1f).padding(end = 8.dp, top = 4.dp, bottom = 4.dp)) {
                Text(item.name, style = MaterialTheme.typography.bodyLarge, color = ink,
                    textDecoration = if (item.have) TextDecoration.LineThrough else null)
                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            photo?.let { f ->
                rememberPhoto(f, 240)?.let {
                    Image(it, "Foto", contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(vertical = 6.dp).size(64.dp).clip(RoundedCornerShape(12.dp)).clickable { zoom = true })
                }
            }
            if (item.subs.isNotEmpty()) IconButton(onClick = { open = !open }) {
                val turn by animateFloatAsState(if (open) 180f else 0f, label = "freccia")
                Icon(Icons.Filled.ExpandMore, if (open) "Chiudi sottomenu" else "Apri sottomenu", Modifier.rotate(turn), tint = cs.onSurfaceVariant)
            }
            if (handle != null) Box(handle.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DragIndicator, "Trascina per spostare", tint = cs.outline)
            }
        }
        AnimatedVisibility(open && item.subs.isNotEmpty()) {
            Column(Modifier.padding(start = 34.dp, end = 12.dp, bottom = 6.dp)) {
                item.subs.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .toggleable(s.have, role = Role.Checkbox) { onChange(item.checkSub(s.id, it)) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (s.have) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, Modifier.size(20.dp),
                            tint = if (s.have) cs.primary else cs.outline)
                        Text(s.name, Modifier.padding(start = 10.dp),
                            textDecoration = if (s.have) TextDecoration.LineThrough else null,
                            color = if (s.have) cs.onSurfaceVariant else cs.onSurface)
                    }
                }
            }
        }
    }
    if (zoom && photo != null) Dialog(onDismissRequest = { zoom = false }) {
        rememberPhoto(photo, 1200)?.let {
            Image(it, "Foto", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { zoom = false })
        }
    }
}

@Composable
fun ItemEditor(store: Store, item: Item, categories: List<String>, onDismiss: () -> Unit, onSave: (Item) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
    var qty by rememberSaveable(item.id) { mutableIntStateOf(item.qty) }
    var price by rememberSaveable(item.id) { mutableStateOf(centsText(item.cents)) }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }
    var category by rememberSaveable(item.id) { mutableStateOf(item.category) }
    var photo by rememberSaveable(item.id) { mutableStateOf(item.photo) }
    var subs by rememberSaveable(item.id, stateSaver = subsSaver) { mutableStateOf(item.subs) }
    var newSub by rememberSaveable(item.id) { mutableStateOf("") }

    // anche qui si può incollare un elenco: una sotto-voce per riga
    fun withNewSub() = subs + parseItems(newSub).map { Sub(name = it.name, have = it.have) }
    fun addSub() {
        subs = withNewSub()
        newSub = ""
    }

    // le foto scelte ma non salvate vanno cancellate
    fun setPhoto(new: String?) {
        if (photo != item.photo) store.deletePhoto(photo)
        photo = new
    }

    fun import(uri: Uri) {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { store.importPhoto(uri) }
            if (saved != null) setPhoto(saved) else toast(ctx, "Non riesco ad aprire la foto")
        }
    }

    val shot = remember { File(ctx.cacheDir, "camera/scatto.jpg").apply { parentFile?.mkdirs() } }
    val shotUri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", shot) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) import(shotUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) import(uri) }

    val priceOk = price.isBlank() || parseCents(price) != null
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun cancel() {
        setPhoto(item.photo)
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = { cancel() }, sheetState = sheet) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val text = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true,
                keyboardOptions = text, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = { if (qty > 1) qty-- }) { Icon(Icons.Filled.Remove, "Meno") }
                Text("$qty", style = MaterialTheme.typography.titleLarge)
                FilledTonalIconButton(onClick = { if (qty < 9999) qty++ }) { Icon(Icons.Filled.Add, "Più") }
                OutlinedTextField(price, { price = it }, label = { Text("Prezzo al pezzo (€)") }, singleLine = true,
                    isError = !priceOk, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f))
            }
            OutlinedTextField(note, { note = it }, label = { Text("Nota") }, keyboardOptions = text,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(category, { category = it }, label = { Text("Categoria") }, placeholder = { Text("Es. Frutta") }, singleLine = true,
                keyboardOptions = text, modifier = Modifier.fillMaxWidth())
            if (categories.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // toccando quella già scelta si toglie
                categories.forEach { c -> FilterChip(category == c, { category = if (category == c) "" else c }, { Text(c) }) }
            }
            Text("Sottomenu", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            subs.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(s.have, { v -> subs = subs.map { if (it.id == s.id) it.copy(have = v) else it } })
                    Text(s.name, modifier = Modifier.weight(1f))
                    IconButton(onClick = { subs = subs.filter { it.id != s.id } }) {
                        Icon(Icons.Filled.Close, "Togli sotto-voce")
                    }
                }
            }
            OutlinedTextField(newSub, { newSub = it }, label = { Text("Nuova sotto-voce") }, maxLines = 4,
                keyboardOptions = text, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { IconButton(onClick = { addSub() }) { Icon(Icons.Filled.Add, "Aggiungi sotto-voce") } })
            photo?.let { p ->
                rememberPhoto(File(store.photos, p), 600)?.let {
                    Image(it, "Foto", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(20.dp)))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    try { camera.launch(shotUri) } catch (e: Exception) { toast(ctx, "Nessuna fotocamera disponibile") }
                }) { Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Scatta") }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text("Galleria") }
                if (photo != null) IconButton(onClick = { setPhoto(null) }) { Icon(Icons.Filled.HideImage, "Togli foto") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { setPhoto(item.photo); onDelete() }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { cancel() }) { Text("Annulla") }
                Button(enabled = name.isNotBlank() && priceOk, onClick = {
                    onSave(item.copy(name = name.trim(), qty = qty, cents = parseCents(price), note = note.trim(), photo = photo, category = category.trim(),
                        subs = withNewSub()).synced())
                }) { Text("Salva") }
            }
        }
    }
}
