package com.marco.mlnote

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLHaptics
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Scelte di MLNote, oltre a quelle di MLTheme. */
class Looks private constructor(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("aspetto", Context.MODE_PRIVATE)
    private var _grid by mutableStateOf(sp.getBoolean("grid", false))

    /** Schermata principale a griglia invece che a schede larghe. */
    var grid: Boolean
        get() = _grid
        set(v) { _grid = v; sp.edit().putBoolean("grid", v).apply() }

    private var _autoUpdate by mutableStateOf(sp.getBoolean("autoUpdate", true))

    /** Cerca gli aggiornamenti quando si apre l'app. */
    var autoUpdate: Boolean
        get() = _autoUpdate
        set(v) { _autoUpdate = v; sp.edit().putBoolean("autoUpdate", v).apply() }

    /** Ultimo controllo riuscito degli aggiornamenti. */
    var lastCheck: Long
        get() = sp.getLong("lastCheck", 0)
        set(v) = sp.edit().putLong("lastCheck", v).apply()

    companion object {
        private var instance: Looks? = null
        fun get(ctx: Context) = instance ?: Looks(ctx).also { instance = it }
    }
}

/** Colori che si possono dare a una lista: chiave, nome, tinta per tema chiaro e scuro. */
class Tint(val key: String, val label: String, val light: Color, val dark: Color)

val TINTS = listOf(
    Tint("red", "Rosso", Color(0xFFB3403A), Color(0xFFF0A09A)),
    Tint("orange", "Arancione", Color(0xFFAD5A12), Color(0xFFF2B27A)),
    Tint("yellow", "Giallo", Color(0xFF856400), Color(0xFFE6CB6A)),
    Tint("green", "Verde", Color(0xFF3E7A3A), Color(0xFF9FD39A)),
    Tint("teal", "Verde acqua", Color(0xFF18757A), Color(0xFF86D0D3)),
    Tint("blue", "Blu", Color(0xFF35669F), Color(0xFF9DC4F0)),
    Tint("purple", "Viola", Color(0xFF76529E), Color(0xFFCBB0EC)),
    Tint("pink", "Rosa", Color(0xFFA6426F), Color(0xFFF0A8C6))
)

val ICONS: List<Pair<String, ImageVector>> = listOf(
    "cart" to Icons.Filled.ShoppingCart, "food" to Icons.Filled.Restaurant, "home" to Icons.Filled.Home,
    "clothes" to Icons.Filled.Checkroom, "gift" to Icons.Filled.CardGiftcard, "trip" to Icons.Filled.Flight,
    "car" to Icons.Filled.DirectionsCar, "work" to Icons.Filled.Work, "tools" to Icons.Filled.Build,
    "pets" to Icons.Filled.Pets, "health" to Icons.Filled.Favorite, "sport" to Icons.Filled.FitnessCenter,
    "games" to Icons.Filled.SportsEsports, "movie" to Icons.Filled.Movie, "music" to Icons.Filled.MusicNote,
    "book" to Icons.Filled.Book, "tech" to Icons.Filled.Smartphone, "star" to Icons.Filled.Star
)

/** Nomi letti da TalkBack. */
val ICON_NAMES = mapOf("cart" to "Carrello", "food" to "Cibo", "home" to "Casa", "clothes" to "Vestiti", "gift" to "Regalo", "trip" to "Viaggio", "car" to "Auto", "work" to "Lavoro", "tools" to "Attrezzi", "pets" to "Animali", "health" to "Cuore", "sport" to "Sport", "games" to "Giochi", "movie" to "Film", "music" to "Musica", "book" to "Libro", "tech" to "Telefono", "star" to "Stella")

fun NoteList.vector(): ImageVector = ICONS.find { it.first == icon }?.second
    ?: if (isNote) Icons.Filled.Description else Icons.Filled.Checklist

@Composable
fun isDark() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Colore pieno della lista, quello del tema se non ne ha uno. */
@Composable
fun tintOf(key: String): Color {
    val t = TINTS.find { it.key == key } ?: return MaterialTheme.colorScheme.primary
    return if (isDark()) t.dark else t.light
}

/** Fondo della scheda: appena velato del colore della lista. */
@Composable
fun cardColor(key: String): Color {
    val base = MaterialTheme.colorScheme.surfaceContainer
    return if (key.isEmpty()) base else tintOf(key).copy(alpha = 0.14f).compositeOver(MaterialTheme.colorScheme.surface)
}

@Composable
fun cardBorder(key: String): Color =
    if (key.isEmpty()) MaterialTheme.colorScheme.outlineVariant
    else tintOf(key).copy(alpha = 0.35f).compositeOver(MaterialTheme.colorScheme.surfaceContainer)

