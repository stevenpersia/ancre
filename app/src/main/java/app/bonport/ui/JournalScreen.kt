package app.bonport.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bonport.Fmt
import app.bonport.data.AppState
import app.bonport.data.LogEntry
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Catégories d'événements, déduites du texte du journal. */
enum class Kind(val label: String) {
    ARRIVE("Arrivées"), DEPART("Départs"), CONFIRM("Arrivées"), BATTERY("Batterie"),
    LOCATION("Positions"), SOS("SOS"), SOS_END("SOS"), INFO("Autres"),
}

data class JournalItem(val entry: LogEntry, val kind: Kind, val text: String, val level: Int?)

private val emojiPrefix = Regex("^[^\\p{L}\\p{N}«(]+")

fun classify(e: LogEntry): JournalItem {
    val raw = e.text
    val kind = when {
        raw.contains("SOS annulé") -> Kind.SOS_END
        raw.contains("SOS") -> Kind.SOS
        raw.startsWith("✅") -> Kind.ARRIVE
        raw.startsWith("🚗") -> Kind.DEPART
        raw.startsWith("👍") -> Kind.CONFIRM
        raw.startsWith("🔋") || raw.startsWith("🪫") || raw.startsWith("🔌") -> Kind.BATTERY
        raw.startsWith("📍") -> Kind.LOCATION
        else -> Kind.INFO
    }
    var text = raw.replace(emojiPrefix, "").removeSuffix(" (envoyé)").trim()
    // « a demandé ta position » → « Marie a demandé ta position »
    if (text.firstOrNull()?.isLowerCase() == true) text = "${e.who} $text"
    text = text.replaceFirstChar { it.uppercase() }
    val level = if (kind == Kind.BATTERY) Regex("(\\d{1,3}) ?%").find(raw)?.groupValues?.get(1)?.toIntOrNull() else null
    return JournalItem(e, kind, text, level)
}

private fun dayKey(at: Long): Int = Calendar.getInstance().run { timeInMillis = at; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }

private fun dayLabel(at: Long, now: Long): String = when (dayKey(at)) {
    dayKey(now) -> "Aujourd'hui"
    dayKey(now - 86_400_000) -> "Hier"
    else -> SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(at)).replaceFirstChar { it.uppercase() }
}

private enum class TypeFilter(val label: String, val kinds: Set<Kind>?) {
    ALL("Tout", null),
    MOVES("Trajets", setOf(Kind.ARRIVE, Kind.DEPART, Kind.CONFIRM)),
    BATTERY("Batterie", setOf(Kind.BATTERY)),
    ALERTS("SOS et positions", setOf(Kind.SOS, Kind.SOS_END, Kind.LOCATION)),
}

@Composable
fun JournalScreen(s: AppState, modifier: Modifier) {
    val now = rememberNow()
    var who by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf(TypeFilter.ALL) }
    val items = remember(s.log) { s.log.map(::classify) }
    val people = remember(s.log) { s.log.map { it.who }.distinct().sortedBy { if (it == "Toi") "~" else it } }
    val shown = items.filter { (who == null || it.entry.who == who) && (type.kinds == null || it.kind in type.kinds!!) }
    val days = shown.groupBy { dayKey(it.entry.at) }.values.toList()

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Tout le monde", who == null) { who = null }
                    people.forEach { p -> Chip(p, who == p) { who = if (who == p) null else p } }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TypeFilter.entries.forEach { t -> Chip(t.label, type == t) { type = t } }
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Rien pour l'instant", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "Les arrivées, départs, alertes batterie et SOS apparaîtront ici.",
                        fontSize = 14.sp, color = Ancre.Muted,
                    )
                }
            }
        }
        items(days, key = { dayKey(it.first().entry.at) }) { day ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(dayLabel(day.first().entry.at, now), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)) {
                    day.forEachIndexed { i, it ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = Ancre.Line.copy(alpha = 0.6f))
                        JournalRow(it)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(containerColor = Color.White, selectedContainerColor = Ancre.OrangeSoft),
    )
}

@Composable
private fun JournalRow(item: JournalItem) {
    val (bg, fg, icon) = style(item)
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            if (item.kind == Kind.BATTERY) BatteryGlyph(item.level, fg) else Icon(icon!!, null, tint = fg, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.text, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ancre.Ink)
            Text(item.entry.who, fontSize = 13.sp, color = Ancre.Muted)
        }
        Text(Fmt.time(item.entry.at), fontSize = 13.sp, color = Ancre.Muted, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun style(item: JournalItem): Triple<Color, Color, ImageVector?> = when (item.kind) {
    Kind.ARRIVE -> Triple(Ancre.Orange, Ancre.Ink, Icons.Filled.Place)
    Kind.DEPART -> Triple(Ancre.OrangeSoft, Ancre.Ink, Icons.AutoMirrored.Filled.ArrowForward)
    Kind.CONFIRM -> Triple(Ancre.Orange, Ancre.Ink, Icons.Filled.ThumbUp)
    Kind.BATTERY -> if ((item.level ?: 100) <= 5 && !item.text.contains("charge")) Triple(Color(0xFFFFE4E4), Ancre.Red, null)
        else Triple(Color(0xFFFFF0D6), Ancre.Ink, null)
    Kind.LOCATION -> Triple(Color(0xFFF1ECE6), Ancre.Ink, Icons.Filled.LocationOn)
    Kind.SOS -> Triple(Color(0xFFFFE4E4), Ancre.Red, Icons.Filled.Warning)
    Kind.SOS_END -> Triple(Color(0xFFE3F5E8), Color(0xFF1B6B34), Icons.Filled.CheckCircle)
    Kind.INFO -> Triple(Color(0xFFF1ECE6), Ancre.Muted, if (item.text.contains("foyer")) Icons.Filled.Person else Icons.Filled.Notifications)
}

/** Petite pile dessinée, remplie selon le niveau. */
@Composable
private fun BatteryGlyph(level: Int?, color: Color) {
    Canvas(Modifier.size(width = 22.dp, height = 13.dp)) {
        val stroke = 1.8.dp.toPx()
        val tip = 2.5.dp.toPx()
        val bodyW = size.width - tip
        drawRoundRect(color, Offset(stroke / 2, stroke / 2), Size(bodyW - stroke, size.height - stroke), CornerRadius(3.dp.toPx()), style = Stroke(stroke))
        drawRoundRect(color, Offset(bodyW, size.height * 0.3f), Size(tip, size.height * 0.4f), CornerRadius(1.dp.toPx()))
        val pad = stroke + 1.2.dp.toPx()
        val fill = ((level ?: 50).coerceIn(4, 100) / 100f) * (bodyW - 2 * pad)
        drawRoundRect(color, Offset(pad, pad), Size(fill, size.height - 2 * pad), CornerRadius(1.5.dp.toPx()))
    }
}
