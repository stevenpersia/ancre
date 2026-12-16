package app.bonport.widget

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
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
import java.util.concurrent.TimeUnit

// ——— Couleurs : les widgets sont toujours en sombre ———
private val Ink = Color(0xFFFFF6EE)
private val Muted = Color(0xFF9C8F82)
private val Soft = Color(0xFFFFB27A)
private val Dark = Color(0xFF1A1A1A)
private val White = Color.White
private val Red = Color(0xFFB3121F)
private val DarkSoft = Color(0xCC1A1A1A)
private val WhiteSoft = Color(0xD9FFFFFF)

private const val ORANGE = 0xFFFF5E00.toInt()
private const val GREEN = 0xFF2FA866.toInt()
private const val RING_LOW = 0xFFFF4D5A.toInt()
private const val TRACK = 0xFF3A322A.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

private fun style(size: TextUnit, color: Color = Ink, weight: FontWeight = FontWeight.Normal, end: Boolean = false) = TextStyle(
    color = ColorProvider(color),
    fontSize = size,
    fontWeight = weight,
    textAlign = if (end) TextAlign.End else TextAlign.Start,
)

/** Ce que les widgets affichent, calculé à partir de l'état de l'app. */
internal object W {
    fun partner(s: AppState): MemberState? = s.others.firstOrNull()

    /** Le lieu en gros : le lieu atteint, ou « En route ». */
    fun place(m: MemberState): String = when {
        m.arrived -> m.toPlace!!
        m.fromPlace != null -> "En route"
        else -> "—"
    }

    /** « depuis 8:31 », « parti de Maison à 8:40 »… */
    fun since(m: MemberState, none: String = "pas de nouvelles"): String = when {
        m.arrived -> "depuis ${Fmt.time(m.toAt)}"
        m.fromPlace != null -> "parti de ${m.fromPlace} à ${Fmt.time(m.fromAt)}"
        else -> none
    }

    /** « 54 % · nouvelles à 8:35 » */
    fun meta(m: MemberState): String = listOfNotNull(
        m.battery?.let { "$it %" },
        if (m.lastSeenAt > 0) "nouvelles à ${Fmt.time(m.lastSeenAt)}" else "pas encore de nouvelles",
    ).joinToString(" · ")

    fun battery(level: Int?): String = level?.let { "$it %" } ?: "— %"

    /** Alerte en cours pour ce membre : SOS, ou batterie presque vide. */
    fun alert(s: AppState, m: MemberState): String? = when {
        s.activeSos?.from == m.id -> "SOS de ${m.name} !"
        (m.battery ?: 100) <= 5 && m.charging != true -> "Batterie presque vide"
        else -> null
    }

    fun isSos(s: AppState, m: MemberState) = s.activeSos?.from == m.id

    /** « Bien arrivé·e » envoyé il y a moins d'une minute : les boutons sont verts. */
    fun justSent(s: AppState, now: Long = System.currentTimeMillis()) =
        s.arrivedSentAt > 0 && now - s.arrivedSentAt in 0 until Widgets.SENT_MS

    fun initial(name: String) = name.take(1).uppercase().ifEmpty { "?" }

    /** Couleur de l'anneau : rouge quand la batterie passe sous 15 %. */
    fun ringColor(m: MemberState, normal: Int) =
        if ((m.battery ?: 100) <= 15 && m.charging != true) RING_LOW else normal
}

private val openApp get() = actionStartActivity<MainActivity>()

// ——— Petits morceaux communs ———

@Composable
private fun widthDp(): Float = LocalSize.current.width.value

/** Un titre dans la police de l'app (dessiné en image, Glance ne sait pas l'afficher). */
@Composable
private fun Headline(text: String, sizeSp: Float, color: Color, maxWidthDp: Float, maxLines: Int = 1) {
    ArtImage(Art.text(LocalContext.current, text, sizeSp, color.toArgb(), maxWidthDp.coerceAtLeast(24f), maxLines), text)
}

@Composable
private fun Ring(name: String, battery: Int?, size: Float, ring: Int, track: Int, fill: Art.Fill, letter: Color) {
    val desc = "$name, batterie ${W.battery(battery)}"
    ArtImage(Art.ring(LocalContext.current, size, battery, ring, track, fill, W.initial(name), letter.toArgb()), desc)
}

@Composable
private fun Icon(res: Int, size: Dp, color: Color, modifier: GlanceModifier = GlanceModifier) {
    Image(ImageProvider(res), null, modifier.size(size), colorFilter = ColorFilter.tint(ColorProvider(color)))
}

