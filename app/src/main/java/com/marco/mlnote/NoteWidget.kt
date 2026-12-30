package com.marco.mlnote

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.marco.mltheme.MLTheme
import com.marco.mltheme.MLThemeSettings
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Una nota sulla Home. Il widget non ha una copia sua: legge e scrive la stessa nota dell'app ([Store]),
 * e si ridisegna a ogni salvataggio.
 */
class NoteWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = draw(context, manager, ids)

    override fun onDeleted(context: Context, ids: IntArray) =
        prefs(context).edit().apply { ids.forEach { remove("$it") } }.apply()

    companion object {
        private val main = Handler(Looper.getMainLooper())
        private var waiting: Runnable? = null

        private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

        private fun ids(ctx: Context) =
            AppWidgetManager.getInstance(ctx)?.getAppWidgetIds(ComponentName(ctx, NoteWidget::class.java)) ?: IntArray(0)

        /** La nota scelta per il widget, null se manca o è nel cestino. */
        fun noteOf(ctx: Context, widget: Int): NoteList? =
            Store.get(ctx).find(prefs(ctx).getString("$widget", null))?.takeIf { it.trashedAt == null }

        fun shows(ctx: Context, note: String) = ids(ctx).any { prefs(ctx).getString("$it", null) == note }

        fun choose(ctx: Context, widget: Int, note: String) {
            prefs(ctx).edit().putString("$widget", note).apply()
            refresh(ctx)
        }

        /** Ridisegna tutti i widget; più richieste ravvicinate ne fanno una sola. */
        fun refresh(ctx: Context) {
            val app = ctx.applicationContext
            main.post {
                waiting?.let(main::removeCallbacks)
                waiting = Runnable { draw(app, AppWidgetManager.getInstance(app) ?: return@Runnable, ids(app)) }
                    .also { main.postDelayed(it, 100) }
            }
        }

        private fun draw(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
            ids.forEach { manager.updateAppWidget(it, views(ctx, it)) }
            if (ids.isNotEmpty() && Build.VERSION.SDK_INT < 31) manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_body)
        }

        fun views(ctx: Context, widget: Int): RemoteViews {
            val note = noteOf(ctx, widget)
            val (day, night) = paints(ctx, note?.color.orEmpty())
            val pick = open(ctx, widget, Intent(ctx, PickNoteActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget), PendingIntent.FLAG_IMMUTABLE)
            val edit = Intent(ctx, EditNoteActivity::class.java).putExtra(Reminders.EXTRA_LIST, note?.id)
            val tap = if (note == null) pick else open(ctx, widget, edit, PendingIntent.FLAG_IMMUTABLE)
            val text = note?.text.orEmpty()
            return RemoteViews(ctx.packageName, R.layout.widget_note).apply {
                color(R.id.widget_card, "setColorFilter", day.card, night.card)
                color(R.id.widget_border, "setColorFilter", day.border, night.border)
                color(R.id.widget_swap, "setColorFilter", day.tint, night.tint)
                color(R.id.widget_title, "setTextColor", day.tint, night.tint)
                color(R.id.widget_hint, "setTextColor", day.soft, night.soft)
                setTextViewText(R.id.widget_title, note?.title ?: "MLNote")
                setTextViewText(R.id.widget_hint, if (note == null) "Tocca per scegliere una nota" else "Tocca per scrivere…")
                setViewVisibility(R.id.widget_hint, if (text.isEmpty()) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_body, if (text.isEmpty()) View.GONE else View.VISIBLE)
                setOnClickPendingIntent(R.id.widget_title, tap)
                setOnClickPendingIntent(R.id.widget_hint, tap)
                setOnClickPendingIntent(R.id.widget_swap, pick)
                setOnClickPendingIntent(android.R.id.background, tap)
                // Il testo viaggia dentro il widget. Chiesto a parte, il launcher poteva riavere quello vecchio
                // quando ricrea il widget (come fa MLauncher riaprendo la pagina dei feed).
                if (Build.VERSION.SDK_INT >= 31) setRemoteAdapter(R.id.widget_body, items(ctx, text, day.ink, night.ink))
                else @Suppress("DEPRECATION") setRemoteAdapter(R.id.widget_body, Intent(ctx, NoteWidgetService::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                    // un elenco diverso per ogni widget e per ogni versione del testo
                    .setData(Uri.parse("mlnote://widget/$widget/${text.hashCode()}/${day.ink}")))
                // le righe di un elenco vogliono un intent modificabile
                setPendingIntentTemplate(R.id.widget_body, open(ctx, -widget, edit,
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
            }
        }

        /** Le righe della nota; un widget ha un limite di peso, quindi una nota lunghissima si ferma prima. */
        @RequiresApi(31)
        private fun items(ctx: Context, text: String, day: Int, night: Int): RemoteViews.RemoteCollectionItems {
            val short = text.take(MAX_CHARS)
            val lines = short.lines().take(MAX_LINES)
            val cut = short.length < text.length || lines.size < short.lines().size
            return RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1).apply {
                (if (cut) lines + "…" else lines).forEachIndexed { i, l -> addItem(i.toLong(), line(ctx, l, day, night)) }
            }.build()
        }

        private const val MAX_CHARS = 20_000
        private const val MAX_LINES = 300

        private fun open(ctx: Context, code: Int, intent: Intent, flag: Int) = PendingIntent.getActivity(ctx, code,
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or flag)
    }
}

