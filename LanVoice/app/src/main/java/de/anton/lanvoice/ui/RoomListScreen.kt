package de.anton.lanvoice.ui

import android.net.nsd.NsdServiceInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.anton.lanvoice.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomListScreen(
    viewModel: MainViewModel,
    onJoin: (NsdServiceInfo) -> Unit,
    onBack: () -> Unit
) {
    val services by viewModel.foundServices.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.startDiscovery()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopDiscovery() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Räume gefunden") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
            items(services) { service ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    onClick = { onJoin(service) }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(service.serviceName, style = MaterialTheme.typography.titleMedium)
                        Text(service.host?.hostAddress ?: "Unknown IP", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
