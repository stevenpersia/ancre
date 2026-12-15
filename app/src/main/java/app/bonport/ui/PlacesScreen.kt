@file:OptIn(ExperimentalLayoutApi::class)

package app.bonport.ui

import android.Manifest
import android.location.Geocoder
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.Actions
import app.bonport.Fmt
import app.bonport.Places
import app.bonport.data.AppState
import app.bonport.data.MemberState
import app.bonport.data.Place
import app.bonport.data.Runtime
import app.bonport.data.Store
import app.bonport.data.arrived
import app.bonport.geo.LocationHelper
import app.bonport.geo.Perms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val Suggestions = listOf("Maison", "École", "Travail", "Crèche", "Sport")

/** Icône selon le nom du lieu. */
private fun iconFor(name: String): ImageVector =
    if (name.lowercase().let { "maison" in it || "chez" in it || "appart" in it }) Icons.Filled.Home else Icons.Filled.Place

@Composable
fun PlacesScreen(s: AppState, modifier: Modifier, openSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val geofences by Runtime.geofencesActive.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Place?>(null) }
    var deleting by remember { mutableStateOf<Place?>(null) }
    val newPlace = { name: String -> editing = Place(id = Store.newId(), name = name, lat = 0.0, lng = 0.0) }

    editing?.let { place ->
        BackHandler { editing = null }
        PlaceEditor(
            place, s, modifier,
            onDismiss = { editing = null },
            onDelete = if (s.places.any { it.id == place.id }) ({ deleting = place }) else null,
        ) { saved ->
            val list = Store.current.places
            Actions.savePlaces(ctx, if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved)
            editing = null
        }
        deleting?.let { p -> DeleteDialog(p, onDone = { deleting = null; editing = null }, onCancel = { deleting = null }) }
        return
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Partagés entre vos téléphones. Chacun prévient l'autre en arrivant ou en partant.",
                    fontSize = 14.sp, color = Ancre.Muted,
                )
            }
            if (geofences == false && s.places.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFFFF0D6))
                            .clickable(onClick = openSettings).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Filled.Warning, null, tint = Ancre.OrangeText)
                        Column(Modifier.weight(1f)) {
                            Text("Lieux non surveillés sur ce téléphone", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Il manque l'autorisation de localisation « Toujours ».", fontSize = 13.sp, color = Ancre.Muted)
                        }
                        Text("Régler", color = Ancre.OrangeText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }

            if (s.places.isEmpty()) {
                item { EmptyPlaces(newPlace) }
            }

            items(s.places, key = { it.id }) { p ->
                PlaceCard(p, s, onOpen = { editing = p })
            }

            val missing = Suggestions.take(3).filter { n -> s.places.none { it.name.equals(n, ignoreCase = true) } }
            if (s.places.isNotEmpty() && missing.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ajouter aussi", fontSize = 13.sp, color = Ancre.Muted)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            missing.forEach { n ->
                                OutlinedButton(
                                    onClick = { newPlace(n) }, shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.5.dp, Ancre.Line), contentPadding = PaddingValues(horizontal = 14.dp),
                                ) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp), tint = Ancre.Ink)
                                    Spacer(Modifier.size(4.dp))
                                    Text(n, color = Ancre.Ink)
                                }
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { newPlace("") },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Ajouter un lieu", fontWeight = FontWeight.SemiBold) },
            containerColor = Ancre.Orange,
            contentColor = Ancre.Ink,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        )
    }
}

