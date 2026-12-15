package app.bonport.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import app.bonport.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.bonport.Actions
import app.bonport.data.AppState
import app.bonport.data.PairCode
import app.bonport.data.Store
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
fun OnboardingScreen(s: AppState) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(s.myName) }
    var nameDone by remember { mutableStateOf(s.myName.isNotBlank()) }
    var pasting by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }

    fun join(raw: String) {
        val h = PairCode.decode(raw)
        if (h == null) {
            Toast.makeText(ctx, "Ce code n'est pas un code Ancre valide", Toast.LENGTH_LONG).show()
        } else {
            Actions.joinWith(ctx, h)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Ancre.Orange),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_notif), null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Text("Ancre", style = MaterialTheme.typography.headlineLarge)
            }
            Text(
                "Pour se prévenir l'un l'autre quand on arrive à la maison, à l'école ou au travail, " +
                    "quand la batterie va lâcher, et en cas de souci.",
                style = MaterialTheme.typography.bodyLarge,
            )

            if (!nameDone) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Ton prénom") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        Store.update { it.copy(myName = name.trim()) }
                        nameDone = true
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Continuer") }
            } else {
                Text("Bonjour ${s.myName.ifBlank { name }} 👋", style = MaterialTheme.typography.titleLarge)
                Text("Le premier crée le foyer, le second le rejoint en scannant le QR code affiché sur le premier téléphone.")
                Button(onClick = { Actions.createHousehold(ctx) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Créer notre foyer")
                }
                OutlinedButton(
                    onClick = {
                        val options = GmsBarcodeScannerOptions.Builder()
                            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                            .build()
                        GmsBarcodeScanning.getClient(ctx, options).startScan()
                            .addOnSuccessListener { b -> b.rawValue?.let(::join) }
                            .addOnFailureListener {
                                Toast.makeText(ctx, "Scanner indisponible : colle le code à la place", Toast.LENGTH_LONG).show()
                                pasting = true
                            }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Rejoindre : scanner le QR code") }
                TextButton(onClick = { pasting = !pasting }) { Text("…ou coller un code d'invitation") }
                if (pasting) {
                    OutlinedTextField(
                        value = code, onValueChange = { code = it },
                        label = { Text("Code (commence par BONPORT1|)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = { join(code) }, enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Rejoindre")
                    }
                }
                HorizontalDivider()
                TextButton(onClick = { nameDone = false }) { Text("Changer de prénom") }
            }
        }
    }
}
