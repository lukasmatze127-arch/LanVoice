package de.anton.lanvoice

import android.Manifest
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.anton.lanvoice.net.ClientConnection
import de.anton.lanvoice.net.HostElection
import de.anton.lanvoice.net.HostServer
import de.anton.lanvoice.net.NsdHelper
import de.anton.lanvoice.ui.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            LanVoiceTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val navController = rememberNavController()
                    val viewModel: MainViewModel = viewModel()

                    val launcher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestMultiplePermissions()
                    ) { perms ->
                        if (perms[Manifest.permission.RECORD_AUDIO] == true) {
                            // Permission granted
                        } else {
                            Toast.makeText(this, "Audio Permission needed", Toast.LENGTH_SHORT).show()
                        }
                    }

                    LaunchedEffect(Unit) {
                        viewModel.init(this@MainActivity.applicationContext)
                        launcher.launch(arrayOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.ACCESS_WIFI_STATE,
                            Manifest.permission.CHANGE_WIFI_MULTICAST_STATE,
                            Manifest.permission.INTERNET,
                            Manifest.permission.ACCESS_NETWORK_STATE
                        ))
                    }

                    NavHost(navController = navController, startDestination = "start") {
                        composable("start") {
                            StartScreen(
                                viewModel = viewModel,
                                onCreateRoom = {
                                    viewModel.createRoom()
                                    navController.navigate("conference")
                                },
                                onSearchRooms = { navController.navigate("room_list") },
                                onSettings = { navController.navigate("settings") }
                            )
                        }
                        composable("room_list") {
                            RoomListScreen(
                                viewModel = viewModel,
                                onJoin = { service ->
                                    viewModel.joinRoom(service)
                                    navController.navigate("conference")
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable("conference") {
                            ConferenceScreen(
                                viewModel = viewModel,
                                onLeave = {
                                    viewModel.leaveRoom()
                                    navController.navigate("start") {
                                        popUpTo("start") { inclusive = true }
                                    }
                                }
                            )
                        }
                        composable("settings") {
                            SettingsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

class MainViewModel : ViewModel() {
    private val _myName = MutableStateFlow("User")
    val myName = _myName.asStateFlow()

    private val _myUuid = MutableStateFlow(UUID.randomUUID().toString())
    val myUuid = _myUuid.asStateFlow()

    private val _foundServices = MutableStateFlow<List<NsdServiceInfo>>(emptyList())
    val foundServices = _foundServices.asStateFlow()

    private val _participants = MutableStateFlow<List<Participant>>(emptyList())
    val participants = _participants.asStateFlow()

    private val _isHost = MutableStateFlow(false)
    val isHost = _isHost.asStateFlow()

    private var nsdHelper: NsdHelper? = null
    private var hostServer: HostServer? = null
    private var clientConnection: ClientConnection? = null
    private var hostElection: HostElection? = null

    fun init(context: android.content.Context) {
        nsdHelper = NsdHelper(context)
        hostElection = HostElection(
            scope = viewModelScope,
            myUuid = _myUuid.value,
            onNewHost = { ip, port ->
                connectToHost(ip, port)
            },
            onBecomeHost = {
                _isHost.value = true
                startHost()
            }
        )
    }

    fun setUserName(name: String) {
        _myName.value = name
    }

    fun createRoom() {
        startHost()
        _isHost.value = true
        nsdHelper?.registerService(50001, "Room ${_myName.value}")
        hostElection?.start()
        _participants.value = listOf(Participant(_myUuid.value, _myName.value, true))
    }

    private fun startHost() {
        if (hostServer == null) {
            hostServer = HostServer(viewModelScope) { count -> }
            hostServer?.start(50001)
        }
        connectToHost("127.0.0.1", 50001)
    }

    fun startDiscovery() {
        _foundServices.value = emptyList()
        nsdHelper?.discoverServices(
            onServiceFound = { service ->
                val current = _foundServices.value.toMutableList()
                if (current.none { it.serviceName == service.serviceName }) {
                    current.add(service)
                    _foundServices.value = current
                }
            },
            onServiceLost = { service ->
                 val current = _foundServices.value.toMutableList()
                 current.removeAll { it.serviceName == service.serviceName }
                 _foundServices.value = current
            }
        )
    }

    fun stopDiscovery() {
        nsdHelper?.stopDiscovery()
    }

    fun joinRoom(service: NsdServiceInfo) {
        val host = service.host.hostAddress
        val port = service.port
        connectToHost(host, port)
        hostElection?.start()
    }

    private fun connectToHost(ip: String, port: Int) {
        clientConnection?.disconnect()
        clientConnection = ClientConnection(
            scope = viewModelScope,
            onMessageReceived = { json -> handleMessage(json) },
            onDisconnected = {
                // Disconnected
            }
        )
        clientConnection?.connect(ip, port, _myUuid.value, _myName.value)
    }

    private fun handleMessage(json: JSONObject) {
        val type = json.optString("type")
        if (type == "participant_joined") {
            val p = Participant(json.optString("uuid"), json.optString("name"), false)
            val list = _participants.value.toMutableList()
            if (list.none { it.uuid == p.uuid }) {
                list.add(p)
                _participants.value = list
            }
            // Update election list
            hostElection?.updateParticipants(list.map { it.uuid })
        } else if (type == "participant_left") {
            val uuid = json.optString("uuid")
            val list = _participants.value.toMutableList()
            list.removeAll { it.uuid == uuid }
            _participants.value = list
            hostElection?.updateParticipants(list.map { it.uuid })
        }
    }

    fun leaveRoom() {
        clientConnection?.disconnect()
        hostServer?.stop()
        hostServer = null
        nsdHelper?.stopRegistration()
        hostElection?.stop()
        _isHost.value = false
        _participants.value = emptyList()
    }

    override fun onCleared() {
        leaveRoom()
        super.onCleared()
    }

    fun setMute(mute: Boolean) {
        clientConnection?.audioSender?.setMute(mute)
    }

    fun setVolume(volume: Float) {
        clientConnection?.audioReceiver?.setVolume(volume)
    }
}

data class Participant(
    val uuid: String,
    val name: String,
    val isHost: Boolean
)