/** Dentro una lista i comandi prendono il suo colore. */
@Composable
fun Tinted(key: String, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    if (key.isEmpty()) return content()
    val tint = tintOf(key)
    MaterialTheme(
        colorScheme = cs.copy(
            primary = tint,
            onPrimary = if (isDark()) Color(0xFF1B1611) else Color.White,
            primaryContainer = tint.copy(alpha = 0.2f).compositeOver(cs.surfaceContainer),
            onPrimaryContainer = cs.onSurface,
            secondaryContainer = tint.copy(alpha = 0.2f).compositeOver(cs.surfaceContainer),
            onSecondaryContainer = cs.onSurface
        ),
        typography = MaterialTheme.typography,
        content = content
    )
}

/** Scheda chiara con il bordo sottile. */
fun Modifier.paperCard(color: Color, border: Color, radius: Dp = 16.dp) =
    clip(RoundedCornerShape(radius)).background(color).border(1.dp, border, RoundedCornerShape(radius))

/** Etichetta piccola arrotondata (promemoria, totali...). */
@Composable
fun Tag(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.clip(CircleShape).background(cs.secondaryContainer).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = cs.onSecondaryContainer, maxLines = 1)
    }
}

/** Spunta quadrata arrotondata, con un piccolo rimbalzo quando cambia. */
@Composable
fun Check(state: ToggleableState, label: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val on = state != ToggleableState.Off
    val fill by animateColorAsState(if (on) cs.primary else Color.Transparent, label = "fondo")
    val edge by animateColorAsState(if (on) cs.primary else cs.outline, label = "bordo")
    val bounce = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        if (first) { first = false; return@LaunchedEffect }
        bounce.snapTo(0.7f)
        bounce.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    }
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .clickable(role = Role.Checkbox) { MLHaptics.tick(view); onClick() }
            .semantics {
                contentDescription = label
                stateDescription = when (state) {
                    ToggleableState.On -> "Ce l'ho"
                    ToggleableState.Off -> "Manca"
                    ToggleableState.Indeterminate -> "Ne ho una parte"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.scale(bounce.value).size(22.dp).clip(RoundedCornerShape(7.dp)).background(fill)
                .border(2.dp, edge, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (on) Icon(if (state == ToggleableState.On) Icons.Filled.Check else Icons.Filled.Remove, null,
                tint = cs.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

/** Riga che si trascina di lato: a destra spunta, a sinistra elimina. */
@Composable
fun SwipeRow(have: Boolean, modifier: Modifier = Modifier, onCheck: () -> Unit, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val offset = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    var armed by remember { mutableStateOf(false) }
    val limit = with(LocalDensity.current) { 96.dp.toPx() }
    val drag = rememberDraggableState { delta ->
        scope.launch {
            offset.snapTo(offset.value + delta)
            val now = abs(offset.value) > limit
            if (now && !armed) MLHaptics.tick(view)
            armed = now
        }
    }
    Box(modifier.onSizeChanged { width = it.width }) {
        val right = offset.value > 0
        if (offset.value != 0f) Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(16.dp))
                .background(if (right) cs.primaryContainer else cs.errorContainer).padding(horizontal = 24.dp),
            contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            Icon(
                if (!right) Icons.Filled.Delete else if (have) Icons.Filled.RemoveDone else Icons.Filled.DoneAll, null,
                tint = if (right) cs.onPrimaryContainer else cs.onErrorContainer,
                modifier = Modifier.scale(if (armed) 1.2f else 0.9f))
        }
        Box(
            Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }.draggable(
                drag, Orientation.Horizontal,
                onDragStopped = {
                    val end = offset.value
                    armed = false
                    if (end < -limit) {
                        offset.animateTo(-width.toFloat())
                        onDelete()
                    } else {
                        if (end > limit) onCheck()
                        offset.animateTo(0f)
                    }
                })
        ) { content() }
    }
}

private val hour = DateTimeFormatter.ofPattern("HH:mm")
private val day = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)
private val dayYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)

/** "Oggi, 09:46", "Domani, 08:00", "8 dic, 10:00". */
fun dateText(millis: Long, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val t = Instant.ofEpochMilli(millis).atZone(zone)
    val d = t.toLocalDate()
    val name = when {
        d == today -> "Oggi"
        d == today.minusDays(1) -> "Ieri"
        d == today.plusDays(1) -> "Domani"
        d.year == today.year -> day.format(d)
        else -> dayYear.format(d)
    }
    return "$name, ${hour.format(t)}"
}