@Composable
private fun EmptyPlaces(onAdd: (String) -> Unit) {
    AncreCard(padding = 22.dp) {
        IconBadge(Icons.Filled.LocationOn, Ancre.OrangeSoft, Ancre.OrangeText, 52.dp)
        Text("Aucun lieu pour l'instant", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ajoute les endroits où vous allez souvent. Ancre préviendra l'autre quand tu y arrives ou en pars, sans rien faire.",
            fontSize = 14.sp, color = Ancre.Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Suggestions.take(3).forEach { n ->
                Button(
                    onClick = { onAdd(n) }, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.OrangeSoft, contentColor = Ancre.Ink),
                    contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.weight(1f),
                ) { Text(n, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun PlaceCard(p: Place, s: AppState, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    // Qui est là en ce moment ?
    val here = (s.others + s.me).filter { it.arrived && it.toPlace == p.name }
    AncreCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(iconFor(p.name), if (here.isNotEmpty()) Ancre.Orange else Ancre.OrangeSoft, if (here.isNotEmpty()) Ancre.Ink else Ancre.OrangeText)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Rayon ${p.radius} m · ${whoText(p, s)}", fontSize = 13.sp, color = Ancre.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.KeyboardArrowRight, "Modifier", tint = Ancre.Muted)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            here.forEach { m -> Pill(presence(m, s), Ancre.Orange, Ancre.Ink, dot = Color.White) }
            AlertPill("Arrivée", p.notifyEnter)
            AlertPill("Départ", p.notifyExit)
            Box(
                Modifier.clip(RoundedCornerShape(999.dp)).clickable { ctx.startActivity(Places.mapIntent(p.lat, p.lng, p.name)) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) { Text("Voir sur la carte", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ancre.OrangeText) }
        }
    }
}

private fun presence(m: MemberState, s: AppState): String =
    (if (m.id == s.myId) "Tu es ici" else "${m.name} est ici") + " depuis ${Fmt.time(m.toAt)}"

@Composable
private fun AlertPill(label: String, on: Boolean) {
    if (on) Pill(label, Ancre.OrangeSoft, Ancre.Ink)
    else Pill("Sans alerte de ${label.lowercase()}", Ancre.Cream, Ancre.Muted)
}

@Composable
private fun DeleteDialog(p: Place, onDone: () -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Supprimer « ${p.name} » ?") },
        text = { Text("Le lieu sera aussi supprimé sur l'autre téléphone.") },
        confirmButton = {
            Button(
                onClick = { Actions.savePlaces(ctx, Store.current.places.filter { it.id != p.id }); onDone() },
                colors = ButtonDefaults.buttonColors(containerColor = Ancre.RedBorder, contentColor = Color.White),
            ) { Text("Supprimer") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Garder") } },
    )
}

private fun whoText(p: Place, s: AppState): String =
    if (p.members.isEmpty()) "pour vous deux"
    else "pour " + p.members.joinToString(" et ") { id -> if (id == s.myId) "toi" else s.members[id]?.name ?: "?" }

private data class Found(val label: String, val lat: Double, val lng: Double)

@Composable
internal fun PlaceEditor(
    initial: Place,
    s: AppState,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onSave: (Place) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val hasPosition = p.lat != 0.0 || p.lng != 0.0
    val partner = s.others.firstOrNull()?.name ?: "Marie"

    fun useCurrent() {
        busy = true
        scope.launch {
            val loc = LocationHelper.current(ctx)
            busy = false
            if (loc == null) {
                Toast.makeText(ctx, "Position introuvable : la localisation est-elle activée ?", Toast.LENGTH_LONG).show()
            } else {
                p = p.copy(lat = loc.latitude, lng = loc.longitude)
                chosen = "Ta position actuelle (à ${Fmt.distance(loc.accuracy)} près)"
                results = emptyList()
            }
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Perms.fine(ctx)) useCurrent()
    }

    fun search() {
        if (query.isBlank()) return
        busy = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    @Suppress("DEPRECATION")
                    Geocoder(ctx, Locale.FRANCE).getFromLocationName(query, 5).orEmpty().map { a ->
                        Found((0..a.maxAddressLineIndex).joinToString(", ") { a.getAddressLine(it) }, a.latitude, a.longitude)
                    }
                }.getOrDefault(emptyList())
            }
            busy = false
            results = found
            if (found.isEmpty()) Toast.makeText(ctx, "Adresse introuvable", Toast.LENGTH_SHORT).show()
        }
    }

    val chip = FilterChipDefaults.filterChipColors(
        selectedContainerColor = Ancre.Orange, selectedLabelColor = Ancre.Ink, containerColor = Color.White,
    )

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (onDelete == null) "Nouveau lieu" else "Modifier le lieu", style = MaterialTheme.typography.headlineSmall)

            SectionTitle("Nom")
            AncreCard {
                OutlinedTextField(
                    value = p.name, onValueChange = { p = p.copy(name = it) },
                    label = { Text("Nom du lieu") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Suggestions.forEach { n ->
                        FilterChip(selected = p.name == n, onClick = { p = p.copy(name = n) }, label = { Text(n) }, colors = chip)
                    }
                }
            }

            SectionTitle("Où se trouve-t-il ?")
            AncreCard {
                Button(
                    onClick = {
                        if (Perms.fine(ctx)) useCurrent()
                        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.Ink, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Filled.LocationOn, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("J'y suis : utiliser ma position", fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    label = { Text("…ou chercher une adresse") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = { IconButton(onClick = { search() }) { Icon(Icons.Filled.Search, "Chercher") } },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = Ancre.Orange, strokeWidth = 3.dp)
                results.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable { p = p.copy(lat = r.lat, lng = r.lng); chosen = r.label; results = emptyList() }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.Place, null, tint = Ancre.Muted, modifier = Modifier.size(20.dp))
                        Text(r.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
                if (hasPosition) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ancre.OrangeSoft).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Filled.CheckCircle, null, tint = Ancre.OrangeText)
                        Column(Modifier.weight(1f)) {
                            Text("Position choisie", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                chosen ?: "%.5f, %.5f".format(Locale.FRANCE, p.lat, p.lng),
                                fontSize = 12.sp, color = Ancre.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { ctx.startActivity(Places.mapIntent(p.lat, p.lng, p.name.ifBlank { "Lieu" })) }) {
                            Text("Vérifier", color = Ancre.OrangeText, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            SectionTitle("Zone")
            AncreCard(spacing = 4.dp) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${p.radius} m", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 28.sp, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            p.radius < 150 -> "précis"
                            p.radius <= 250 -> "conseillé"
                            else -> "large et fiable"
                        },
                        fontSize = 13.sp, color = Ancre.Muted,
                    )
                }
                Slider(
                    value = p.radius.toFloat(), onValueChange = { p = p.copy(radius = (it / 25).toInt() * 25) },
                    valueRange = 100f..500f,
                    colors = SliderDefaults.colors(thumbColor = Ancre.Orange, activeTrackColor = Ancre.Orange, inactiveTrackColor = Ancre.Line),
                )
                Text(
                    "150 m convient à la plupart des lieux. Plus grand = plus fiable, mais prévient un peu plus tôt.",
                    fontSize = 13.sp, color = Ancre.Muted,
                )
            }

            SectionTitle("Pour qui ?")
            AncreCard {
                val everyone = listOf(s.myId to "Toi") + s.others.map { it.id to it.name }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = p.members.isEmpty(), onClick = { p = p.copy(members = emptyList()) }, label = { Text("Vous deux") }, colors = chip)
                    everyone.forEach { (id, name) ->
                        FilterChip(
                            selected = id in p.members,
                            onClick = {
                                val next = if (id in p.members) p.members - id else p.members + id
                                p = p.copy(members = if (next.size == everyone.size) emptyList() else next)
                            },
                            label = { Text(name) },
                            colors = chip,
                        )
                    }
                }
                Text("Seules ces personnes préviennent en arrivant ou en partant d'ici.", fontSize = 13.sp, color = Ancre.Muted)
            }

            SectionTitle("Alertes")
            AncreCard(spacing = 6.dp) {
                val where = p.name.ifBlank { "…" }
                SwitchRow("Prévenir à l'arrivée", "« $partner est arrivé·e à $where »", p.notifyEnter) { p = p.copy(notifyEnter = it) }
                SwitchRow("Prévenir au départ", "« $partner a quitté $where »", p.notifyExit) { p = p.copy(notifyExit = it) }
            }

            if (onDelete != null) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Supprimer ce lieu", color = Ancre.Red, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Barre du bas, toujours visible
        Column(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp)) {
            if (!hasPosition || p.name.isBlank()) {
                Text(
                    if (p.name.isBlank()) "Donne un nom au lieu." else "Choisis où se trouve le lieu.",
                    fontSize = 13.sp, color = Ancre.Muted, modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onDismiss, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.5.dp, Ancre.Line),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text("Annuler", color = Ancre.Ink) }
                Button(
                    onClick = { onSave(p.copy(name = p.name.trim())) },
                    enabled = p.name.isNotBlank() && hasPosition,
                    colors = ButtonDefaults.buttonColors(containerColor = Ancre.Orange, contentColor = Ancre.Ink),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text("Enregistrer", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
internal fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            sub?.let { Text(it, fontSize = 13.sp, color = Ancre.Muted) }
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Ancre.Orange, checkedThumbColor = Color.White, checkedBorderColor = Ancre.Orange),
        )
    }
}
