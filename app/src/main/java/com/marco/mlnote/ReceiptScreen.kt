@file:OptIn(ExperimentalMaterial3Api::class)

package com.marco.mlnote

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.atan2
import kotlin.math.hypot

/** Legge il testo della foto, tutto sul telefono. [done] riceve null se la foto non si apre. */
private fun readReceipt(ctx: Context, uri: Uri, done: (List<Bought>?) -> Unit) {
    val image = try {
        InputImage.fromFilePath(ctx, uri)
    } catch (e: Exception) {
        return done(null)
    }
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    reader.process(image)
        .addOnSuccessListener { text ->
            val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                val p = line.cornerPoints ?: return@mapNotNull null
                Piece(
                    line.text,
                    p.map { it.x }.average().toFloat(),
                    p.map { it.y }.average().toFloat(),
                    hypot((p[3].x - p[0].x).toFloat(), (p[3].y - p[0].y).toFloat()),
                    atan2((p[1].y - p[0].y).toFloat(), (p[1].x - p[0].x).toFloat())
                )
            }
            done(parseReceipt(receiptRows(pieces)))
        }
        .addOnFailureListener { done(null) }
        .addOnCompleteListener { reader.close() }
}

/** Riga dell'anteprima, correggibile prima di aggiungerla. */
private data class Draft(val use: Boolean, val name: String, val qty: String, val price: String, val note: String)

private val draftsSaver = listSaver<List<Draft>, String>(
    save = { list -> list.flatMap { listOf(it.use.toString(), it.name, it.qty, it.price, it.note) } },
    restore = { saved -> saved.chunked(5).map { Draft(it[0].toBoolean(), it[1], it[2], it[3], it[4]) } }
)

@Composable
fun ReceiptScreen(store: Store, startId: String?, onBack: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    var drafts by rememberSaveable(stateSaver = draftsSaver) { mutableStateOf(emptyList<Draft>()) }
    var reading by remember { mutableStateOf(false) }
    // null = lista nuova
    var target by rememberSaveable { mutableStateOf(startId) }
    var newName by rememberSaveable {
        mutableStateOf("Scontrino ${LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM"))}")
    }
    var menu by remember { mutableStateOf(false) }

    fun read(uri: Uri) {
        reading = true
        readReceipt(ctx.applicationContext, uri) { found ->
            reading = false
            when {
                found == null -> toast(ctx, "Non riesco a leggere la foto")
                found.isEmpty() -> toast(ctx, "Nessun prezzo trovato: riprova con lo scontrino ben disteso e illuminato")
                // più foto di uno scontrino lungo si sommano
                else -> drafts = drafts + found.map { Draft(true, it.name, "${it.qty}", centsText(it.cents), it.note) }
            }
        }
    }

    val shot = remember { File(ctx.cacheDir, "camera/scontrino.jpg").apply { parentFile?.mkdirs() } }
    val shotUri = remember { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", shot) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) read(shotUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) read(uri) }

    val chosen = drafts.filter { it.use && it.name.isNotBlank() }
    val valid = chosen.isNotEmpty() && chosen.all { it.price.isBlank() || parseCents(it.price) != null }
    val lists = store.lists.filter { it.active && !it.isNote || it.id == startId }
    val existing = lists.find { it.id == target }

    fun confirm() {
        val items = chosen.map {
            Item(name = it.name.trim(), qty = (it.qty.toIntOrNull() ?: 1).coerceIn(1, 9999), cents = parseCents(it.price), note = it.note)
        }
        val id = existing?.id ?: store.addList(newName.trim().ifEmpty { "Scontrino" })
        store.addItems(id, items)
        onDone(id)
    }

    val cs = MaterialTheme.colorScheme
    Scaffold(
        containerColor = cs.surface,
        topBar = {
            TopAppBar(
                title = { Text("Leggi scontrino") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } })
        },
        bottomBar = {
            if (drafts.isNotEmpty()) Surface(color = cs.surfaceContainer) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
                    Box {
                        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("In: ${existing?.name ?: "lista nuova"}", maxLines = 1)
                            Icon(Icons.Filled.ArrowDropDown, null)
                        }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text("Lista nuova") }, onClick = { target = null; menu = false })
                            lists.forEach { l ->
                                DropdownMenuItem(text = { Text(l.title) }, onClick = { target = l.id; menu = false })
                            }
                        }
                    }
                    if (existing == null) OutlinedTextField(newName, { newName = it }, label = { Text("Nome della lista") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { confirm() }, enabled = valid, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        val total = chosen.sumOf { (parseCents(it.price) ?: 0) * (it.qty.toIntOrNull() ?: 1) }
                        Text("Aggiungi ${chosen.size} · ${euro(total)}")
                    }
                }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !reading, onClick = {
                    try { camera.launch(shotUri) } catch (e: Exception) { toast(ctx, "Nessuna fotocamera disponibile") }
                }) { Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Scatta") }
                OutlinedButton(enabled = !reading, onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text("Galleria") }
            }
            if (reading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            if (drafts.isEmpty()) Empty(Icons.Filled.DocumentScanner,
                "Fotografa lo scontrino disteso, dritto e ben illuminato.\nPoi controlla le voci prima di aggiungerle.")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(drafts) { index, d ->
                    fun change(new: Draft) {
                        drafts = drafts.mapIndexed { i, old -> if (i == index) new else old }
                    }
                    Row(Modifier.paperCard(cs.surfaceContainer, cs.outlineVariant).padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(d.use, { change(d.copy(use = it)) })
                        Column(Modifier.weight(1f)) {
                            OutlinedTextField(d.name, { change(d.copy(name = it)) }, label = { Text("Nome") },
                                singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(d.qty, { change(d.copy(qty = it.filter(Char::isDigit).take(4))) },
                                    label = { Text("Quantità") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f))
                                OutlinedTextField(d.price, { change(d.copy(price = it)) }, label = { Text("Prezzo €") },
                                    singleLine = true, isError = d.price.isNotBlank() && parseCents(d.price) == null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
