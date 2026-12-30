package com.marco.mlnote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

fun newId(): String = UUID.randomUUID().toString()

data class Sub(val id: String = newId(), val name: String, val have: Boolean = false)

data class Item(
    val id: String = newId(),
    val name: String,
    val have: Boolean = false,
    val qty: Int = 1,
    /** Prezzo di un pezzo in centesimi, null se non indicato. */
    val cents: Long? = null,
    val note: String = "",
    val photo: String? = null,
    val subs: List<Sub> = emptyList(),
    /** Reparto dentro la lista ("Frutta"), vuoto se non indicato. */
    val category: String = ""
) {
    /** Con le sotto-voci la spunta è automatica: c'è solo se le hai tutte. */
    fun synced() = if (subs.isEmpty()) this else copy(have = subs.all { it.have })

    /** Spunta (o toglie) la voce e tutte le sue sotto-voci. */
    fun checked(value: Boolean) = copy(have = value, subs = subs.map { it.copy(have = value) })

    fun checkSub(id: String, value: Boolean) =
        copy(subs = subs.map { if (it.id == id) it.copy(have = value) else it }).synced()
}

enum class Filter { ALL, MISSING, HAVE }

/** Ordinamenti di una lista; "manual" è quello in cui si trascinano le voci. */
val SORTS = listOf("manual" to "Come le ho messe", "missing" to "Prima le mancanti", "name" to "Per nome", "price" to "Per prezzo")

/** Una lista con le spunte oppure, se [isNote], una nota di testo libero ([body]). */
data class NoteList(
    val id: String = newId(),
    val name: String,
    val items: List<Item> = emptyList(),
    val isNote: Boolean = false,
    val body: String = "",
    val color: String = "",
    val icon: String = "",
    val pinned: Boolean = false,
    val archived: Boolean = false,
    /** Quando è finita nel cestino, null se non c'è. */
    val trashedAt: Long? = null,
    val reminder: Reminder? = null,
    val sort: String = "manual",
    /** Ultima modifica; 0 per le liste create prima che venisse salvata. */
    val edited: Long = 0
) {
    val owned get() = items.count { it.have }
    val missingCents get() = items.filter { !it.have }.sumOf { (it.cents ?: 0) * it.qty }
    /** Visibile nella schermata principale. */
    val active get() = trashedAt == null && !archived
    val categories get() = items.map { it.category }.distinct()
    val title get() = name.ifBlank { body.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "Senza titolo" }
    /** Testo della nota da mostrare sotto [title]: senza nome, la prima riga è già nel titolo. */
    val text get() = (if (name.isBlank()) body.trim().substringAfter('\n', "") else body).trim()

    /** Voci raccolte per categoria, nell'ordine in cui compaiono le categorie. */
    fun grouped(): List<Item> = items.groupBy { it.category }.values.flatten()

    /** Voci da mostrare, già raggruppate, filtrate e ordinate dentro ogni categoria. */
    fun shown(filter: Filter): List<Item> = items.groupBy { it.category }.values.flatMap { group ->
        val kept = group.filter { filter == Filter.ALL || it.have == (filter == Filter.HAVE) }
        when (sort) {
            "missing" -> kept.sortedBy { it.have }
            "name" -> kept.sortedBy { it.name.lowercase() }
            "price" -> kept.sortedByDescending { (it.cents ?: -1) * it.qty }
            else -> kept
        }
    }

    /** Sposta una voce al posto di un'altra; se cambia gruppo ne prende la categoria. */
    fun moved(fromId: Any, toId: Any): NoteList {
        val all = grouped().toMutableList()
        val from = all.indexOfFirst { it.id == fromId }
        val to = all.indexOfFirst { it.id == toId }
        if (from < 0 || to < 0) return this
        val category = all[to].category
        all.add(to, all.removeAt(from).copy(category = category))
        return copy(items = all)
    }
}

/** Risultato della ricerca: [item] è null se ha trovato il nome della lista o la nota. */
data class Hit(val list: NoteList, val item: Item? = null)

fun search(lists: List<NoteList>, query: String): List<Hit> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    fun String.has() = contains(q, ignoreCase = true)
    return lists.filter { it.trashedAt == null }.flatMap { l ->
        val own = if (l.name.has() || l.body.has()) listOf(Hit(l)) else emptyList()
        own + l.items.filter { i -> i.name.has() || i.note.has() || i.category.has() || i.subs.any { it.name.has() } }.map { Hit(l, it) }
    }
}

