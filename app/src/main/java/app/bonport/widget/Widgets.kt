package app.bonport.widget

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.bonport.Actions
import app.bonport.Battery
import app.bonport.Fmt
import app.bonport.R
import app.bonport.data.AppState
import app.bonport.data.MemberState
import app.bonport.data.Store
import app.bonport.data.arrived
import app.bonport.ui.MainActivity
import app.bonport.ui.SosActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ——— Couleurs du design « clair et doux » ———
private val Ink = Color(0xFF1A1A1A)
private val Muted = Color(0xFF6B6259)
private val OrangeText = Color(0xFFB03E00)
private val Orange = Color(0xFFFF5E00)
private val Red = Color(0xFFB3121F)
private val Line = Color(0xFFE3DBD1)
private val White = Color.White

private fun style(size: TextUnit, color: Color = Ink, bold: Boolean = false, medium: Boolean = false) = TextStyle(
    color = ColorProvider(color),
    fontSize = size,
    fontWeight = when {
        bold -> FontWeight.Bold
        medium -> FontWeight.Medium
        else -> FontWeight.Normal
    },
)

/** Ce que les widgets affichent, calculé à partir de l'état de l'app. */
internal object W {
    fun partner(s: AppState): MemberState? = s.others.firstOrNull()

    /** « à École depuis 8:31 », « a quitté Maison à 8:40 »… */
    fun subtitle(m: MemberState): String = when {
        m.arrived -> "à ${m.toPlace} depuis ${Fmt.time(m.toAt)}"
        m.fromPlace != null -> "a quitté ${m.fromPlace} à ${Fmt.time(m.fromAt)}"
        m.lastEventAt > 0 -> "nouvelles à ${Fmt.time(m.lastEventAt)}"
        else -> "pas encore de nouvelles"
    }

    /** Le lieu en gros : le lieu atteint, ou « En route ». */
    fun place(m: MemberState): String = when {
        m.arrived -> m.toPlace!!
        m.fromPlace != null -> "En route"
        else -> "—"
    }

    fun placeSmall(m: MemberState): String = when {
        m.arrived -> "depuis ${Fmt.time(m.toAt)}"
        m.fromPlace != null -> "depuis ${m.fromPlace}, ${Fmt.time(m.fromAt)}"
        else -> "pas de nouvelles"
    }

    fun battery(level: Int?): String = level?.let { "$it %" } ?: "— %"

    /** Alerte en cours pour ce membre : SOS, ou batterie presque vide. */
    fun alert(s: AppState, m: MemberState): String? = when {
        s.activeSos?.from == m.id -> "SOS de ${m.name} !"
        (m.battery ?: 100) <= 5 && m.charging != true -> "Batterie presque vide"
        else -> null
    }

    fun initial(name: String) = name.take(1).uppercase().ifEmpty { "?" }
}

private val openApp get() = actionStartActivity<MainActivity>()

@Composable
private fun Avatar(name: String, bg: Int, size: Dp, textColor: Color = Ink) {
    Box(
        GlanceModifier.size(size).background(ImageProvider(bg)),
        contentAlignment = Alignment.Center,
    ) { Text(W.initial(name), style = style((size.value * 0.42f).sp, textColor, bold = true)) }
}

/** Ligne de trajet : point de départ ——— point d'arrivée. */
@Composable
private fun TripLine(m: MemberState) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.w_dot_empty), null, GlanceModifier.size(12.dp))
        if (m.arrived) {
            Spacer(GlanceModifier.defaultWeight().height(4.dp).background(Orange))
            Image(ImageProvider(R.drawable.w_dot_full), null, GlanceModifier.size(18.dp))
        } else {
            Spacer(GlanceModifier.defaultWeight().height(4.dp).background(Orange))
            Image(ImageProvider(R.drawable.w_dot_full), null, GlanceModifier.size(14.dp))
            Spacer(GlanceModifier.defaultWeight().height(4.dp).background(Line))
            Image(ImageProvider(R.drawable.w_dot_empty), null, GlanceModifier.size(12.dp))
        }
    }
    Spacer(GlanceModifier.height(4.dp))
    Row(GlanceModifier.fillMaxWidth()) {
        Text(
            m.fromPlace?.let { "$it · ${Fmt.time(m.fromAt)}" } ?: "",
            style = style(12.sp, Muted), maxLines = 1, modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            if (m.arrived) "${m.toPlace} · ${Fmt.time(m.toAt)}" else "en route…",
            style = style(12.sp, Ink, medium = true), maxLines = 1,
        )
    }
}

@Composable
private fun NotReady(bg: Int = R.drawable.w_bg_white, compact: Boolean = false) {
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(bg)).padding(12.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Ancre", style = style(if (compact) 14.sp else 16.sp, bold = true))
        Text(if (compact) "à configurer" else "Invite ton/ta partenaire dans l'app", style = style(12.sp, Muted), maxLines = 2)
    }
}

// ——— 1. Statut (4×2) ———
class StatusWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); StatusContent(s) }
    }
}

