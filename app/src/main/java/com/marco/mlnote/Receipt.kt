package com.marco.mlnote

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Pezzo di testo letto dalla foto: centro, altezza e inclinazione (radianti). */
data class Piece(val text: String, val x: Float, val y: Float, val height: Float, val angle: Float = 0f)

/** Voce trovata sullo scontrino; [cents] è il prezzo di un pezzo. */
data class Bought(val name: String, val qty: Int = 1, val cents: Long, val note: String = "")

/** Rimette insieme le righe dello scontrino: nome a sinistra e prezzo a destra arrivano separati. */
fun receiptRows(pieces: List<Piece>): List<String> {
    if (pieces.isEmpty()) return emptyList()
    // raddrizza la foto storta usando l'inclinazione tipica delle righe
    val tilt = pieces.map { it.angle }.sorted()[pieces.size / 2]
    val c = cos(tilt)
    val s = sin(tilt)
    val flat = pieces.map { it.copy(x = it.x * c + it.y * s, y = it.y * c - it.x * s) }.sortedBy { it.y }
    val rows = mutableListOf<MutableList<Piece>>()
    for (p in flat) {
        val row = rows.lastOrNull()
        if (row != null && abs(p.y - row.map { it.y }.average()) < 0.6 * minOf(p.height, row.last().height)) row.add(p)
        else rows.add(mutableListOf(p))
    }
    return rows.map { r -> r.sortedBy { it.x }.joinToString(" ") { it.text.trim() } }
}

private val endPrice = Regex("""(-\s?)?(?:€\s?)?(\d{1,5})\s?[.,]\s?(\d{2})(\s?-)?(?:\s?(?:€|EUR))?(?:\s?\*?[A-Z]\)?|\s?\*)?\s*$""")
private val vat = Regex("""(?:\b\d{1,2}(?:[.,]\d{1,2})?\s?%|\bVI\s?\*|\*?\bIVA\b)""", RegexOption.IGNORE_CASE)
private val times = Regex("""\b(\d{1,3})\s?(?:[xX×]|PZ\s?[xX×])\s?(?:€\s?)?(\d{1,5}[.,]\d{2})\b""")
private val weight = Regex("""\d+[.,]\d{1,3}\s?kg\s?[xX×].*""", RegexOption.IGNORE_CASE)
private val end = Regex("""^\W*(TOTALE(?!\s+SCONT)|IMPORTO\s+PAGATO|TOT\.?\s+COMPLESSIVO)""", RegexOption.IGNORE_CASE)
private val skip = Regex(
    """SUB\s?-?\s?TOT|^\W*TOT\b|DI\s+CUI|RESTO|CONTANT|BANCOMAT|CARTA\s+DI|PAGAMENTO|DESCRIZIONE|PREZZO|P\.?\s?IVA""",
    RegexOption.IGNORE_CASE
)
private val discount = Regex("""SCONTO|\bSC\.|ABBUONO|BUONO""", RegexOption.IGNORE_CASE)

private fun cents(text: String) = text.replace(" ", "").replace(',', '.').toBigDecimal().movePointRight(2).toLong()

/** Dalle righe dello scontrino ricava prodotti, quantità e prezzi. Si ferma al totale. */
fun parseReceipt(rows: List<String>): List<Bought> {
    class Line(val name: String, var qty: Int, var total: Long, val note: String)

    val found = mutableListOf<Line>()
    var qty: Pair<Int, Long>? = null // "2 x 1,29" scritto sopra al prodotto
    var note = ""
    for (raw in rows) {
        var line = raw.trim()
        if (end.containsMatchIn(line) && found.isNotEmpty()) break
        if (skip.containsMatchIn(line)) continue
        weight.find(line)?.let {
            // riga del peso: diventa la nota del prodotto
            val before = line.substring(0, it.range.first).trim()
            if (before.isEmpty()) {
                note = it.value.trim()
                line = ""
            }
        }
        if (line.isEmpty()) continue
        val inline = times.find(line)
        if (inline != null) {
            val n = inline.groupValues[1].toInt()
            val unit = cents(inline.groupValues[2])
            val rest = line.removeRange(inline.range).trim()
            if (n > 0 && rest.none { it.isLetter() }) {
                qty = n to unit
                continue
            }
        }
        val price = endPrice.find(line) ?: continue
        val value = cents("${price.groupValues[2]}.${price.groupValues[3]}")
        val negative = price.groupValues[1].isNotEmpty() || price.groupValues[4].isNotEmpty()
        var name = line.substring(0, price.range.first)
        var n = 1
        var total = value
        times.find(name)?.let {
            n = it.groupValues[1].toInt().coerceAtLeast(1)
            name = name.removeRange(it.range)
        }
        name = name.replace(vat, " ").replace(Regex("""\s+"""), " ").trim(' ', '.', '*', '-', ':', '€')
        if (negative || discount.containsMatchIn(name)) {
            // lo sconto si toglie dal prodotto appena sopra
            found.lastOrNull()?.let { it.total = (it.total - value).coerceAtLeast(0) }
            continue
        }
        if (name.count { it.isLetter() } < 2) continue
        qty?.let { (q, unit) ->
            if (abs(q * unit - value) <= 1) n = q
        }
        qty = null
        found.add(Line(name, n, total, note))
        note = ""
    }
    return found.map {
        if (it.total % it.qty == 0L) Bought(it.name, it.qty, it.total / it.qty, it.note)
        // con lo sconto il prezzo al pezzo non è più intero: teniamo il totale pagato
        else Bought(it.name, 1, it.total, listOf("${it.qty} pezzi", it.note).filter { n -> n.isNotEmpty() }.joinToString(", "))
    }
}