/** Una riga della nota: ogni riga è una voce di elenco, così nel widget si può scorrere. */
private fun line(ctx: Context, text: String, day: Int, night: Int) = RemoteViews(ctx.packageName, R.layout.widget_line).apply {
    setTextViewText(R.id.widget_line, text)
    color(R.id.widget_line, "setTextColor", day, night)
    setOnClickFillInIntent(R.id.widget_line, Intent())
}

/** Il testo della nota prima di Android 12. */
class NoteWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        Lines(applicationContext, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))

    class Lines(private val ctx: Context, private val widget: Int) : RemoteViewsFactory {
        private var lines = emptyList<String>()
        private var ink = 0 to 0

        override fun onCreate() {}
        override fun onDestroy() {}
        override fun onDataSetChanged() {
            val note = NoteWidget.noteOf(ctx, widget)
            lines = note?.text.orEmpty().let { if (it.isEmpty()) emptyList() else it.lines() }
            ink = paints(ctx, note?.color.orEmpty()).let { (day, night) -> day.ink to night.ink }
        }

        override fun getCount() = lines.size
        override fun getViewAt(position: Int) = line(ctx, lines.getOrElse(position) { "" }, ink.first, ink.second)

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}

private class Paint(val card: Int, val border: Int, val tint: Int, val ink: Int, val soft: Int)

/** Da Android 12 il widget cambia da solo tra chiaro e scuro; prima, al primo aggiornamento. */
private fun RemoteViews.color(id: Int, method: String, day: Int, night: Int) {
    if (Build.VERSION.SDK_INT >= 31) setColorInt(id, method, day, night) else setInt(id, method, day)
}

/** Gli stessi colori delle schede dell'app, per il giorno e per la notte. */
private fun paints(ctx: Context, key: String): Pair<Paint, Paint> {
    val settings = MLThemeSettings.get(ctx)
    val night = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    fun paint(mode: String): Paint {
        lateinit var paint: Paint
        composeOnce(ctx) {
            MLTheme(mode = mode, accent = settings.accent) {
                val cs = MaterialTheme.colorScheme
                paint = Paint(cardColor(key).toArgb(), cardBorder(key).toArgb(), tintOf(key).toArgb(),
                    cs.onSurface.toArgb(), cs.onSurfaceVariant.toArgb())
            }
        }
        return paint
    }
    return when {
        settings.theme != "auto" -> paint(settings.theme).let { it to it }
        Build.VERSION.SDK_INT >= 31 -> paint("light") to paint("dark")
        else -> paint(if (night) "dark" else "light").let { it to it }
    }
}

/** MLTheme calcola i colori dentro Compose: qui lo si usa senza nessuna schermata. */
private fun composeOnce(ctx: Context, content: @Composable () -> Unit) {
    val recomposer = Recomposer(EmptyCoroutineContext)
    val composition = Composition(NoNodes, recomposer)
    composition.setContent {
        CompositionLocalProvider(LocalContext provides ctx, LocalConfiguration provides ctx.resources.configuration, content = content)
    }
    composition.dispose()
    recomposer.cancel()
}

private object NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) {}
    override fun insertBottomUp(index: Int, instance: Unit) {}
    override fun remove(index: Int, count: Int) {}
    override fun move(from: Int, to: Int, count: Int) {}
    override fun onClear() {}
}
