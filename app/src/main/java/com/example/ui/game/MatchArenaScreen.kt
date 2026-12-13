package com.example.ui.game

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gl.TacticalGlView
import com.example.model.RoomStatus
import com.example.model.TeamSide
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCrimson
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate

@Composable
fun MatchArenaScreen(
    viewModel: MatchViewModel,
    onExitToLobby: () -> Unit
) {
    val snap by viewModel.snapshot.collectAsStateWithLifecycle()
    var shopOpenManually by remember(snap.currentRound, snap.phase) {
        mutableStateOf(snap.phase == RoomStatus.BUY_PHASE)
    }

    BackHandler {
        onExitToLobby()
    }

    Box(modifier = Modifier.fillMaxSize().background(TacticalObsidian)) {
        // 3D OpenGL ES Arena View
        TacticalGlView(
            snapshot = snap,
            modifier = Modifier.fillMaxSize()
        )

        // Tactical Combat HUD + Touch Controls
        TacticalHudOverlay(
            snap = snap,
            onMoveInput = viewModel::setMovement,
            onLookDrag = viewModel::onLookDrag,
            onFireChanged = viewModel::setFiring,
            onReload = viewModel::reload,
            onSwitchWeapon = viewModel::switchWeapon,
            onToggleScope = viewModel::toggleScope,
            onOpenShop = { shopOpenManually = true },
            onExitMatch = onExitToLobby
        )

        // Buy Shop Modal during BUY_PHASE
        val local = snap.localPlayer
        if (snap.phase == RoomStatus.BUY_PHASE && shopOpenManually && local != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000)),
                contentAlignment = Alignment.Center
            ) {
                BuyShopOverlay(
                    credits = local.credits,
                    currentWeapon = local.activeWeapon,
                    currentArmor = local.armor,
                    remainingSec = snap.phaseRemainingSec,
                    canSkipPhase = !snap.isOnlineRoom || snap.isHost,
                    onBuyWeapon = viewModel::buyWeapon,
                    onBuyAmmo = viewModel::buyAmmo,
                    onBuyArmor = viewModel::buyArmor,
                    onSkipOrClose = {
                        shopOpenManually = false
                        if (!snap.isOnlineRoom || snap.isHost) {
                            viewModel.skipBuyPhase()
                        }
                    }
                )
            }
        }

        // Round End Economy Summary Banner
        if (snap.phase == RoomStatus.ROUND_END && snap.lastRoundWinner != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = TacticalSlate.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .padding(20.dp)
                        .widthIn(max = 420.dp)
                        .border(1.5.dp, TacticalAmber, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val winTeam = snap.lastRoundWinner!!
                        Text(
                            text = "فاز فريق ${winTeam.name} بالجولة ${snap.currentRound}",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (winTeam == TeamSide.ALPHA) TacticalCyan else TacticalCrimson
                        )
                        Text(
                            text = snap.lastRoundReason?.labelAr.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val pay = snap.lastPayout
                        if (pay != null) {
                            Spacer(Modifier.height(4.dp))
                            PayoutLine("مكافأة النتيجة", "+$${pay.baseResultBonus}")
                            PayoutLine("مكافآت القتل", "+$${pay.killRewards}")
                            if (pay.cleanAndStreakBonus > 0) {
                                PayoutLine("مكافأة القتل النظيف / المتتالي", "+$${pay.cleanAndStreakBonus}")
                            }
                            if (pay.objectiveBonus > 0) {
                                PayoutLine("مكافأة الهدف", "+$${pay.objectiveBonus}")
                            }
                            if (pay.appliedMinFloor) {
                                PayoutLine("ضمان الحد الأدنى للاقتصاد", "$${pay.newCredits}")
                            }
                            Text(
                                text = "الرصيد الجديد: $${pay.newCredits}",
                                style = MaterialTheme.typography.titleMedium,
                                color = TacticalEmerald
                            )
                        }
                    }
                }
            }
        }

        // Match Finished Summary Overlay
        if (snap.phase == RoomStatus.FINISHED && snap.matchWinner != null) {
            val winner = snap.matchWinner!!
            val myWon = local?.team == winner
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xAA05070A)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = TacticalSlate,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .padding(20.dp)
                        .widthIn(max = 460.dp)
                        .border(2.dp, if (myWon) TacticalEmerald else TacticalCrimson, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (myWon) "انتصار تكتيكي!" else "انتهت المباراة",
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (myWon) TacticalEmerald else TacticalCrimson
                        )
                        Text(
                            text = "النتيجة النهائية: ALPHA ${snap.alphaScore} - ${snap.bravoScore} BRAVO",
                            style = MaterialTheme.typography.titleMedium,
                            color = TacticalAmber
                        )
                        if (local != null) {
                            Text(
                                text = "إحصائياتك: ${local.kills} قتل • ${local.deaths} موت • $${local.credits}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onExitToLobby,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TacticalAmber,
                                contentColor = TacticalObsidian
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("return_to_lobby_button")
                        ) {
                            Text("العودة إلى الردهة", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PayoutLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, color = TacticalEmerald)
    }
}
