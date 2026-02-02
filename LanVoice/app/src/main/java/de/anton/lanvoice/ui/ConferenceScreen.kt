package de.anton.lanvoice.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.anton.lanvoice.MainViewModel
import de.anton.lanvoice.Participant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConferenceScreen(
    viewModel: MainViewModel,
    onLeave: () -> Unit
) {
    val participants by viewModel.participants.collectAsState()
    val isHost by viewModel.isHost.collectAsState()
    var isMuted by remember { mutableStateOf(false) }
    var volume by remember { mutableStateOf(1.0f) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    isMuted = !isMuted
                    viewModel.setMute(isMuted)
                },
                containerColor = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            ) {
                Icon(if (isMuted) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Mute")
            }
        },
        bottomBar = {
            BottomAppBar {
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onLeave,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "Auflegen")
                    Spacer(Modifier.width(8.dp))
                    Text("Verlassen")
                }
                Spacer(Modifier.weight(1f))
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp)) {
            Text("Lautstärke", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = volume,
                onValueChange = {
                    volume = it
                    viewModel.setVolume(it)
                },
                valueRange = 0f..2f
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text("Teilnehmer (${participants.size})", style = MaterialTheme.typography.titleLarge)

            LazyColumn {
                items(participants) { p ->
                    ParticipantRow(p)
                }
            }
        }
    }
}

@Composable
fun ParticipantRow(participant: Participant) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(participant.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (participant.isHost) {
                Badge { Text("HOST") }
            }
        }
    }
}