@Composable
private fun Chip(bg: Int, size: Dp, icon: Int, iconSize: Dp, color: Color) {
    Box(GlanceModifier.size(size).background(ImageProvider(bg)), contentAlignment = Alignment.Center) { Icon(icon, iconSize, color) }
}

@Composable
private fun NotReady(bg: Int = R.drawable.w_bg_card, compact: Boolean = false, onDark: Boolean = true) {
    val w = widthDp()
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(bg)).padding(12.dp).clickable(openApp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Headline("Ancre", if (compact) 14f else 15f, if (onDark) Ink else Dark, w - 24)
        Text(
            if (compact) "à configurer" else "Invite ton/ta partenaire dans l'app",
            style = style(11.sp, if (onDark) Muted else DarkSoft), maxLines = 2,
        )
    }
}

/** Le bouton « Je suis bien arrivé·e », vert une minute après l'envoi. */
@Composable
private fun ArriveButton(s: AppState, modifier: GlanceModifier, small: Boolean, maxTextWidth: Float) {
    val sent = W.justSent(s)
    val bg = when {
        sent && small -> R.drawable.w_btn_green_s
        sent -> R.drawable.w_btn_green
        small -> R.drawable.w_btn_orange_s
        else -> R.drawable.w_btn_orange
    }
    Row(
        modifier.background(ImageProvider(bg)).clickable(actionRunCallback<ArrivedCallback>()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.wi_check, if (small) 13.dp else 15.dp, White)
        Spacer(GlanceModifier.width(if (small) 6.dp else 7.dp))
        Headline(if (sent) "C'est envoyé" else "Je suis bien arrivé·e", if (small) 13f else 14f, White, maxTextWidth)
    }
}

/** Le bouton SOS rond (ouvre le compte à rebours de 5 secondes). */
@Composable
private fun SosCircle(s: AppState, size: Dp, textSp: Float) {
    Box(
        GlanceModifier.size(size).background(ImageProvider(R.drawable.w_sos_circle)).clickable(actionStartActivity<SosActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        if (s.mySosActive) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Headline("SOS", textSp - 1.5f, White, size.value)
                Text("en cours", style = style(8.sp, White))
            }
        } else {
            Headline("SOS", textSp, White, size.value)
        }
    }
}

// ——— 1. Statut (4×2) ———
class StatusWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); StatusContent(s) }
    }
}

@Composable
internal fun StatusContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady()
    if (W.alert(s, m) != null) return AlertWide(s, m)
    val w = widthDp()
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_status))
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp).clickable(openApp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Ring(m.name, m.battery, 36f, W.ringColor(m, ORANGE), TRACK, Art.Fill.Orange, Dark)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Headline(m.name, 15f, Ink, w - 36 - 10 - 36 - 110)
                Text(W.meta(m), style = style(11.sp, Muted), maxLines = 1)
            }
            Spacer(GlanceModifier.width(8.dp))
            Row(
                GlanceModifier.height(22.dp).background(ImageProvider(R.drawable.w_pill_soft)).padding(start = 7.dp, end = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (m.arrived) PlaceIcon.icon(m.toPlace) else R.drawable.wi_pin, 12.dp, Soft)
                Spacer(GlanceModifier.width(4.dp))
                Text(W.place(m), style = style(11.sp, Soft, FontWeight.Medium), maxLines = 1)
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Trip(m)
    }
}

/** Le trajet : d'où elle est partie, où elle est arrivée, en combien de temps. */
@Composable
private fun Trip(m: MemberState) {
    if (m.fromPlace == null && m.toPlace == null) {
        Text(m.locationLabel?.let { "Près de $it" } ?: "En attente de nouvelles", style = style(11.sp, Muted), maxLines = 1)
        return
    }
    if (m.fromPlace == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Chip(R.drawable.w_chip_grad, 22.dp, PlaceIcon.icon(m.toPlace), 13.dp, Dark)
            Spacer(GlanceModifier.width(8.dp))
            Text("Arrivée à ${m.toPlace} à ${Fmt.time(m.toAt)}", style = style(11.sp, Ink, FontWeight.Medium), maxLines = 1)
        }
        return
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Chip(R.drawable.w_chip_line, 20.dp, PlaceIcon.icon(m.fromPlace), 12.dp, Muted)
        Spacer(GlanceModifier.width(6.dp))
        Box(GlanceModifier.defaultWeight().height(2.dp).background(ImageProvider(R.drawable.w_line_grad))) {}
        Spacer(GlanceModifier.width(6.dp))
        if (m.arrived) Chip(R.drawable.w_chip_grad, 22.dp, PlaceIcon.icon(m.toPlace), 13.dp, Dark)
        else Chip(R.drawable.w_chip_line, 20.dp, R.drawable.wi_pin, 12.dp, Muted)
    }
    Spacer(GlanceModifier.height(6.dp))
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${m.fromPlace} · ${Fmt.time(m.fromAt)}", style = style(11.sp, Muted), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        if (m.arrived) {
            Text("arrivée ${Fmt.time(m.toAt)}", style = style(11.sp, Ink, FontWeight.Medium), maxLines = 1)
            val min = (m.toAt - m.fromAt) / 60_000
            if (min in 1..600) Text(" · ${Fmt.duration(min)}", style = style(11.sp, Muted), maxLines = 1)
        } else {
            Text("en route…", style = style(11.sp, Muted), maxLines = 1)
        }
    }
}

