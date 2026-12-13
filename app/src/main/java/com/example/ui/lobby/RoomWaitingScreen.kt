package com.example.ui.lobby

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.MatchRoom
import com.example.model.RoomPlayerSlot
import com.example.model.RoomStatus
import com.example.model.TeamSide
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCrimson
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TacticalSurfaceHigh
import kotlinx.coroutines.launch

@Composable
fun RoomWaitingScreen(
    viewModel: LobbyViewModel,
    onMatchStarted: (MatchRoom, Boolean) -> Unit,
    onBackToLobby: () -> Unit
) {
    val room by viewModel.activeRoom.collectAsStateWithLifecycle()
    val actionMsg by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var fillWithBots by remember { mutableStateOf(true) }
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    BackHandler {
        val current = room
        if (current != null) {
            viewModel.leaveRoom(current, onBackToLobby)
        } else {
            onBackToLobby()
        }
    }

    LaunchedEffect(actionMsg) {
        val msg = actionMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(room?.status) {
        val r = room ?: return@LaunchedEffect
        if (r.parsedStatus() == RoomStatus.BUY_PHASE || r.parsedStatus() == RoomStatus.COMBAT) {
            onMatchStarted(r, fillWithBots)
        }
    }

    Scaffold(
        containerColor = TacticalObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        val currentRoom = room
        if (currentRoom == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = TacticalAmber)
                    Text("جاري مزامنة الغرفة...", style = MaterialTheme.typography.bodyLarge)
                    OutlinedButton(onClick = onBackToLobby) { Text("العودة") }
                }
            }
            return@Scaffold
        }

        val slots = currentRoom.parsedPlayers()
        val alphaTeam = slots.values.filter { it.team == TeamSide.ALPHA.name }
        val bravoTeam = slots.values.filter { it.team == TeamSide.BRAVO.name }
        val mySlot = slots[viewModel.currentUserId]
        val isHost = currentRoom.hostId == viewModel.currentUserId

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with Leave + Room Code Banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { viewModel.leaveRoom(currentRoom, onBackToLobby) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "مغادرة الغرفة")
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(currentRoom.roomName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${slots.size}/10 لاعبين في الغرفة",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.size(48.dp))
                }

                // Prominent 6-character Shareable Room Code Card
                Surface(
                    color = TacticalSlate,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TacticalAmber.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "كود الغرفة (شاركه مع أصدقائك)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = currentRoom.roomCode,
                                style = MaterialTheme.typography.displayLarge,
                                color = TacticalAmber,
                                modifier = Modifier.testTag("room_code_text")
                            )
                        }
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(currentRoom.roomCode))
                                scope.launch {
                                    snackbarHostState.showSnackbar("تم نسخ الكود ${currentRoom.roomCode}")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TacticalAmber.copy(alpha = 0.2f),
                                contentColor = TacticalAmber
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "نسخ الكود")
                            Spacer(Modifier.width(6.dp))
                            Text("نسخ")
                        }
                    }
                }

                // Team Alpha vs Team Bravo 5v5 Roster
                TeamRosterCard(
                    title = "فريق ALPHA (${alphaTeam.size}/5)",
                    accentColor = TacticalCyan,
                    players = alphaTeam,
                    hostId = currentRoom.hostId,
                    fillWithBots = fillWithBots
                )

                TeamRosterCard(
                    title = "فريق BRAVO (${bravoTeam.size}/5)",
                    accentColor = TacticalCrimson,
                    players = bravoTeam,
                    hostId = currentRoom.hostId,
                    fillWithBots = fillWithBots
                )

                // Fill Empty Slots with Bots Toggle
                Surface(
                    color = TacticalSlate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TacticalBorder, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تعبئة المقاعد الفارغة ببوتات ذكية", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "لبدء مواجهة 5 ضد 5 كاملة حتى مع عدد لاعبين أقل",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = fillWithBots,
                            onCheckedChange = { fillWithBots = it }
                        )
                    }
                }

                // Action Controls: Switch Team + Ready + Host Start
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.switchTeam(currentRoom) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("switch_team_button")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("تبديل الفريق")
                    }

                    val amReady = mySlot?.ready == true
                    Button(
                        onClick = { viewModel.toggleReady(currentRoom) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (amReady) TacticalEmerald else TacticalSurfaceHigh,
                            contentColor = if (amReady) TacticalObsidian else MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("ready_toggle_button")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (amReady) "جاهز ✓" else "تأكيد الجاهزية", fontWeight = FontWeight.Bold)
                    }
                }

                if (isHost) {
                    Button(
                        onClick = { viewModel.startOnlineMatchAsHost(currentRoom) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TacticalAmber,
                            contentColor = TacticalObsidian
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("host_start_match_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("بدء المباراة الآن (Host)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Surface(
                        color = TacticalSlate,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "بانتظار قائد الغرفة لبدء المباراة...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TacticalAmber,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamRosterCard(
    title: String,
    accentColor: Color,
    players: List<RoomPlayerSlot>,
    hostId: String,
    fillWithBots: Boolean
) {
    Surface(
        color = TacticalSlate,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = accentColor)
            for (slotIdx in 0 until 5) {
                val p = players.getOrNull(slotIdx)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TacticalSurfaceHigh)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (p != null) {
                        val hostTag = if (p.uid == hostId) " (القائد)" else ""
                        Text("${p.callsign}$hostTag", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = if (p.ready) "جاهز" else "غير جاهز",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (p.ready) TacticalEmerald else TacticalAmber
                        )
                    } else {
                        Text(
                            text = if (fillWithBots) "مقعد متاح • سيمتلئ ببوت تكتيكي" else "مقعد فارغ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (fillWithBots) "BOT" else "---",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
