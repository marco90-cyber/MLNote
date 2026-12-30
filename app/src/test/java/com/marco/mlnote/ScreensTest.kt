package com.marco.mlnote

import android.app.AlarmManager
import android.app.NotificationManager
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.marco.mltheme.MLTheme
import com.marco.mltheme.MLThemeSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Usa l'app come farebbe una persona e fotografa le schermate in app/build/schermate. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val small = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.6))
    private var n = 0
    private fun shot(name: String) {
        rule.waitForIdle()
        captureScreenRoboImage("build/schermate/${"%02d".format(++n)}-$name.png", roborazziOptions = small)
    }

    private fun seed(ctx: Context, now: Long) {
        val photos = File(ctx.filesDir, "photos").apply { mkdirs() }
        File(photos, "mele.jpg").outputStream().use {
            Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFC0503A.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        val lists = listOf(
            NoteList("spesa", "Spesa", listOf(
                Item("mele", "Mele", qty = 2, cents = 250, photo = "mele.jpg", category = "Frutta"),
                Item("uva", "Uva", have = true, category = "Frutta"),
                Item("latte", "Latte", have = true, cents = 139, category = "Frigo"),
                Item("form", "Formaggi", category = "Frigo", note = "per sabato", subs = listOf(Sub("s1", "Mozzarella", true), Sub("s2", "Grana"))),
                Item("pane", "Pane", cents = 320, category = "Forno")), icon = "cart", pinned = true, edited = now,
                reminder = Reminder(now + 86_400_000)),
            NoteList("viaggio", "Valigia", listOf(Item(name = "Caricatore", have = true), Item(name = "Documenti"), Item(name = "Spazzolino")),
                color = "blue", icon = "trip", edited = now - 90_000_000),
            NoteList("film", "Film da vedere", listOf(Item(name = "Film uno"), Item(name = "Film due", have = true)), color = "purple", icon = "movie"),
            NoteList("regali", "Regali", color = "pink", icon = "gift"),
            NoteList("n1", "Wi-Fi al mare", isNote = true, body = "Router dietro al televisore.", pinned = true, edited = now),
            NoteList("n2", "", isNote = true, body = "Ricetta del pane\n500 g di farina\n350 ml di acqua", color = "orange", edited = now),
            NoteList("suona", "Medico", isNote = true, body = "Portare gli esami", reminder = Reminder(now + 60_000)))
        File(ctx.filesDir, "liste.json").writeText(toJson(lists))
    }

    @Test fun giroCompleto() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        seed(ctx, System.currentTimeMillis())
        MLThemeSettings.get(ctx).theme = "light"
        Looks.get(ctx).autoUpdate = false // le prove non devono dipendere dalla rete
        val store = Store.get(ctx)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        shot("liste")

        rule.onNodeWithContentDescription("Vedi a griglia").performClick()
        shot("griglia")
        rule.onNodeWithContentDescription("Vedi a schede larghe").performClick()
        rule.onNode(hasText("Note") and hasClickAction()).performClick()
        shot("note")
        rule.onNode(hasText("Wi-Fi al mare") and hasClickAction()).performClick()
        rule.onNodeWithText("Router dietro al televisore.").performTextInput("Password: casa. ")
        rule.mainClock.advanceTimeBy(600)
        shot("nota-aperta")
        rule.onNodeWithContentDescription("Indietro").performClick()
        assertTrue(store.find("n1")!!.body.contains("Password"))

        // una nota lasciata vuota non resta
        val before = store.lists.size
        rule.onNodeWithContentDescription("Nuova nota").performClick()
        rule.waitForIdle()
        assertEquals(before + 1, store.lists.size)
        rule.onNodeWithContentDescription("Indietro").performClick()
        rule.waitForIdle()
        assertEquals(before, store.lists.size)

        rule.onNode(hasText("Liste") and hasClickAction()).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("latte")
        shot("ricerca")
        rule.onNode(hasText("Latte") and hasClickAction()).performClick()
        shot("lista")

        // spunta, trascinamenti e annulla
        rule.onNodeWithContentDescription("Pane").performClick()
        rule.waitForIdle()
        assertTrue(store.find("spesa")!!.items.first { it.id == "pane" }.have)
        rule.onNodeWithText("Pane").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(500f, 0f), 300) }
        rule.waitForIdle()
        assertFalse(store.find("spesa")!!.items.first { it.id == "pane" }.have)
        rule.onNodeWithText("Uva").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(-500f, 0f), 300) }
        rule.waitForIdle()
        assertNull(store.find("spesa")!!.items.find { it.id == "uva" })
        shot("eliminata")
        rule.onNodeWithText("Annulla").performClick()
        rule.waitForIdle()
        assertEquals(listOf("mele", "uva", "latte", "form", "pane"), store.find("spesa")!!.items.map { it.id })

        rule.onNodeWithContentDescription("Apri sottomenu").performClick()
        rule.onNodeWithText("Mancanti 3").performClick()
        shot("mancanti")
        rule.onNodeWithText("Tutte 5").performClick()

        rule.onNode(hasSetTextAction()).performTextInput("Pere")
        rule.onNodeWithContentDescription("Aggiungi").performClick()
        rule.waitForIdle()
        assertEquals("", store.find("spesa")!!.items.last().category)

        rule.onNodeWithText("Mele").performClick()
        shot("voce")
        rule.onNodeWithText("Annulla").performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Altro").performClick()
        shot("menu")
        rule.onNodeWithText("Promemoria").performClick()
        shot("promemoria")
        rule.onNodeWithText("Annulla").performClick()
        rule.runOnUiThread { store.update("spesa", touch = false) { it.copy(color = "green") } }
        shot("lista-verde")

        rule.onNodeWithContentDescription("Altro").performClick()
        rule.onNodeWithText("Sposta nel cestino").performClick()
        rule.waitForIdle()
        assertNotNull(store.find("spesa")!!.trashedAt)
        rule.onNodeWithText("Annulla").performClick()
        rule.waitForIdle()
        assertNull(store.find("spesa")!!.trashedAt)
        rule.onNodeWithContentDescription("Cancella ricerca").performClick()

        // promemoria: la sveglia è sul più vicino, e quando suona arriva la notifica
        val next = shadowOf(ctx.getSystemService(AlarmManager::class.java)).nextScheduledAlarm!!
        assertEquals(store.find("suona")!!.reminder!!.next, next.triggerAtMs)
        rule.runOnUiThread { store.update("suona") { it.copy(reminder = Reminder(System.currentTimeMillis() - 1000)) } }
        rule.runOnUiThread { Reminders.fireDue(ctx, store) }
        assertNull(store.find("suona")!!.reminder)
        assertEquals(1, shadowOf(ctx.getSystemService(NotificationManager::class.java)).size())

        rule.onNodeWithContentDescription("Tema scuro").performClick()
        shot("liste-scure")
        rule.onNode(hasText("Spesa") and hasClickAction()).performClick()
        shot("lista-scura")
        rule.onNodeWithContentDescription("Indietro").performClick()
        rule.onNodeWithContentDescription("Altro").performClick()
        rule.onNodeWithText("Impostazioni").performClick()
        shot("impostazioni")
        rule.onNodeWithText("Cerca aggiornamenti").performScrollTo()
        shot("aggiornamenti")

        // la finestra intera qui non si può provare: Robolectric si blocca con un campo di testo in un AlertDialog
        scenario.onActivity {
            it.setContent {
                var color by remember { mutableStateOf("") }
                var icon by remember { mutableStateOf("") }
                MLTheme { StylePicker(color, icon, { c -> color = c }, { i -> icon = i }) }
            }
        }
        rule.onNodeWithContentDescription("Verde").performClick()
        rule.onNodeWithContentDescription("Icona Animali").performClick()
        shot("stile")
        scenario.close()
        widget(ctx, store)
    }

    /** La nota del widget è la stessa dell'app: ogni modifica si vede da tutte e due le parti. */
    private fun widget(ctx: Context, store: Store) {
        MLThemeSettings.get(ctx).theme = "light"
        val manager = shadowOf(AppWidgetManager.getInstance(ctx))
        val id = manager.createWidget(NoteWidget::class.java, R.layout.widget_note)
        fun title(): String {
            rule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            return manager.getViewFor(id).findViewById<TextView>(R.id.widget_title).text.toString()
        }
        // un widget creato da capo, come quando si riapre la pagina dei feed di MLauncher
        fun lines(): List<TextView> {
            val list = NoteWidget.views(ctx, id).apply(ctx, AppWidgetHostView(ctx)).findViewById<ListView>(R.id.widget_body)
            return (0 until list.adapter.count).map { list.adapter.getView(it, null, list).let { v -> v as? TextView ?: v.findViewById(R.id.widget_line) } }
        }
        assertEquals("MLNote", title())

        val pick = ActivityScenario.launch<PickNoteActivity>(
            Intent(ctx, PickNoteActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        shot("widget-scegli")
        rule.onNodeWithText("Ricetta del pane").performClick()
        assertEquals("Ricetta del pane", title())
        assertEquals(listOf("500 g di farina", "350 ml di acqua"), lines().map { it.text.toString() })
        pick.close()

        // dal widget all'app
        val edit = ActivityScenario.launch<EditNoteActivity>(
            Intent(ctx, EditNoteActivity::class.java).putExtra(Reminders.EXTRA_LIST, "n2"))
        rule.onNodeWithText("Titolo").performTextInput("Pane")
        shot("widget-modifica")
        rule.onNodeWithText("Fatto").performClick()
        assertEquals("Pane", title())
        assertEquals("Pane", store.find("n2")!!.name)
        edit.close()

        // con la nota aperta nell'app, il testo cambiato dal widget arriva e non viene coperto
        val app = ActivityScenario.launch<MainActivity>(Intent(ctx, MainActivity::class.java).putExtra(Reminders.EXTRA_LIST, "n2"))
        rule.waitForIdle()
        rule.runOnUiThread { store.update("n2") { it.copy(body = "500 g di farina\n\n10 g di sale") } }
        rule.waitForIdle()
        rule.onNodeWithText("10 g di sale", substring = true).assertExists()
        // dall'app al widget
        rule.onNodeWithText("Pane").performTextReplacement("Pane di casa")
        rule.onNodeWithContentDescription("Indietro").performClick()
        assertEquals("Pane di casa", title())
        assertEquals("500 g di farina\n\n10 g di sale", store.find("n2")!!.body)
        assertEquals(listOf("500 g di farina", "", "10 g di sale"), lines().map { it.text.toString() })

        app.onActivity { a ->
            val card = NoteWidget.views(ctx, id).apply(ctx, FrameLayout(a))
            val list = card.findViewById<View>(R.id.widget_body)
            val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            lines().forEach { (it.parent as? ViewGroup)?.removeView(it); box.addView(it) }
            (list.parent as ViewGroup).apply { removeView(list); addView(box) }
            val d = a.resources.displayMetrics.density
            a.setContentView(FrameLayout(a).apply {
                setBackgroundColor(0xFF6E8FB5.toInt())
                addView(card, FrameLayout.LayoutParams((280 * d).toInt(), (180 * d).toInt(), Gravity.CENTER))
            })
        }
        shot("widget")

        rule.runOnUiThread { store.trash("n2") }
        assertEquals("MLNote", title())
        app.close()
    }
}