/** Grande carte rouge quand l'autre envoie un SOS ou n'a presque plus de batterie. */
@Composable
private fun AlertWide(s: AppState, m: MemberState) {
    val w = widthDp()
    val sos = s.activeSos?.takeIf { it.from == m.id }
    Box(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_red)), contentAlignment = Alignment.TopEnd) {
        Image(ImageProvider(R.drawable.w_sos_rings), null, GlanceModifier.size(150.dp))
        Column(
            GlanceModifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp).clickable(openApp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(m.name, m.battery, 36f, WHITE, 0x4DFFFFFF, Art.Fill.Solid(WHITE), Red)
                Spacer(GlanceModifier.width(10.dp))
                Column {
                    Headline(m.name, 15f, White, w - 100)
                    Text(W.meta(m), style = style(11.sp, WhiteSoft), maxLines = 1)
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Headline(if (sos != null) "SOS envoyé à ${Fmt.time(sos.at)}" else "Batterie presque vide", 19f, White, w - 36, maxLines = 2)
            Spacer(GlanceModifier.height(2.dp))
            Text(
                if (sos != null) (sos.label?.let { "$it · " } ?: "") + "touche pour voir la carte"
                else "Son téléphone risque de s'éteindre bientôt",
                style = style(11.sp, WhiteSoft), maxLines = 1,
            )
        }
    }
}

// ——— 2. Actions rapides (4×1) ———
class ActionsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); ActionsContent(s) }
    }
}

@Composable
internal fun ActionsContent(s: AppState) {
    if (s.household == null) return NotReady(compact = true)
    val w = widthDp()
    Row(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_card)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArriveButton(s, GlanceModifier.defaultWeight().height(44.dp), small = false, maxTextWidth = w - 28 - 54 - 40)
        Spacer(GlanceModifier.width(10.dp))
        SosCircle(s, 44.dp, 12f)
    }
}

/** « Je suis bien arrivé·e » depuis un widget. */
class ArrivedCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Store.init(context)
        if (Store.current.household == null) {
            withContext(Dispatchers.Main) { Toast.makeText(context, "Ouvre Ancre pour le configurer", Toast.LENGTH_SHORT).show() }
            return
        }
        // Le bouton passe au vert tout de suite, avant même que le message parte.
        Store.update { it.copy(arrivedSentAt = System.currentTimeMillis()) }
        Widgets.refresh(context)
        Actions.arrivedNow(context)
    }
}

// ——— 3. Nous deux (4×2) ———
class DuoWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); DuoContent(s, Battery.read(context).first) }
    }
}

@Composable
internal fun DuoContent(s: AppState, myBattery: Int?) {
    val m = W.partner(s) ?: return NotReady()
    val w = widthDp()
    val alert = W.alert(s, m)
    val me = s.me
    Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_card)).padding(horizontal = 16.dp, vertical = 14.dp)) {
        PersonRow(
            ring = { Ring(m.name, m.battery, 32f, W.ringColor(m, ORANGE), TRACK, Art.Fill.Orange, Dark) },
            title = m.name + where(m),
            sub = alert ?: W.since(m), alert = alert != null,
            icon = when {
                alert != null && W.isSos(s, m) -> R.drawable.wi_pin
                alert != null -> R.drawable.wi_batt
                m.arrived -> PlaceIcon.icon(m.toPlace)
                else -> R.drawable.wi_pin
            },
            battery = m.battery,
        )
        Spacer(GlanceModifier.defaultWeight())
        PersonRow(
            ring = { Ring(s.myName, myBattery, 32f, GREEN, TRACK, Art.Fill.Solid(0xFF36231A.toInt()), Soft) },
            title = "Toi" + where(me),
            sub = W.since(me, none = "pas de trajet en cours"), alert = false,
            icon = if (me.arrived) PlaceIcon.icon(me.toPlace) else R.drawable.wi_pin,
            battery = myBattery,
        )
        Spacer(GlanceModifier.defaultWeight())
        ArriveButton(s, GlanceModifier.fillMaxWidth().height(32.dp), small = true, maxTextWidth = w - 32 - 40)
    }
}

