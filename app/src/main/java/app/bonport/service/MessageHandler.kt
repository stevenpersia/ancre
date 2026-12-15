package app.bonport.service

import android.content.Context
import androidx.core.app.NotificationCompat
import app.bonport.Actions
import app.bonport.Fmt
import app.bonport.Notifier
import app.bonport.SosAlarm
import app.bonport.data.AppJson
import app.bonport.data.Crypto
import app.bonport.data.Household
import app.bonport.data.MemberState
import app.bonport.data.Msg
import app.bonport.data.MsgType
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.net.NtfyEvent

/** Traite un message reçu du relais : met à jour l'état et prévient l'utilisateur. */
object MessageHandler {
    private const val MIN = 60_000L

    fun onEvent(ctx: Context, h: Household, ev: NtfyEvent) {
        val s = Store.current
        if (ev.id in s.seenIds) return
        Store.update {
            it.copy(seenIds = (it.seenIds + ev.id).takeLast(300), lastMsgTime = maxOf(it.lastMsgTime, ev.time))
        }
        val plain = Crypto.decrypt(h.key, ev.message ?: return) ?: return
        val msg = runCatching { AppJson.decodeFromString(Msg.serializer(), plain) }.getOrNull() ?: return
        if (msg.from == s.myId) return
        handle(ctx, msg)
    }

