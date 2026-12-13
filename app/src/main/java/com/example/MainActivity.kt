package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ProfileRepository
import com.example.data.RoomRepository
import com.example.model.MatchRoom
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.game.MatchArenaScreen
import com.example.ui.game.MatchViewModel
import com.example.ui.lobby.LobbyScreen
import com.example.ui.lobby.LobbyViewModel
import com.example.ui.lobby.RoomWaitingScreen
import com.example.ui.theme.Sector5Theme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Sector5Theme {
                AppContent()
            }
        }
    }
}

private sealed interface SectorDestination {
    data object Lobby : SectorDestination
    data class RoomWaiting(val roomCode: String) : SectorDestination
    data class Arena(
        val matchSessionKey: String,
        val callsign: String,
        val onlineRoom: MatchRoom?,
        val fillWithBots: Boolean
    ) : SectorDestination
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    var offlinePracticeSessionKey by remember { mutableStateOf<String?>(null) }

    val user = currentUser
    if (user == null) {
        val practiceKey = offlinePracticeSessionKey
        if (practiceKey != null) {
            val matchViewModel: MatchViewModel = viewModel(
                key = practiceKey,
                factory = viewModelFactory {
                    initializer {
                        MatchViewModel(
                            profileRepository = null,
                            roomRepository = null,
                            currentUserId = "local_guest",
                            callsign = "Guest Ops",
                            initialOnlineRoom = null,
                            fillWithBots = true
                        )
                    }
                }
            )
            MatchArenaScreen(
                viewModel = matchViewModel,
                onExitToLobby = { offlinePracticeSessionKey = null }
            )
        } else {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onStartOfflinePractice = {
                    offlinePracticeSessionKey = "offline_${System.currentTimeMillis()}"
                }
            )
        }
    } else {
        val uid = user.uid
        val defaultName = user.displayName?.takeIf { it.isNotBlank() } ?: "Operator"
        key(uid) {
            AuthenticatedSectorApp(currentUserId = uid, defaultDisplayName = defaultName)
        }
    }
}

@Composable
private fun AuthenticatedSectorApp(
    currentUserId: String,
    defaultDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val lobbyViewModel: LobbyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                LobbyViewModel(
                    profileRepository = ProfileRepository(db),
                    roomRepository = RoomRepository(db),
                    currentUserId = currentUserId,
                    defaultDisplayName = defaultDisplayName
                )
            }
        }
    )

    var destination by remember(currentUserId) { mutableStateOf<SectorDestination>(SectorDestination.Lobby) }

    when (val dest = destination) {
        SectorDestination.Lobby -> {
            LobbyScreen(
                viewModel = lobbyViewModel,
                onStartSoloBotMatch = { callsign ->
                    destination = SectorDestination.Arena(
                        matchSessionKey = "solo_${System.currentTimeMillis()}",
                        callsign = callsign,
                        onlineRoom = null,
                        fillWithBots = true
                    )
                },
                onEnterOnlineRoom = { code ->
                    destination = SectorDestination.RoomWaiting(code)
                },
                onSignOut = {
                    signOut(credentialManager, scope)
                }
            )
        }

        is SectorDestination.RoomWaiting -> {
            RoomWaitingScreen(
                viewModel = lobbyViewModel,
                onMatchStarted = { room, fillBots ->
                    val myCallsign = room.parsedPlayers()[currentUserId]?.callsign ?: defaultDisplayName
                    destination = SectorDestination.Arena(
                        matchSessionKey = "room_${room.roomCode}_${System.currentTimeMillis()}",
                        callsign = myCallsign,
                        onlineRoom = room,
                        fillWithBots = fillBots
                    )
                },
                onBackToLobby = {
                    destination = SectorDestination.Lobby
                }
            )
        }

        is SectorDestination.Arena -> {
            val matchViewModel: MatchViewModel = viewModel(
                key = "${currentUserId}_${dest.matchSessionKey}",
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                        MatchViewModel(
                            profileRepository = ProfileRepository(db),
                            roomRepository = RoomRepository(db),
                            currentUserId = currentUserId,
                            callsign = dest.callsign,
                            initialOnlineRoom = dest.onlineRoom,
                            fillWithBots = dest.fillWithBots
                        )
                    }
                }
            )
            MatchArenaScreen(
                viewModel = matchViewModel,
                onExitToLobby = {
                    lobbyViewModel.stopWatchingRoom()
                    destination = SectorDestination.Lobby
                }
            )
        }
    }
}