@Composable
internal fun StatusContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady()
    val alert = W.alert(s, m)
    if (alert != null) return AlertCard(m, alert, s, wide = true)
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_white)).padding(16.dp).clickable(openApp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Avatar(m.name, R.drawable.w_avatar_orange, 40.dp)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(m.name, style = style(16.sp, bold = true), maxLines = 1)
                Text(W.subtitle(m), style = style(13.sp, Muted), maxLines = 1)
            }
            Text(W.battery(m.battery), style = style(16.sp, bold = true))
        }
        Spacer(GlanceModifier.defaultWeight())
        if (m.fromPlace != null || m.toPlace != null) {
            TripLine(m)
        } else if (m.locationLabel != null) {
            Text("Position : ${m.locationLabel}", style = style(13.sp, Muted), maxLines = 1)
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(
            if (m.lastSeenAt > 0) "Dernières nouvelles à ${Fmt.time(m.lastSeenAt)}" else "En attente de nouvelles",
            style = style(12.sp, Muted), maxLines = 1,
        )
    }
}

/** Carte rouge quand l'autre envoie un SOS ou n'a presque plus de batterie. */
@Composable
private fun AlertCard(m: MemberState, alert: String, s: AppState, wide: Boolean) {
    val sos = s.activeSos?.takeIf { it.from == m.id }
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_red)).padding(if (wide) 16.dp else 14.dp).clickable(openApp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Avatar(m.name, R.drawable.w_avatar_white, 34.dp, Red)
            Spacer(GlanceModifier.defaultWeight())
            Text(W.battery(m.battery), style = style(15.sp, White, bold = true))
        }
        Spacer(GlanceModifier.defaultWeight())
        if (!wide) Text(m.name, style = style(13.sp, White, medium = true), maxLines = 1)
        val headline = when {
            wide -> alert
            sos != null -> "SOS !"
            else -> alert
        }
        Text(headline, style = style(22.sp, White, bold = true), maxLines = 3)
        val detail = when {
            sos != null -> "envoyé à ${Fmt.time(sos.at)}" + (sos.label?.let { " · $it" } ?: "")
            else -> "dernières nouvelles à ${Fmt.time(m.lastSeenAt)}"
        }
        Text(detail, style = style(12.sp, White), maxLines = 2)
        if (wide) Text("Touche pour ouvrir Ancre", style = style(12.sp, White, bold = true), maxLines = 1)
    }
}

// ——— 2. Actions rapides (4×1) ———
class ActionsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); ActionsContent(s) }
    }
}

@Composable
internal fun ActionsContent(s: AppState) {
    if (s.household == null) return NotReady(compact = true)
    Row(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_white)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier.defaultWeight().fillMaxHeight().background(ImageProvider(R.drawable.w_btn_orange))
                .clickable(actionRunCallback<ArrivedCallback>()),
            contentAlignment = Alignment.Center,
        ) { Text("Je suis bien arrivé·e", style = style(15.sp, Ink, bold = true), maxLines = 1) }
        Spacer(GlanceModifier.width(8.dp))
        SosButton(s, GlanceModifier.width(72.dp).fillMaxHeight(), R.drawable.w_btn_sos)
    }
}

@Composable
private fun SosButton(s: AppState, modifier: GlanceModifier, bg: Int, size: TextUnit = 17.sp) {
    Box(
        modifier.background(ImageProvider(bg)).clickable(actionStartActivity<SosActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        if (s.mySosActive) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SOS", style = style(size, Red, bold = true))
                Text("en cours", style = style(10.sp, Red))
            }
        } else {
            Text("SOS", style = style(size, Red, bold = true))
        }
    }
}

/** « Je suis bien arrivé·e » depuis un widget. */
class ArrivedCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context)
        val ready = Store.current.household != null
        withContext(Dispatchers.Main) {
            Toast.makeText(context, if (ready) "C'est envoyé" else "Ouvre Ancre pour le configurer", Toast.LENGTH_SHORT).show()
        }
        if (ready) Actions.arrivedNow(context)
    }
}

// ——— 3. Nous deux (4×2) ———
class DuoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); DuoContent(s, Battery.read(context).first) }
    }
}

@Composable
internal fun DuoContent(s: AppState, myBattery: Int?) {
    val m = W.partner(s) ?: return NotReady()
    Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_white)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        PersonRow(m.name, W.subtitleShort(m), W.alert(s, m) ?: W.placeSmall(m), m.battery, R.drawable.w_avatar_orange, W.alert(s, m) != null)
        Spacer(GlanceModifier.defaultWeight())
        Spacer(GlanceModifier.fillMaxWidth().height(1.dp).background(Line))
        Spacer(GlanceModifier.defaultWeight())
        PersonRow("Toi", W.subtitleShort(s.me), W.placeSmall(s.me), myBattery, R.drawable.w_avatar_soft, false, initial = W.initial(s.myName), textColor = OrangeText)
        Spacer(GlanceModifier.defaultWeight())
        Box(
            GlanceModifier.fillMaxWidth().height(38.dp).background(ImageProvider(R.drawable.w_btn_orange))
                .clickable(actionRunCallback<ArrivedCallback>()),
            contentAlignment = Alignment.Center,
        ) { Text("Je suis bien arrivé·e", style = style(14.sp, Ink, bold = true)) }
    }
}