fun euro(cents: Long): String =
    NumberFormat.getCurrencyInstance(Locale.ITALY).format(BigDecimal.valueOf(cents, 2))

/** "12,50" oppure "12.50" -> 1250; null se vuoto o non valido. */
fun parseCents(text: String): Long? {
    val v = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
    if (v.signum() < 0 || v > BigDecimal(10_000_000)) return null
    return v.setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong()
}

fun centsText(cents: Long?): String =
    cents?.let { BigDecimal.valueOf(it, 2).toPlainString().replace('.', ',') } ?: ""

private val bullet = Regex("""^(?:[-*•·–]\s+|\d{1,3}[.)]\s+)""")
private val mark = Regex("""^(✅|☑️|☑|✔️|✔|\[[xX]]|⬜|☐|\[ ?])\s*""")

/**
 * Testo incollato -> voci: una per riga; se la riga è una sola, divide su ";" o ", ".
 * Toglie punti elenco e numeri; le righe già spuntate (✅, [x]) restano spuntate.
 * Una riga che finisce con ":" è la categoria delle voci che seguono.
 */
fun parseItems(text: String): List<Item> {
    var parts = text.lines().filter { it.isNotBlank() }
    if (parts.size == 1) parts = parts[0].split(Regex(""";|,\s+"""))
    var category = ""
    return parts.mapNotNull { raw ->
        var line = raw.trim().replaceFirst(bullet, "")
        val found = mark.find(line)?.groupValues?.get(1)
        if (found != null) line = line.replaceFirst(mark, "")
        line = line.trim()
        val have = found != null && found !in listOf("⬜", "☐", "[]", "[ ]")
        if (found == null && parts.size > 1 && line.length > 1 && line.endsWith(":")) {
            category = line.dropLast(1).trim()
            return@mapNotNull null
        }
        if (line.isEmpty()) null else Item(name = line, have = have, category = category)
    }
}

fun shareText(list: NoteList): String = buildString {
    if (list.isNote) {
        if (list.name.isNotBlank()) appendLine(list.name).appendLine()
        append(list.body)
        return@buildString
    }
    appendLine("${list.name} (${list.owned} su ${list.items.size})")
    var category = ""
    // le voci senza categoria vanno per prime, così non finiscono sotto quella di un'altra
    list.grouped().sortedBy { it.category.isNotEmpty() }.forEach {
        if (it.category != category) {
            category = it.category
            appendLine("$category:")
        }
        append(if (it.have) "✅ " else "⬜ ")
        append(it.name)
        if (it.qty > 1) append(" ×${it.qty}")
        it.cents?.let { c -> append(" – ${euro(c)}") }
        if (it.note.isNotBlank()) append(" (${it.note})")
        appendLine()
        it.subs.forEach { s -> appendLine("    ${if (s.have) "✅" else "⬜"} ${s.name}") }
    }
    if (list.missingCents > 0) appendLine("Da prendere: ${euro(list.missingCents)}")
}

internal fun toJson(lists: List<NoteList>): String = JSONObject().put("version", 1).put("lists", JSONArray().apply {
    lists.forEach { l ->
        put(JSONObject().put("id", l.id).put("name", l.name)
            .put("isNote", l.isNote).put("body", l.body).put("color", l.color).put("icon", l.icon)
            .put("pinned", l.pinned).put("archived", l.archived).put("trashedAt", l.trashedAt)
            .put("sort", l.sort).put("edited", l.edited)
            .put("reminder", l.reminder?.let { JSONObject().put("first", it.first).put("repeat", it.repeat).put("next", it.next) })
            .put("items", JSONArray().apply {
            l.items.forEach { i ->
                put(
                    JSONObject().put("id", i.id).put("name", i.name).put("have", i.have).put("qty", i.qty)
                        .put("cents", i.cents).put("note", i.note).put("photo", i.photo).put("category", i.category)
                        .put("subs", JSONArray().apply {
                            i.subs.forEach { s -> put(JSONObject().put("id", s.id).put("name", s.name).put("have", s.have)) }
                        })
                )
            }
        }))
    }
}).toString()

