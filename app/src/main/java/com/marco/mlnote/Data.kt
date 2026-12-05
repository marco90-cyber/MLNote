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
    val subs: List<Sub> = emptyList()
) {
    /** Con le sotto-voci la spunta è automatica: c'è solo se le hai tutte. */
    fun synced() = if (subs.isEmpty()) this else copy(have = subs.all { it.have })

    /** Spunta (o toglie) la voce e tutte le sue sotto-voci. */
    fun checked(value: Boolean) = copy(have = value, subs = subs.map { it.copy(have = value) })

    fun checkSub(id: String, value: Boolean) =
        copy(subs = subs.map { if (it.id == id) it.copy(have = value) else it }).synced()
}

data class NoteList(val id: String = newId(), val name: String, val items: List<Item> = emptyList()) {
    val owned get() = items.count { it.have }
    val missingCents get() = items.filter { !it.have }.sumOf { (it.cents ?: 0) * it.qty }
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
 */
fun parseItems(text: String): List<Item> {
    var parts = text.lines().filter { it.isNotBlank() }
    if (parts.size == 1) parts = parts[0].split(Regex(""";|,\s+"""))
    return parts.mapNotNull { raw ->
        var line = raw.trim().replaceFirst(bullet, "")
        val found = mark.find(line)?.groupValues?.get(1)
        if (found != null) line = line.replaceFirst(mark, "")
        line = line.trim()
        val have = found != null && found !in listOf("⬜", "☐", "[]", "[ ]")
        if (line.isEmpty()) null else Item(name = line, have = have)
    }
}

fun shareText(list: NoteList): String = buildString {
    appendLine("${list.name} (${list.owned} su ${list.items.size})")
    list.items.forEach {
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

private fun toJson(lists: List<NoteList>): String = JSONObject().put("version", 1).put("lists", JSONArray().apply {
    lists.forEach { l ->
        put(JSONObject().put("id", l.id).put("name", l.name).put("items", JSONArray().apply {
            l.items.forEach { i ->
                put(
                    JSONObject().put("id", i.id).put("name", i.name).put("have", i.have).put("qty", i.qty)
                        .put("cents", i.cents).put("note", i.note).put("photo", i.photo)
                        .put("subs", JSONArray().apply {
                            i.subs.forEach { s -> put(JSONObject().put("id", s.id).put("name", s.name).put("have", s.have)) }
                        })
                )
            }
        }))
    }
}).toString()

private fun fromJson(text: String): List<NoteList> {
    val arr = JSONObject(text).getJSONArray("lists")
    return List(arr.length()) { a ->
        val l = arr.getJSONObject(a)
        val items = l.getJSONArray("items")
        NoteList(l.getString("id"), l.getString("name"), List(items.length()) { b ->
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
                }.orEmpty()
            )
        })
    }
}

class Store private constructor(private val ctx: Context) {
    private val file = AtomicFile(File(ctx.filesDir, "liste.json"))
    val photos = File(ctx.filesDir, "photos").apply { mkdirs() }

    var lists by mutableStateOf(load())
        private set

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
    }

    fun addList(name: String): String {
        val l = NoteList(name = name)
        save(lists + l)
        return l.id
    }

    fun update(id: String, change: (NoteList) -> NoteList) = save(lists.map { if (it.id == id) change(it) else it })

    fun deleteList(id: String) {
        val gone = lists.find { it.id == id } ?: return
        save(lists.filter { it.id != id })
        gone.items.forEach { deletePhoto(it.photo) }
    }

    fun putItem(listId: String, item: Item) {
        val old = lists.find { it.id == listId }?.items?.find { it.id == item.id }
        update(listId) { l ->
            l.copy(items = if (old == null) l.items + item else l.items.map { if (it.id == item.id) item else it })
        }
        if (old?.photo != item.photo) deletePhoto(old?.photo)
    }

    fun addItems(listId: String, items: List<Item>) = update(listId) { it.copy(items = it.items + items) }

    /** Sposta la voce al posto di un'altra. */
    fun moveItem(listId: String, fromId: Any, toId: Any) = update(listId) { l ->
        val from = l.items.indexOfFirst { it.id == fromId }
        val to = l.items.indexOfFirst { it.id == toId }
        if (from < 0 || to < 0) l else l.copy(items = l.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun deleteItem(listId: String, item: Item) {
        update(listId) { l -> l.copy(items = l.items.filter { it.id != item.id }) }
        deletePhoto(item.photo)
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
            val incoming = fromJson(json!!)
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
        private var instance: Store? = null
        fun get(ctx: Context) = instance ?: Store(ctx.applicationContext).also { instance = it }
    }
}