private fun where(m: MemberState) = when {
    m.arrived -> " · ${m.toPlace}"
    m.fromPlace != null -> " · en route"
    else -> ""
}

@Composable
private fun PersonRow(ring: @Composable () -> Unit, title: String, sub: String, alert: Boolean, icon: Int, battery: Int?) {
    Row(GlanceModifier.fillMaxWidth().clickable(openApp), verticalAlignment = Alignment.CenterVertically) {
        ring()
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(title, style = style(13.sp, Ink, FontWeight.Medium), maxLines = 1)
            Text(sub, style = style(11.sp, if (alert) Color(0xFFFF6B75) else Muted, if (alert) FontWeight.Medium else FontWeight.Normal), maxLines = 1)
        }
        Chip(R.drawable.w_chip_soft, 22.dp, icon, 13.dp, Soft)
        Text(W.battery(battery), style = style(12.sp, Ink, FontWeight.Medium, end = true), maxLines = 1, modifier = GlanceModifier.width(42.dp))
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
    Box(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_card)).clickable(actionStartActivity<SosActivity>()),
        contentAlignment = Alignment.Center,
    ) { SosCircle(s, 46.dp, 12.5f) }
}

// ——— 5. Mini (2×1) ———
class MiniWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); MiniContent(s) }
    }
}

@Composable
internal fun MiniContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady(R.drawable.w_bg_orange, compact = true, onDark = false)
    val w = widthDp()
    val alert = W.alert(s, m) != null
    val sos = W.isSos(s, m)
    val fg = if (alert) White else Dark
    Box(
        GlanceModifier.fillMaxSize().background(ImageProvider(if (alert) R.drawable.w_bg_red else R.drawable.w_bg_orange)),
        contentAlignment = Alignment.BottomEnd,
    ) {
        if (!alert) Image(ImageProvider(PlaceIcon.mark(if (m.arrived) m.toPlace else null)), null, GlanceModifier.size(46.dp))
        Row(
            GlanceModifier.fillMaxSize().padding(horizontal = 14.dp).clickable(openApp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = when {
                sos -> R.drawable.wi_pin
                alert -> R.drawable.wi_batt
                m.arrived -> PlaceIcon.icon(m.toPlace)
                else -> R.drawable.wi_pin
            }
            Chip(R.drawable.w_chip_white, 30.dp, icon, 16.dp, if (alert) Red else Dark)
            Spacer(GlanceModifier.width(10.dp))
            Column {
                Headline(if (sos) "SOS !" else if (alert) "Batterie !" else W.place(m), 15.5f, fg, w - 14 - 30 - 10 - 14)
                val time = when {
                    m.arrived -> Fmt.time(m.toAt)
                    m.fromPlace != null -> Fmt.time(m.fromAt)
                    else -> null
                }
                Text(
                    listOfNotNull(m.name, time, W.battery(m.battery)).joinToString(" · "),
                    style = style(10.5.sp, if (alert) WhiteSoft else DarkSoft, FontWeight.Medium), maxLines = 1,
                )
            }
        }
    }
}

// ——— 6. En grand (2×2) ———
class BigWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); BigContent(s) }
    }
}

@Composable
internal fun BigContent(s: AppState) {
    val m = W.partner(s) ?: return NotReady(R.drawable.w_bg_orange, compact = true, onDark = false)
    if (W.alert(s, m) != null) return BigAlert(s, m)
    val w = widthDp()
    Box(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_orange)), contentAlignment = Alignment.BottomEnd) {
        Image(ImageProvider(PlaceIcon.mark(if (m.arrived) m.toPlace else null)), null, GlanceModifier.size(100.dp))
        Column(GlanceModifier.fillMaxSize().padding(16.dp).clickable(openApp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ring(m.name, m.battery, 30f, WHITE, 0x59FFFFFF, Art.Fill.Solid(WHITE), Dark)
                Spacer(GlanceModifier.defaultWeight())
                Box(
                    GlanceModifier.height(20.dp).background(ImageProvider(R.drawable.w_pill_white)).padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(W.battery(m.battery), style = style(11.sp, Dark, FontWeight.Medium)) }
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(
                when {
                    m.arrived -> "${m.name} est à"
                    m.fromPlace != null -> "${m.name} est"
                    else -> m.name
                },
                style = style(11.sp, DarkSoft, FontWeight.Medium), maxLines = 1,
            )
            Headline(W.place(m), 25f, Dark, w - 32, maxLines = 2)
            Spacer(GlanceModifier.height(2.dp))
            Text(W.since(m), style = style(11.sp, DarkSoft, FontWeight.Medium), maxLines = 1)
        }
    }
}

