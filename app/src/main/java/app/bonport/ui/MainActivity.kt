@file:OptIn(ExperimentalMaterial3Api::class)

package app.bonport.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bonport.data.AppState
import app.bonport.data.Store
import app.bonport.geo.Geofences
import app.bonport.service.LinkService
import app.bonport.update.Updater

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        if (Store.current.household != null) {
            LinkService.start(this)
            Geofences.sync(this)
        }
        Updater.checkIfStale(this)
        setContent { AncreTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        Updater.appVisible = true
    }

    override fun onPause() {
        Updater.appVisible = false
        super.onPause()
    }
}

@Composable
fun Root() {
    val s by Store.state.collectAsStateWithLifecycle()
    if (s.myName.isBlank() || s.household == null) {
        OnboardingScreen(s)
    } else {
        MainScaffold(s)
    }
}

@Composable
fun MainScaffold(s: AppState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val titles = listOf("Ancre", "Nos lieux", "Journal", "Réglages")
    Scaffold(
        topBar = { if (tab != 0) TopAppBar(title = { Text(titles[tab], style = androidx.compose.material3.MaterialTheme.typography.headlineSmall) }) },
        bottomBar = {
            NavigationBar(containerColor = androidx.compose.ui.graphics.Color.White) {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("Accueil") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.Place, null) }, label = { Text("Lieux") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.AutoMirrored.Filled.List, null) }, label = { Text("Journal") })
                NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Réglages") })
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            0 -> HomeScreen(s, m, openSettings = { tab = 3 }, openPlaces = { tab = 1 })
            1 -> PlacesScreen(s, m, openSettings = { tab = 3 })
            2 -> JournalScreen(s, m)
            else -> SettingsScreen(s, m)
        }
    }
}