internal fun W.subtitleShort(m: MemberState): String = when {
    m.arrived -> m.toPlace!!
    m.fromPlace != null -> "en route"
    else -> "?"
}

@Composable
private fun PersonRow(
    name: String, where: String, sub: String, battery: Int?, avatar: Int, alert: Boolean,
    initial: String = W.initial(name), textColor: Color = Ink,
) {
    Row(GlanceModifier.fillMaxWidth().clickable(openApp), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.size(34.dp).background(ImageProvider(avatar)), contentAlignment = Alignment.Center) {
            Text(initial, style = style(15.sp, textColor, bold = true))
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text("$name · $where", style = style(15.sp, bold = true), maxLines = 1)
            Text(sub, style = style(12.sp, if (alert) Red else Muted, bold = alert), maxLines = 1)
        }
        Text(W.battery(battery), style = style(15.sp, if (alert) Red else Ink, bold = true))
    }
}

// ——— 4. Bouton SOS (1×1) ———
class SosWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); SosContent(s) }
    }
}

@Composable
internal fun SosContent(s: AppState) {
    SosButton(s, GlanceModifier.fillMaxSize(), R.drawable.w_bg_sos, 20.sp)
}

// ——— 5. Mini (2×1) ———
class MiniWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); MiniContent(s) }
    }
}

@Composable
internal fun MiniContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady(R.drawable.w_bg_orange, compact = true)
    val alert = W.alert(s, m)
    Row(
        GlanceModifier.fillMaxSize().background(ImageProvider(if (alert != null) R.drawable.w_bg_red else R.drawable.w_bg_orange))
            .padding(horizontal = 12.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(m.name, R.drawable.w_avatar_white, 34.dp, if (alert != null) Red else Ink)
        Spacer(GlanceModifier.width(10.dp))
        val fg = if (alert != null) White else Ink
        Column(GlanceModifier.defaultWeight()) {
            Text(if (alert != null) (if (s.activeSos?.from == m.id) "SOS !" else "Batterie !") else W.place(m), style = style(18.sp, fg, bold = true), maxLines = 1)
            val time = when {
                m.arrived -> Fmt.time(m.toAt)
                m.fromPlace != null -> Fmt.time(m.fromAt)
                else -> null
            }
            Text(listOfNotNull(time, W.battery(m.battery)).joinToString(" · "), style = style(12.sp, fg), maxLines = 1)
        }
    }
}

// ——— 6. En grand (2×2) ———
class BigWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); BigContent(s) }
    }
}

@Composable
internal fun BigContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady(R.drawable.w_bg_orange, compact = true)
    val alert = W.alert(s, m)
    if (alert != null) return AlertCard(m, alert, s, wide = false)
    Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_orange)).padding(14.dp).clickable(openApp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Avatar(m.name, R.drawable.w_avatar_white, 34.dp)
            Spacer(GlanceModifier.defaultWeight())
            Text(W.battery(m.battery), style = style(15.sp, bold = true))
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(
            when {
                m.arrived -> "${m.name} est à"
                m.fromPlace != null -> "${m.name} est"
                else -> m.name
            },
            style = style(13.sp, medium = true), maxLines = 1,
        )
        Text(W.place(m), style = style(28.sp, bold = true), maxLines = 2)
        Text(W.placeSmall(m), style = style(13.sp), maxLines = 1)
    }
}

// ——— Récepteurs déclarés dans le manifeste ———
class StatusWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = StatusWidget() }
class ActionsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ActionsWidget() }
class DuoWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = DuoWidget() }
class SosWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SosWidget() }
class MiniWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MiniWidget() }
class BigWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = BigWidget() }

object Widgets {
    /** Les widgets proposés dans l'app (Réglages), dans l'ordre des maquettes. */
    data class Kind(val title: String, val size: String, val receiver: Class<*>, val widget: () -> GlanceAppWidget)

    val all = listOf(
        Kind("Statut", "4×2", StatusWidgetReceiver::class.java) { StatusWidget() },
        Kind("Actions rapides", "4×1", ActionsWidgetReceiver::class.java) { ActionsWidget() },
        Kind("Nous deux", "4×2", DuoWidgetReceiver::class.java) { DuoWidget() },
        Kind("Bouton SOS", "1×1", SosWidgetReceiver::class.java) { SosWidget() },
        Kind("Mini", "2×1", MiniWidgetReceiver::class.java) { MiniWidget() },
        Kind("En grand", "2×2", BigWidgetReceiver::class.java) { BigWidget() },
    )

    /** Redessine tous les widgets posés (sans effet s'il n'y en a aucun). */
    suspend fun refresh(ctx: Context) {
        for (k in all) runCatching { k.widget().updateAll(ctx) }
    }
}