internal fun fromJson(text: String): List<NoteList> {
    val arr = JSONObject(text).getJSONArray("lists")
    return List(arr.length()) { a ->
        val l = arr.getJSONObject(a)
        val items = l.getJSONArray("items")
        NoteList(
            id = l.getString("id"),
            name = l.getString("name"),
            isNote = l.optBoolean("isNote"),
            body = l.optString("body"),
            color = l.optString("color"),
            icon = l.optString("icon"),
            pinned = l.optBoolean("pinned"),
            archived = l.optBoolean("archived"),
            trashedAt = if (l.has("trashedAt")) l.getLong("trashedAt") else null,
            reminder = l.optJSONObject("reminder")?.let { Reminder(it.getLong("first"), it.optString("repeat", "no"), it.getLong("next")) },
            sort = l.optString("sort", "manual"),
            edited = l.optLong("edited"),
            items = List(items.length()) { b ->
            val i = items.getJSONObject(b)
            Item(
                id = i.getString("id"),
                name = i.getString("name"),
                have = i.optBoolean("have"),
                qty = i.optInt("qty", 1),
                cents = if (i.has("cents")) i.getLong("cents") else null,
                note = i.optString("note"),
                // solo nomi di file semplici: un backup non può puntare fuori dalla cartella foto
                photo = if (i.has("photo")) File(i.getString("photo")).name else null,
                subs = i.optJSONArray("subs")?.let { s ->
                    List(s.length()) { c ->
                        val o = s.getJSONObject(c)
                        Sub(o.getString("id"), o.getString("name"), o.optBoolean("have"))
                    }
                }.orEmpty(),
                category = i.optString("category")
            )
        })
    }
}

class Store private constructor(val ctx: Context) {
    private val file = AtomicFile(File(ctx.filesDir, "liste.json"))
    val photos = File(ctx.filesDir, "photos").apply { mkdirs() }

    var lists by mutableStateOf(load())
        private set

    init {
        if (file.baseFile.exists() && lists.isNotEmpty()) cleanup()
        Reminders.schedule(ctx, lists)
    }

    /** All'avvio: svuota il cestino dopo 30 giorni e toglie le foto che nessuna voce usa più. */
    private fun cleanup() {
        val now = System.currentTimeMillis()
        val kept = lists.filter { it.trashedAt == null || now - it.trashedAt < TRASH_DAYS * DAY }
        if (kept.size != lists.size) save(kept)
        // con un file rovinato messo da parte, le sue foto servono ancora
        if (ctx.filesDir.list().orEmpty().any { it.startsWith("liste-rovinate") }) return
        val used = lists.flatMap { it.items }.mapNotNull { it.photo }.toSet()
        // un giorno di margine: potrebbe esserci una voce ancora aperta e non salvata
        photos.listFiles()?.filter { it.name !in used && now - it.lastModified() > DAY }?.forEach { it.delete() }
    }

    private fun load(): List<NoteList> {
        if (!file.baseFile.exists()) return emptyList()
        return try {
            fromJson(file.readFully().decodeToString())
        } catch (e: Exception) {
            // file rovinato: lo mettiamo da parte invece di sovrascriverlo
            file.baseFile.copyTo(File(ctx.filesDir, "liste-rovinate-${System.currentTimeMillis()}.json"))
            emptyList()
        }
    }

