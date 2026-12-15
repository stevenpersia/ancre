@file:OptIn(ExperimentalLayoutApi::class)

package app.bonport.ui

import android.Manifest
import android.location.Geocoder
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.bonport.Actions
import app.bonport.Places
import app.bonport.data.AppState
import app.bonport.data.Place
import app.bonport.data.Store
import app.bonport.geo.LocationHelper
import app.bonport.geo.Perms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun PlacesScreen(s: AppState, modifier: Modifier) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Place?>(null) }
    var deleting by remember { mutableStateOf<Place?>(null) }

    editing?.let { place ->
        BackHandler { editing = null }
        PlaceEditor(place, s, modifier, onDismiss = { editing = null }) { saved ->
            val list = Store.current.places
            Actions.savePlaces(ctx, if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it } else list + saved)
            editing = null
        }
        return
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Les lieux sont partagés entre vos téléphones. Chacun prévient l'autre en y arrivant ou en en partant.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(s.places, key = { it.id }) { p ->
                Card(Modifier.fillMaxWidth().clickable { editing = p }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text("Rayon ${p.radius} m · " + whoText(p, s), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            listOfNotNull("arrivée".takeIf { p.notifyEnter }, "départ".takeIf { p.notifyExit })
                                .joinToString(" et ").ifEmpty { "aucune alerte" }.replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { ctx.startActivity(Places.mapIntent(p.lat, p.lng, p.name)) }) { Text("Carte") }
                            TextButton(onClick = { editing = p }) { Text("Modifier") }
                            TextButton(onClick = { deleting = p }) { Text("Supprimer") }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { editing = Place(id = Store.newId(), name = "", lat = 0.0, lng = 0.0) },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Ajouter un lieu") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${p.name} » ?") },
            text = { Text("Le lieu sera aussi supprimé sur l'autre téléphone.") },
            confirmButton = {
                Button(onClick = {
                    Actions.savePlaces(ctx, Store.current.places.filter { it.id != p.id })
                    deleting = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } },
        )
    }
}

private fun whoText(p: Place, s: AppState): String =
    if (p.members.isEmpty()) "pour tout le monde"
    else "pour " + p.members.joinToString(", ") { id -> if (id == s.myId) s.myName else s.members[id]?.name ?: "?" }

private data class Found(val label: String, val lat: Double, val lng: Double)

@Composable
internal fun PlaceEditor(initial: Place, s: AppState, modifier: Modifier = Modifier, onDismiss: () -> Unit, onSave: (Place) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val hasPosition = p.lat != 0.0 || p.lng != 0.0

    fun useCurrent() {
        busy = true
        scope.launch {
            val loc = LocationHelper.current(ctx)
            busy = false
            if (loc == null) Toast.makeText(ctx, "Position introuvable : la localisation est-elle activée ?", Toast.LENGTH_LONG).show()
            else p = p.copy(lat = loc.latitude, lng = loc.longitude)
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

        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(if (initial.name.isEmpty()) "Nouveau lieu" else "Modifier le lieu", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = p.name, onValueChange = { p = p.copy(name = it) },
                label = { Text("Nom") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Maison", "École", "Travail", "Crèche", "Sport").forEach { n ->
                    FilterChip(selected = p.name == n, onClick = { p = p.copy(name = n) }, label = { Text(n) })
                }
            }
            HorizontalDivider()
            Text("Où ?", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = {
                    if (Perms.fine(ctx)) useCurrent()
                    else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("📍 Utiliser ma position actuelle") }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("…ou chercher une adresse") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }),
                trailingIcon = { IconButton(onClick = { search() }) { Icon(Icons.Filled.Search, "Chercher") } },
                modifier = Modifier.fillMaxWidth(),
            )
            if (busy) CircularProgressIndicator()
            results.forEach { r ->
                Text(
                    "• ${r.label}",
                    modifier = Modifier.fillMaxWidth().clickable { p = p.copy(lat = r.lat, lng = r.lng); results = emptyList() }.padding(vertical = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (hasPosition) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "✅ Position choisie (%.5f, %.5f)".format(Locale.FRANCE, p.lat, p.lng),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { ctx.startActivity(Places.mapIntent(p.lat, p.lng, p.name.ifBlank { "Lieu" })) }) { Text("Vérifier") }
                }
            }
            HorizontalDivider()
            Text("Rayon : ${p.radius} m", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = p.radius.toFloat(), onValueChange = { p = p.copy(radius = (it / 25).toInt() * 25) },
                valueRange = 100f..500f,
            )
            Text("150 m convient à la plupart des lieux. Plus grand = plus fiable, mais prévient un peu plus tôt.", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("Pour qui ?", style = MaterialTheme.typography.titleSmall)
            val everyone = listOf(s.myId to s.myName) + s.others.map { it.id to it.name }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = p.members.isEmpty(), onClick = { p = p.copy(members = emptyList()) }, label = { Text("Tout le monde") })
                everyone.forEach { (id, name) ->
                    FilterChip(
                        selected = id in p.members,
                        onClick = {
                            val next = if (id in p.members) p.members - id else p.members + id
                            p = p.copy(members = if (next.size == everyone.size) emptyList() else next)
                        },
                        label = { Text(name) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Prévenir à l'arrivée", Modifier.weight(1f))
                Switch(checked = p.notifyEnter, onCheckedChange = { p = p.copy(notifyEnter = it) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Prévenir au départ", Modifier.weight(1f))
                Switch(checked = p.notifyExit, onCheckedChange = { p = p.copy(notifyExit = it) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Annuler") }
                Button(
                    onClick = { onSave(p.copy(name = p.name.trim())) },
                    enabled = p.name.isNotBlank() && hasPosition,
                    modifier = Modifier.weight(1f),
                ) { Text("Enregistrer") }
            }
            if (!hasPosition) Text("Choisis d'abord où se trouve le lieu.", style = MaterialTheme.typography.bodySmall)
        }
}