    private fun handle(ctx: Context, m: Msg) {
        val now = System.currentTimeMillis()
        val age = now - m.at
        val known = Store.current.members.containsKey(m.from)
        updateMember(m) { it }

        val notifId = { kind: String -> Notifier.idFor(m.from, kind) }
        val late = if (age > 15 * MIN) " (${Fmt.ago(m.at)})" else ""

        when (m.type) {
            MsgType.HELLO -> {
                if (!known) {
                    Store.log(m.name, "👋 a rejoint le foyer", m.at)
                    Notifier.event(ctx, Notifier.CH_INFO, notifId("hello"), "Ancre", "👋 ${m.name} a rejoint votre foyer")
                }
                // On se présente et on lui transmet les lieux.
                Actions.broadcastPlaces(ctx)
            }

            MsgType.PLACES, MsgType.STATUS -> {
                if (!known) Store.log(m.name, "👋 est dans le foyer", m.at)
                val incoming = m.places
                if (m.type == MsgType.PLACES && incoming != null && (m.placesUpdatedAt ?: 0) > Store.current.placesUpdatedAt) {
                    Store.update { it.copy(places = incoming, placesUpdatedAt = m.placesUpdatedAt ?: now) }
                    Geofences.sync(ctx)
                }
            }

            MsgType.GEO -> {
                val text = if (m.transition == "enter") "✅ Arrivée : ${m.placeName}" else "🚗 Départ : ${m.placeName}"
                updateMember(m) {
                    if (m.at < maxOf(it.fromAt, it.toAt)) return@updateMember it
                    val moved = if (m.transition == "enter") it.copy(toPlace = m.placeName, toAt = m.at)
                    else it.copy(fromPlace = m.placeName, fromAt = m.at, toPlace = null, toAt = 0)
                    moved.copy(lastEvent = text, lastEventAt = m.at)
                }
                Store.log(m.name, text, m.at)
                Notifier.event(
                    ctx, Notifier.CH_PLACES, notifId("geo"), m.name,
                    "$text à ${Fmt.time(m.at)}$late", m.lat, m.lng, m.name,
                )
            }

            MsgType.ARRIVED -> {
                val text = "👍 Bien arrivé·e" + (m.label?.let { " ($it)" } ?: "")
                updateMember(m) { it.copy(lastEvent = text, lastEventAt = m.at) }
                withLocation(m)
                Store.log(m.name, text, m.at)
                Notifier.event(ctx, Notifier.CH_PLACES, notifId("geo"), m.name, "$text à ${Fmt.time(m.at)}$late", m.lat, m.lng, m.name)
            }

            MsgType.BATTERY -> {
                val text = when (m.level) {
                    "critical" -> "🪫 Batterie presque vide : ${m.battery} %. Le téléphone va bientôt s'éteindre."
                    "charging" -> "🔌 Téléphone en charge (${m.battery} %)"
                    else -> "🔋 Batterie faible : ${m.battery} %"
                }
                Store.log(m.name, text, m.at)
                Notifier.event(
                    ctx, if (m.level == "charging") Notifier.CH_INFO else Notifier.CH_BATTERY,
                    notifId("battery"), m.name, text + late,
                )
            }

            MsgType.LOCATE -> {
                if (m.to != null && m.to != Store.current.myId) return
                if (age > 10 * MIN) return // demande périmée
                if (Store.current.settings.autoShareLocation) {
                    Actions.shareLocation(ctx, m.from)
                    Store.log(m.name, "📍 a demandé ta position (envoyée)", m.at)
                    Notifier.event(ctx, Notifier.CH_INFO, notifId("locate"), "Ancre", "📍 ${m.name} a demandé où tu es : position envoyée")
                } else {
                    Store.log(m.name, "📍 a demandé ta position", m.at)
                    Notifier.event(
                        ctx, Notifier.CH_LOCATION, notifId("locate"), m.name, "📍 ${m.name} demande où tu es",
                        extraAction = NotificationCompat.Action(
                            0, "Envoyer ma position",
                            Notifier.action(ctx, notifId("share"), ActionReceiver.SHARE_LOCATION, m.from),
                        ),
                    )
                }
            }

            MsgType.LOCATION -> {
                withLocation(m)
                val sos = Store.current.activeSos
                if (sos != null && sos.from == m.from && m.lat != null) {
                    Store.update { it.copy(activeSos = sos.copy(lat = m.lat, lng = m.lng, label = m.label)) }
                    if (age < 30 * MIN) Notifier.sos(ctx, m.name, sosText(m.label, m.acc), m.lat, m.lng)
                    return
                }
                if (m.to != null && m.to != Store.current.myId) return
                val text = "📍 ${m.label ?: "position"}" + accuracy(m.acc) + " · ${Fmt.ago(m.fixAt ?: m.at)}"
                Store.log(m.name, text, m.at)
                Notifier.event(ctx, Notifier.CH_LOCATION, notifId("location"), m.name, text, m.lat, m.lng, m.name)
            }

            MsgType.SOS -> {
                Store.log(m.name, "🚨 SOS", m.at)
                if (age > 30 * MIN) {
                    Notifier.event(ctx, Notifier.CH_SOS, notifId("sos-old"), "🚨 SOS de ${m.name}", "Envoyé ${Fmt.ago(m.at)}. Appelle-la/le !")
                    return
                }
                Store.update { it.copy(activeSos = Actions.sosFrom(m.from, m.name, m.at, m.lat, m.lng, m.label)) }
                SosAlarm.start(ctx)
                Notifier.sos(ctx, m.name, sosText(m.label, m.acc), m.lat, m.lng)
            }

            MsgType.SOS_END -> {
                Store.log(m.name, "✅ SOS annulé : tout va bien", m.at)
                if (Store.current.activeSos?.from == m.from) {
                    SosAlarm.stop()
                    Notifier.cancel(ctx, Notifier.ID_SOS)
                    Store.update { it.copy(activeSos = null) }
                }
                Notifier.event(ctx, Notifier.CH_SOS, notifId("sos-seen"), m.name, "✅ Alerte SOS annulée : tout va bien")
            }

            MsgType.TEST -> {
                Store.log(m.name, "🔔 test reçu", m.at)
                Notifier.event(ctx, Notifier.CH_PLACES, notifId("test"), m.name, "🔔 Test : les alertes de ${m.name} arrivent bien sur ce téléphone.")
            }
        }
    }

    private fun sosText(label: String?, acc: Float?) =
        if (label != null) "Position : $label${accuracy(acc)}. Appelle-la/le !" else "Position en cours de récupération… Appelle-la/le !"

    private fun accuracy(acc: Float?) = acc?.let { " (±${Fmt.distance(it)})" } ?: ""

    private fun withLocation(m: Msg) {
        if (m.lat == null || m.lng == null) return
        updateMember(m) {
            it.copy(lat = m.lat, lng = m.lng, accuracy = m.acc, locationAt = m.fixAt ?: m.at, locationLabel = m.label)
        }
    }

    private fun updateMember(m: Msg, f: (MemberState) -> MemberState) = Store.update { s ->
        val old = s.members[m.from] ?: MemberState(m.from, m.name)
        var next = old.copy(name = m.name, lastSeenAt = maxOf(old.lastSeenAt, m.at))
        if (m.at >= old.lastSeenAt && m.battery != null) next = next.copy(battery = m.battery, charging = m.charging)
        next = f(next)
        s.copy(members = s.members + (m.from to next))
    }
}