    private fun save(new: List<NoteList>) {
        lists = new
        val out = file.startWrite()
        try {
            out.write(toJson(new).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
        }
        Reminders.schedule(ctx, new)
        NoteWidget.refresh(ctx)
    }

    fun find(id: String?) = lists.find { it.id == id }

    fun addList(name: String) = addList(NoteList(name = name))

    fun addList(list: NoteList): String {
        save(lists + list.copy(edited = System.currentTimeMillis()))
        return list.id
    }

    /** [touch] false per i cambi che non riguardano il contenuto (fissa, colore, archivio...). */
    fun update(id: String, touch: Boolean = true, change: (NoteList) -> NoteList) {
        val old = find(id) ?: return
        val new = change(old)
        if (new == old) return
        val done = if (touch) new.copy(edited = System.currentTimeMillis()) else new
        save(lists.map { if (it.id == id) done else it })
    }

    fun trash(id: String) = update(id, touch = false) { it.copy(trashedAt = System.currentTimeMillis()) }

    /** Riporta fuori dal cestino; un promemoria scaduto nel frattempo non suona. */
    fun untrash(id: String) = update(id, touch = false) { it.copy(trashedAt = null, reminder = it.reminder?.after(System.currentTimeMillis())) }

    fun deleteForever(ids: Set<String>) {
        val gone = lists.filter { it.id in ids }
        save(lists - gone.toSet())
        gone.flatMap { it.items }.forEach { deletePhoto(it.photo) }
    }

    fun putItem(listId: String, item: Item) {
        val old = lists.find { it.id == listId }?.items?.find { it.id == item.id }
        update(listId) { l ->
            l.copy(items = if (old == null) l.items + item else l.items.map { if (it.id == item.id) item else it })
        }
        if (old?.photo != item.photo) deletePhoto(old?.photo)
    }

    fun addItems(listId: String, items: List<Item>) = update(listId) { it.copy(items = it.items + items) }

    fun moveItem(listId: String, fromId: Any, toId: Any) = update(listId) { it.moved(fromId, toId) }

    /** Toglie la voce. La foto resta finché si può annullare: la elimina [cleanup]. */
    fun deleteItem(listId: String, item: Item) = update(listId) { l -> l.copy(items = l.items.filter { it.id != item.id }) }

    /** Annulla l'eliminazione rimettendo la voce dov'era. */
    fun restoreItem(listId: String, item: Item, index: Int) = update(listId) { l ->
        if (l.items.any { it.id == item.id }) l
        else l.copy(items = l.items.toMutableList().apply { add(index.coerceIn(0, size), item) })
    }

    fun deletePhoto(name: String?) {
        if (name != null) File(photos, name).delete()
    }

    /** Copia la foto nell'app, ridotta e raddrizzata. Ritorna il nome del file. */
    fun importPhoto(uri: Uri): String? = try {
        fun open() = ctx.contentResolver.openInputStream(uri)!!
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2000) sample *= 2
        val bmp = open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
        val degrees = open().use { ExifInterface(it).rotationDegrees }
        val upright = if (degrees == 0) bmp else
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        val name = "${newId()}.jpg"
        File(photos, name).outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        name
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    /** Backup: un file zip con le liste e le foto. */
    fun export(uri: Uri): Boolean = try {
        ZipOutputStream(ctx.contentResolver.openOutputStream(uri, "wt")!!).use { zip ->
            zip.putNextEntry(ZipEntry("liste.json"))
            zip.write(toJson(lists).toByteArray())
            lists.flatMap { it.items }.mapNotNull { it.photo }.distinct().map { File(photos, it) }.filter { it.exists() }
                .forEach { f ->
                    zip.putNextEntry(ZipEntry("photos/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                }
        }
        true
    } catch (e: Exception) {
        false
    }

    /** Ripristino: aggiunge le liste del backup; quelle con lo stesso id vengono sostituite. */
    fun restore(uri: Uri): Boolean {
        val tmp = File(ctx.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        return try {
            var json: String? = null
            ZipInputStream(ctx.contentResolver.openInputStream(uri)!!).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == "liste.json") json = zip.readBytes().decodeToString()
                    else if (e.name.startsWith("photos/")) {
                        val name = File(e.name).name
                        if (name.endsWith(".jpg")) File(tmp, name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            val now = System.currentTimeMillis()
            // i promemoria già passati nel backup non devono suonare tutti insieme
            val incoming = fromJson(json!!).map { it.copy(reminder = it.reminder?.after(now)) }
            tmp.listFiles()?.forEach { it.copyTo(File(photos, it.name), overwrite = true) }
            val ids = incoming.map { it.id }.toSet()
            save(lists.filter { it.id !in ids } + incoming)
            true
        } catch (e: Exception) {
            false
        } finally {
            tmp.deleteRecursively()
        }
    }

    companion object {
        const val TRASH_DAYS = 30L
        private const val DAY = 24 * 60 * 60 * 1000L
        @Volatile private var instance: Store? = null
        // il testo del widget viene chiesto da un altro thread
        fun get(ctx: Context) = instance ?: synchronized(this) { instance ?: Store(ctx.applicationContext).also { instance = it } }
    }
}
