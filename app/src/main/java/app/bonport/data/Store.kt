package app.bonport.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** Tout l'état de l'app, gardé en mémoire et sauvegardé en JSON. */
object Store {
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> get() = _state
    val current: AppState get() = _state.value

    @Synchronized
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("bonport", Context.MODE_PRIVATE)
        var s = prefs.getString("state", null)
            ?.let { runCatching { AppJson.decodeFromString<AppState>(it) }.getOrNull() }
            ?: AppState()
        if (s.myId.isEmpty()) s = s.copy(myId = newId())
        _state.value = s
        save(s)
    }

    @Synchronized
    fun update(f: (AppState) -> AppState): AppState {
        val next = f(_state.value)
        if (next != _state.value) {
            _state.value = next
            save(next)
        }
        return next
    }

    fun log(who: String, text: String, at: Long = System.currentTimeMillis()) = update {
        it.copy(log = (listOf(LogEntry(at, who, text)) + it.log).sortedByDescending { e -> e.at }.take(200))
    }

    private fun save(s: AppState) {
        prefs.edit().putString("state", AppJson.encodeToString(AppState.serializer(), s)).apply()
    }

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)
}

/** État non sauvegardé (connexion au relais…). */
object Runtime {
    val connected = MutableStateFlow(false)
    val geofencesActive = MutableStateFlow<Boolean?>(null)
}
