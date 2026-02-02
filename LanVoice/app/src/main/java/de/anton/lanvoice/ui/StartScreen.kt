package de.anton.lanvoice.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.anton.lanvoice.MainViewModel

@Composable
fun StartScreen(
    viewModel: MainViewModel,
    onCreateRoom: () -> Unit,
    onSearchRooms: () -> Unit,
    onSettings: () -> Unit
) {
    val name by viewModel.myName.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("LanVoice", style = MaterialTheme.typography.displayMedium)
        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { viewModel.setUserName(it) },
            label = { Text("Dein Name") }
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(onClick = onCreateRoom, modifier = Modifier.fillMaxWidth()) {
            Text("Raum erstellen")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onSearchRooms, modifier = Modifier.fillMaxWidth()) {
            Text("Räume suchen")
        }
        Spacer(modifier = Modifier.height(16.dp))
        IconButton(onClick = onSettings) {
            Icon(Icons.Default.Settings, contentDescription = "Einstellungen")
        }
    }
}
