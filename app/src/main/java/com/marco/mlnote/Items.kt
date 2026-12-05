@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun ItemRow(store: Store, item: Item, onCheck: (Boolean) -> Unit, onClick: () -> Unit) {
    var zoom by remember { mutableStateOf(false) }
    val details = listOfNotNull(
        if (item.qty > 1) "×${item.qty}" else null,
        item.cents?.let { euro(it) },
        item.note.ifBlank { null }
    ).joinToString(" · ")
    val photo = item.photo?.let { File(store.photos, it) }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Checkbox(item.have, onCheck) },
        headlineContent = {
            Text(
                item.name,
                textDecoration = if (item.have) TextDecoration.LineThrough else null,
                color = if (item.have) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = if (details.isEmpty()) null else ({ Text(details, maxLines = 2, overflow = TextOverflow.Ellipsis) }),
        trailingContent = photo?.let { f ->
            {
                rememberPhoto(f, 160)?.let {
                    Image(it, "Foto", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).clickable { zoom = true })
                }
            }
        }
    )
    if (zoom && photo != null) Dialog(onDismissRequest = { zoom = false }) {
        rememberPhoto(photo, 1200)?.let {
            Image(it, "Foto", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { zoom = false })
        }
    }
}

@Composable
fun ItemEditor(store: Store, item: Item, onDismiss: () -> Unit, onSave: (Item) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
    var qty by rememberSaveable(item.id) { mutableIntStateOf(item.qty) }
    var price by rememberSaveable(item.id) { mutableStateOf(centsText(item.cents)) }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }
    var photo by rememberSaveable(item.id) { mutableStateOf(item.photo) }
    var deleting by rememberSaveable { mutableStateOf(false) }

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
                TextButton(onClick = { deleting = true }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { cancel() }) { Text("Annulla") }
                Button(enabled = name.isNotBlank() && priceOk, onClick = {
                    onSave(item.copy(name = name.trim(), qty = qty, cents = parseCents(price), note = note.trim(), photo = photo))
                }) { Text("Salva") }
            }
        }
    }
    if (deleting) Confirm("Eliminare “${item.name}”?", onDismiss = { deleting = false }) {
        deleting = false
        setPhoto(item.photo)
        onDelete()
    }
}
