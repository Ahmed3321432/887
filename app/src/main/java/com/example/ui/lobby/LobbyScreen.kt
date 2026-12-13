package com.example.ui.lobby

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.MatchRecord
import com.example.model.MatchRoom
import com.example.model.UserProfile
import com.example.model.WeaponId
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCrimson
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TacticalSurfaceHigh

@Composable
fun LobbyScreen(
    viewModel: LobbyViewModel,
    onStartSoloBotMatch: (callsign: String) -> Unit,
    onEnterOnlineRoom: (roomCode: String) -> Unit,
    onSignOut: () -> Unit
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val historyState by viewModel.matchHistoryState.collectAsStateWithLifecycle()
    val myRoomsState by viewModel.myRoomsState.collectAsStateWithLifecycle()
    val actionMsg by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMsg) {
        val msg = actionMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val profile: UserProfile? = (profileState as? UiState.Success)?.data
    val callsign = profile?.callsign ?: "Operator"

    var joinCodeInput by remember { mutableStateOf("") }
    var showCreateRoomDialog by remember { mutableStateOf(false) }
    var newRoomNameInput by remember { mutableStateOf("غرفة تكتيكية") }
    var showEditCallsignDialog by remember { mutableStateOf(false) }
    var editCallsignInput by remember(callsign) { mutableStateOf(callsign) }

    Scaffold(
        containerColor = TacticalObsidian,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Operator Bar
                item {
                    OperatorHeaderCard(
                        profile = profile,
                        onEditCallsign = { showEditCallsignDialog = true },
                        onSignOut = onSignOut
                    )
                }

                // Hero Play Card: Instant 5v5 Solo vs Tactical Bots
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, TacticalBorder, RoundedCornerShape(16.dp))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_tactical_banner_1797124823311),
                            contentDescription = "خريطة Sector Compound 5v5",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x330A0E14), Color(0xEE0A0E14))
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "SECTOR COMPOUND • 5v5",
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalAmber
                            )
                            Text(
                                text = "مباراة تكتيكية فورية (5 ضد 5)",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "نظام جولات (أول من يصل إلى 7)، اقتصاد مستقل ($800 بداية)، متجر أسلحة ودروع، وذكاء اصطناعي تكتيكي.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { onStartSoloBotMatch(callsign) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TacticalAmber,
                                    contentColor = TacticalObsidian
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("start_solo_5v5_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("ابدأ القتال الآن (5v5)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Online Custom Rooms Section (Create Room & Join by 6-char Code)
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TacticalBorder, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Groups, contentDescription = null, tint = TacticalCyan)
                                Text(
                                    text = "الغرف الأونلاين بالكود (5v5 Custom Rooms)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = joinCodeInput,
                                    onValueChange = { raw ->
                                        joinCodeInput = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
                                    },
                                    label = { Text("كود الغرفة (6 أحرف)") },
                                    placeholder = { Text("K7M9P2") },
                                    leadingIcon = { Icon(Icons.Default.Tag, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("join_room_code_input")
                                )
                                Button(
                                    onClick = {
                                        viewModel.joinRoomByCode(joinCodeInput, callsign, onEnterOnlineRoom)
                                    },
                                    enabled = !isBusy && joinCodeInput.length == 6,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TacticalCyan,
                                        contentColor = TacticalObsidian
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("join_room_button")
                                ) {
                                    Text("انضمام", fontWeight = FontWeight.Bold)
                                }
                            }

                            OutlinedButton(
                                onClick = { showCreateRoomDialog = true },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("create_room_button")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.AddCircle, contentDescription = null, tint = TacticalAmber)
                                    Spacer(Modifier.width(8.dp))
                                    Text("إنشاء غرفة جديدة وتوليد كود 6 أحرف", color = TacticalAmber)
                                }
                            }

                            val rooms = (myRoomsState as? UiState.Success)?.data.orEmpty()
                            if (rooms.isNotEmpty()) {
                                Text(
                                    text = "غرفك النشطة:",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                rooms.forEach { room ->
                                    ActiveRoomRow(
                                        room = room,
                                        onClick = {
                                            viewModel.watchRoom(room.roomCode)
                                            onEnterOnlineRoom(room.roomCode)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Weapon Arsenal Preview
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, TacticalBorder, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.SportsEsports, contentDescription = null, tint = TacticalAmber)
                                Text("الترسانة التكتيكية", style = MaterialTheme.typography.titleMedium)
                            }
                            WeaponId.entries.forEach { w ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(TacticalSurfaceHigh)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(w.displayNameAr, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "ضرر ${w.damage} • مخزن ${w.magazineSize} • مدى ${w.effectiveRangeM.toInt()}م",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = if (w.price == 0) "مجاني" else "$${w.price}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (w.price == 0) TacticalCyan else TacticalEmerald
                                    )
                                }
                            }
                        }
                    }
                }

                // Match History
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = TacticalAmber)
                        Text("سجل المباريات الأخيرة", style = MaterialTheme.typography.titleMedium)
                    }
                }

                when (val hState = historyState) {
                    is UiState.Loading -> item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                    is UiState.Error -> item {
                        Text(hState.message, color = TacticalCrimson, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UiState.Success -> {
                        if (hState.data.isEmpty()) {
                            item {
                                Surface(
                                    color = TacticalSlate,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "لا توجد مباريات مسجلة بعد. ابدأ أول جولة 5 ضد 5 لحفظ نتائجك!",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            items(hState.data, key = { it.id }) { rec ->
                                MatchHistoryRow(rec)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateRoomDialog) {
        AlertDialog(
            onDismissRequest = { showCreateRoomDialog = false },
            title = { Text("إنشاء غرفة 5 ضد 5") },
            text = {
                OutlinedTextField(
                    value = newRoomNameInput,
                    onValueChange = { newRoomNameInput = it.take(32) },
                    label = { Text("اسم الغرفة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateRoomDialog = false
                        viewModel.createRoom(newRoomNameInput, callsign, onEnterOnlineRoom)
                    }
                ) {
                    Text("إنشاء")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateRoomDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showEditCallsignDialog) {
        AlertDialog(
            onDismissRequest = { showEditCallsignDialog = false },
            title = { Text("تعديل الاسم الحركي") },
            text = {
                OutlinedTextField(
                    value = editCallsignInput,
                    onValueChange = { editCallsignInput = it.take(24) },
                    label = { Text("الاسم الحركي (2-24 حرف)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editCallsignInput.trim().length >= 2,
                    onClick = {
                        showEditCallsignDialog = false
                        viewModel.updateCallsign(editCallsignInput)
                    }
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditCallsignDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun OperatorHeaderCard(
    profile: UserProfile?,
    onEditCallsign: () -> Unit,
    onSignOut: () -> Unit
) {
    Surface(
        color = TacticalSlate,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, TacticalBorder, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = profile?.callsign ?: "Operator",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(onClick = onEditCallsign, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "تعديل الاسم الحركي",
                            tint = TacticalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                val kills = profile?.totalKills ?: 0L
                val deaths = profile?.totalDeaths ?: 0L
                val wins = profile?.matchesWon ?: 0L
                val played = profile?.matchesPlayed ?: 0L
                Text(
                    text = "المباريات: $played ($wins فوز) • K/D: $kills/$deaths",
                    style = MaterialTheme.typography.labelLarge,
                    color = TacticalCyan
                )
            }
            IconButton(
                onClick = onSignOut,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = "تسجيل الخروج",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ActiveRoomRow(room: MatchRoom, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TacticalSurfaceHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(room.roomName, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "اللاعبين: ${room.memberUids.size}/10 • ${room.status}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            color = TacticalAmber.copy(alpha = 0.18f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = room.roomCode,
                style = MaterialTheme.typography.labelLarge,
                color = TacticalAmber,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun MatchHistoryRow(rec: MatchRecord) {
    val accent = if (rec.won) TacticalEmerald else TacticalCrimson
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TacticalSlate)
            .border(1.dp, TacticalBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = if (rec.won) "انتصار (${rec.alphaScore} - ${rec.bravoScore})" else "خسارة (${rec.alphaScore} - ${rec.bravoScore})",
                style = MaterialTheme.typography.titleMedium,
                color = accent
            )
            Text(
                text = "${rec.mode} • ${rec.roomCode} • رصيد نهائي $${rec.finalCredits}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = "${rec.kills}K / ${rec.deaths}D",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