@Composable
private fun BigAlert(s: AppState, m: MemberState) {
    val w = widthDp()
    val sos = s.activeSos?.takeIf { it.from == m.id }
    Box(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_red)), contentAlignment = Alignment.TopEnd) {
        if (sos != null) Image(ImageProvider(R.drawable.w_sos_rings), null, GlanceModifier.size(120.dp))
        else Image(ImageProvider(R.drawable.wm_batt), null, GlanceModifier.size(96.dp))
        Column(GlanceModifier.fillMaxSize().padding(16.dp).clickable(openApp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ring(m.name, m.battery, 30f, WHITE, 0x4DFFFFFF, Art.Fill.Solid(WHITE), Red)
                Spacer(GlanceModifier.defaultWeight())
                Box(
                    GlanceModifier.height(20.dp).background(ImageProvider(R.drawable.w_pill_white_solid)).padding(horizontal = 7.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(W.battery(m.battery), style = style(11.sp, Red, FontWeight.Medium)) }
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(m.name, style = style(11.sp, WhiteSoft, FontWeight.Medium), maxLines = 1)
            Headline(if (sos != null) "SOS !" else "Batterie presque vide", 18f, White, w - 32, maxLines = 3)
            if (sos != null) {
                Text(
                    "à ${Fmt.time(sos.at)}" + (sos.label?.let { " · $it" } ?: ""),
                    style = style(11.sp, WhiteSoft), maxLines = 2,
                )
            }
        }
    }
}

// ——— 7. Bien arrivé·e (1×1) ———
class ArrivedWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent { val s by Store.state.collectAsState(); ArrivedContent(s) }
    }
}

@Composable
internal fun ArrivedContent(s: AppState) {
    val sent = W.justSent(s)
    Box(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.w_bg_card)).clickable(actionRunCallback<ArrivedCallback>()),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            GlanceModifier.size(46.dp).background(ImageProvider(if (sent) R.drawable.w_ok_circle else R.drawable.w_arr_circle)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(R.drawable.wi_check),
                if (sent) "C'est envoyé" else "Je suis bien arrivé·e",
                GlanceModifier.size(20.dp),
                colorFilter = ColorFilter.tint(ColorProvider(White)),
            )
        }
    }
}

// ——— Récepteurs déclarés dans le manifeste ———
class StatusWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = StatusWidget() }
class ActionsWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ActionsWidget() }
class DuoWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = DuoWidget() }
class SosWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = SosWidget() }
class MiniWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = MiniWidget() }
class BigWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = BigWidget() }
class ArrivedWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = ArrivedWidget() }

/** Redessine les widgets plus tard (pour que le vert « envoyé » s'en aille). */
class WidgetRefreshWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        Widgets.refresh(applicationContext)
        return Result.success()
    }
}

object Widgets {
    /** Combien de temps les boutons restent verts après « Bien arrivé·e ». */
    const val SENT_MS = 60_000L

    /** Les widgets proposés dans l'app (Réglages), dans l'ordre des maquettes. */
    data class Kind(val title: String, val size: String, val receiver: Class<*>, val widget: () -> GlanceAppWidget)

    val all = listOf(
        Kind("Statut", "4×2", StatusWidgetReceiver::class.java) { StatusWidget() },
        Kind("Actions rapides", "4×1", ActionsWidgetReceiver::class.java) { ActionsWidget() },
        Kind("Nous deux", "4×2", DuoWidgetReceiver::class.java) { DuoWidget() },
        Kind("Bouton SOS", "1×1", SosWidgetReceiver::class.java) { SosWidget() },
        Kind("Bien arrivé·e", "1×1", ArrivedWidgetReceiver::class.java) { ArrivedWidget() },
        Kind("Mini", "2×1", MiniWidgetReceiver::class.java) { MiniWidget() },
        Kind("En grand", "2×2", BigWidgetReceiver::class.java) { BigWidget() },
    )

    /** Redessine tous les widgets posés (sans effet s'il n'y en a aucun). */
    suspend fun refresh(ctx: Context) {
        for (k in all) runCatching { k.widget().updateAll(ctx) }
    }

    /** Redessine les widgets dans [delayMs] millisecondes. */
    fun refreshLater(ctx: Context, delayMs: Long) {
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "widgets-refresh", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build(),
            )
        }
    }
}
