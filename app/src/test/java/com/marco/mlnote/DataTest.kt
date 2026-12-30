package com.marco.mlnote

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DataTest {
    private val rome = ZoneId.of("Europe/Rome")
    private fun at(y: Int, m: Int, d: Int, h: Int = 9) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, rome).toInstant().toEpochMilli()

    /** Il file scritto dalla versione 1.0.6 si apre senza perdere niente. */
    @Test fun apreLeListeVecchie() {
        val old = """{"version":1,"lists":[{"id":"a","name":"Spesa","items":[
            {"id":"1","name":"Latte","have":true,"qty":2,"cents":129,"note":"fresco","photo":"x.jpg","subs":[{"id":"s","name":"Intero","have":true}]},
            {"id":"2","name":"Pane","have":false,"qty":1,"note":"","subs":[]}]}]}"""
        val l = fromJson(old).single()
        assertEquals("Spesa", l.name)
        assertTrue(l.active && !l.isNote && !l.pinned && l.reminder == null && l.sort == "manual")
        assertEquals(Item("1", "Latte", true, 2, 129, "fresco", "x.jpg", listOf(Sub("s", "Intero", true))), l.items[0])
        assertNull(l.items[1].cents)
    }

    @Test fun salvaERilegge() {
        val lists = listOf(
            NoteList("a", "Spesa", listOf(Item("1", "Mele", category = "Frutta", cents = 200)), color = "green", icon = "cart",
                pinned = true, reminder = Reminder(5, "week", 9), sort = "name", edited = 7),
            NoteList("b", "", isNote = true, body = "Ciao\nmondo", archived = true, trashedAt = 3))
        assertEquals(lists, fromJson(toJson(lists)))
    }

    @Test fun spostaTraCategorie() {
        val l = NoteList("a", "x", listOf(Item("1", "Mele", category = "Frutta"), Item("2", "Pane"), Item("3", "Pere", category = "Frutta")))
        assertEquals(listOf("1", "3", "2"), l.grouped().map { it.id })
        // dentro la stessa categoria l'ordine delle categorie non cambia
        assertEquals(listOf("3", "1", "2"), l.moved("1", "3").items.map { it.id })
        // il pane trascinato sulle pere diventa frutta
        val m = l.moved("2", "3")
        assertEquals(listOf("1", "2", "3"), m.items.map { it.id })
        assertEquals("Frutta", m.items[1].category)
        assertEquals(l, l.moved("1", "categoria:"))
    }

    @Test fun filtraEOrdina() {
        val l = NoteList("a", "x", listOf(Item("1", "Zucca", true, cents = 100), Item("2", "aglio", cents = 50), Item("3", "Miele")))
        assertEquals(listOf("2", "3"), l.shown(Filter.MISSING).map { it.id })
        assertEquals(listOf("1"), l.shown(Filter.HAVE).map { it.id })
        assertEquals(listOf("2", "3", "1"), l.copy(sort = "name").shown(Filter.ALL).map { it.id })
        assertEquals(listOf("1", "2", "3"), l.copy(sort = "price").shown(Filter.ALL).map { it.id })
        assertEquals(listOf("2", "3", "1"), l.copy(sort = "missing").shown(Filter.ALL).map { it.id })
    }

    @Test fun cercaOvunqueTranneNelCestino() {
        val lists = listOf(
            NoteList("a", "Spesa", listOf(Item("1", "Latte"), Item("2", "Pane", note = "al latte"))),
            NoteList("b", "Idee", isNote = true, body = "comprare LATTE"),
            NoteList("c", "Latte", trashedAt = 1))
        assertEquals(listOf("a1", "a2", "bnull"), search(lists, " latte ").map { it.list.id + it.item?.id })
        assertTrue(search(lists, " ").isEmpty())
    }

    @Test fun condividiEIncollaConLeCategorie() {
        val l = NoteList("a", "Spesa", listOf(Item(name = "Mele", have = true, category = "Frutta"), Item(name = "Pane")))
        val back = parseItems(shareText(l)).drop(1) // la prima riga è il nome della lista
        assertEquals(listOf("Pane" to "", "Mele" to "Frutta"), back.map { it.name to it.category })
        assertTrue(back[1].have)
    }

    @Test fun promemoria() {
        assertNull(Reminder(at(2026, 1, 1)).after(at(2026, 1, 2), rome))
        assertEquals(at(2026, 1, 3), Reminder(at(2026, 1, 1), "day").after(at(2026, 1, 2), rome)!!.next)
        // passa l'ora legale: resta alle 9
        assertEquals(at(2026, 3, 30), Reminder(at(2026, 3, 23), "week").after(at(2026, 3, 29), rome)!!.next)
        val feb = Reminder(at(2026, 1, 31), "month").after(at(2026, 2, 1), rome)!!
        assertEquals(at(2026, 2, 28), feb.next)
        assertEquals(at(2026, 3, 31), feb.after(at(2026, 3, 1), rome)!!.next)
    }

    @Test fun aggiornamenti() {
        assertTrue(Updater.isNewer("v1.0.18", "1.0.9"))
        assertTrue(!Updater.isNewer("v1.0.9", "1.0.18") && !Updater.isNewer("v1.0.9", "1.0.9"))
        val json = """{"tag_name":"v1.0.20","assets":[{"name":"note.txt","browser_download_url":"x"},{"name":"MLNote-v1.0.20.apk","browser_download_url":"https://e/a.apk","size":7}]}"""
        assertEquals(UpdateInfo("1.0.20", "https://e/a.apk", 7), Updater.parse(json, "1.0.17"))
        assertNull(Updater.parse(json, "1.0.20"))
        assertNull(Updater.parse("""{"tag_name":"v9","assets":[]}""", "1.0.1"))
    }

    @Test fun date() {
        val today = LocalDate.of(2026, 12, 29)
        assertEquals("Oggi, 09:00", dateText(at(2026, 12, 29), today, rome))
        assertEquals("Domani, 08:00", dateText(at(2026, 12, 30, 8), today, rome))
        assertEquals("8 dic, 10:00", dateText(at(2026, 12, 8, 10), today, rome))
    }
}
