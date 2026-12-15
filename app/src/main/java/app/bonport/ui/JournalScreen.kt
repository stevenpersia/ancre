package app.bonport.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.bonport.Fmt
import app.bonport.data.AppState

@Composable
fun JournalScreen(s: AppState, modifier: Modifier) {
    val now = rememberNow()
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.log.isEmpty()) item { Text("Rien pour l'instant.") }
        items(s.log) { e ->
            Row {
                Text(Fmt.dateTime(e.at, now), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(92.dp))
                Column {
                    Text(e.who, style = MaterialTheme.typography.labelLarge)
                    Text(e.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider()
        }
    }
}
