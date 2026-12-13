package com.example.ui.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.MatchStateSnapshot
import com.example.model.RoomStatus
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.example.ui.theme.TacticalAmber
import com.example.ui.theme.TacticalBorder
import com.example.ui.theme.TacticalCrimson
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TacticalEmerald
import com.example.ui.theme.TacticalObsidian
import com.example.ui.theme.TacticalSlate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun TacticalHudOverlay(
    snap: MatchStateSnapshot,
    onMoveInput: (forward: Float, right: Float) -> Unit,
    onLookDrag: (dx: Float, dy: Float) -> Unit,
    onFireChanged: (Boolean) -> Unit,
    onReload: () -> Unit,
    onSwitchWeapon: () -> Unit,
    onToggleScope: () -> Unit,
    onOpenShop: () -> Unit,
    onExitMatch: () -> Unit
) {
    val now = System.currentTimeMillis()
    val local = snap.localPlayer
    val hitMarkerActive = snap.lastHitMarkerUntilMs > now
    val damagedRecently = local != null && local.hitFlashUntilMs > now

    Box(modifier = Modifier.fillMaxSize()) {
        // Right-half / full background touch look pad
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onLookDrag(dragAmount.x, dragAmount.y)
                    }
                }
        )

        // Sniper Scope Overlay
        if (snap.scopedIn) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension * 0.42f
                drawRect(Color(0x9905070A))
                drawCircle(
                    color = Color.Transparent,
                    radius = r,
                    center = center
                )
                drawCircle(
                    color = TacticalAmber.copy(alpha = 0.85f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 3f)
                )
                drawLine(Color.Black, Offset(0f, center.y), Offset(size.width, center.y), strokeWidth = 2f)
                drawLine(Color.Black, Offset(center.x, 0f), Offset(center.x, size.height), strokeWidth = 2f)
            }
        }

        // Dynamic Tactical Crosshair + Hitmarker
        if (local?.alive == true) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spreadPx = 10f + (snap.recoilKickOffset * 140f)
                val cx = center.x
                val cy = center.y
                val tick = 9f
                val chColor = if (hitMarkerActive) TacticalCrimson else Color(0xEEFFFFFF)
                drawLine(chColor, Offset(cx - spreadPx - tick, cy), Offset(cx - spreadPx, cy), strokeWidth = 2.5f)
                drawLine(chColor, Offset(cx + spreadPx, cy), Offset(cx + spreadPx + tick, cy), strokeWidth = 2.5f)
                drawLine(chColor, Offset(cx, cy - spreadPx - tick), Offset(cx, cy - spreadPx), strokeWidth = 2.5f)
                drawLine(chColor, Offset(cx, cy + spreadPx), Offset(cx, cy + spreadPx + tick), strokeWidth = 2.5f)
                drawCircle(chColor, radius = 2.5f, center = center)

                if (hitMarkerActive) {
                    drawLine(TacticalCrimson, Offset(cx - 14f, cy - 14f), Offset(cx - 6f, cy - 6f), strokeWidth = 3f)
                    drawLine(TacticalCrimson, Offset(cx + 14f, cy - 14f), Offset(cx + 6f, cy - 6f), strokeWidth = 3f)
                    drawLine(TacticalCrimson, Offset(cx - 14f, cy + 14f), Offset(cx - 6f, cy + 6f), strokeWidth = 3f)
                    drawLine(TacticalCrimson, Offset(cx + 14f, cy + 14f), Offset(cx + 6f, cy + 6f), strokeWidth = 3f)
                }
            }
        }

        // Red damage pulse vignette
        if (damagedRecently) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(14.dp, TacticalCrimson.copy(alpha = 0.45f))
            )
        }

        // Top HUD Bar: Scoreboard + Minimap + Kill Feed
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                IconButton(
                    onClick = onExitMatch,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(TacticalObsidian.copy(alpha = 0.72f))
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "خروج من المباراة", tint = Color.White)
                }

                // Center Round & Score Pill
                Surface(
                    color = TacticalObsidian.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.border(1.dp, TacticalBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "${snap.alphaScore}",
                                style = MaterialTheme.typography.titleLarge,
                                color = TacticalCyan
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "R${snap.currentRound} • ${snap.phaseRemainingSec}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TacticalAmber
                                )
                                Text(
                                    text = when (snap.phase) {
                                        RoomStatus.BUY_PHASE -> "مرحلة الشراء"
                                        RoomStatus.COMBAT -> "اشتباك"
                                        RoomStatus.ROUND_END -> "نهاية الجولة"
                                        else -> snap.phase.name
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "${snap.bravoScore}",
                                style = MaterialTheme.typography.titleLarge,
                                color = TacticalCrimson
                            )
                        }

                        // Objective Capture Progress Bar
                        if (snap.alphaObjectiveProgress > 0.01f || snap.bravoObjectiveProgress > 0.01f) {
                            Spacer(Modifier.height(4.dp))
                            val isAlphaLead = snap.alphaObjectiveProgress >= snap.bravoObjectiveProgress
                            LinearProgressIndicator(
                                progress = { if (isAlphaLead) snap.alphaObjectiveProgress else snap.bravoObjectiveProgress },
                                color = if (isAlphaLead) TacticalCyan else TacticalCrimson,
                                trackColor = TacticalSlate,
                                modifier = Modifier.width(140.dp).height(4.dp)
                            )
                        }
                    }
                }

                // Tactical Minimap Radar
                TacticalMinimap(snap = snap)
            }

            // Kill Feed & Kill Bonus Toast
            Column(
                modifier = Modifier.align(Alignment.End),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.End
            ) {
                snap.killFeed.take(3).forEach { entry ->
                    Surface(
                        color = TacticalObsidian.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${entry.killerName} [${entry.weaponName}] ${entry.victimName}" + if (entry.isHeadshot) " ★" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (entry.killerTeam == TeamSide.ALPHA) TacticalCyan else TacticalCrimson,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (snap.lastKillBannerText != null) {
                Surface(
                    color = TacticalAmber.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = snap.lastKillBannerText,
                        style = MaterialTheme.typography.labelLarge,
                        color = TacticalObsidian,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Bottom Controls: Movement Joystick + Health/Ammo/Credits + Combat Actions
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Left: Virtual Joystick
            VirtualJoystick(
                onMove = onMoveInput,
                modifier = Modifier.size(124.dp)
            )

            // Center: HP / Armor / Credits / Weapon Ammo pill
            if (local != null) {
                Surface(
                    color = TacticalObsidian.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .border(1.dp, TacticalBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "HP ${local.hp}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (local.hp > 35) TacticalEmerald else TacticalCrimson
                            )
                            Text(
                                text = "AP ${local.armor}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalCyan
                            )
                            Text(
                                text = "$${local.credits}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TacticalAmber
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val reloading = local.reloadUntilMs > now
                        Text(
                            text = if (reloading) "إعادة تلقيم..." else "${local.activeWeapon.displayNameEn} • ${local.magAmmo}/${local.reserveAmmo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            // Right: Action Cluster (Shop, Switch, Reload, Scope, Fire)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (snap.phase == RoomStatus.BUY_PHASE) {
                        FilledIconButton(
                            onClick = onOpenShop,
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = TacticalAmber),
                            modifier = Modifier.size(48.dp).testTag("open_buy_shop_button")
                        ) {
                            Icon(Icons.Default.ShoppingCart, contentDescription = "فتح المتجر", tint = TacticalObsidian)
                        }
                    }
                    if (local?.activeWeapon?.supportsScope == true) {
                        FilledIconButton(
                            onClick = onToggleScope,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (snap.scopedIn) TacticalAmber else TacticalSlate
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Default.CenterFocusStrong,
                                contentDescription = "منظار القنص",
                                tint = if (snap.scopedIn) TacticalObsidian else Color.White
                            )
                        }
                    }
                    FilledIconButton(
                        onClick = onSwitchWeapon,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = TacticalSlate),
                        modifier = Modifier.size(48.dp).testTag("switch_weapon_button")
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = "تبديل السلاح", tint = Color.White)
                    }
                    FilledIconButton(
                        onClick = onReload,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = TacticalSlate),
                        modifier = Modifier.size(48.dp).testTag("reload_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "إعادة تلقيم", tint = Color.White)
                    }
                }

                // Large Fire Trigger Button (supports tap & hold)
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(TacticalCrimson.copy(alpha = 0.88f))
                        .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val anyPressed = event.changes.any { it.pressed }
                                    onFireChanged(anyPressed)
                                }
                            }
                        }
                        .testTag("fire_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.GpsFixed,
                        contentDescription = "إطلاق النار",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TacticalMinimap(snap: MatchStateSnapshot) {
    val local = snap.localPlayer
    Surface(
        color = TacticalObsidian.copy(alpha = 0.78f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .size(width = 96.dp, height = 74.dp)
            .border(1.dp, TacticalBorder, RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val mapW = TacticalMap.HALF_WIDTH * 2f
            val mapD = TacticalMap.HALF_DEPTH * 2f
            fun toCanvasX(x: Float) = ((x + TacticalMap.HALF_WIDTH) / mapW) * size.width
            fun toCanvasY(z: Float) = ((z + TacticalMap.HALF_DEPTH) / mapD) * size.height

            // Objective circle
            drawCircle(
                color = TacticalAmber.copy(alpha = 0.35f),
                radius = (TacticalMap.OBJECTIVE_RADIUS / mapW) * size.width,
                center = Offset(toCanvasX(TacticalMap.OBJECTIVE_CENTER.x), toCanvasY(TacticalMap.OBJECTIVE_CENTER.z))
            )

            // Obstacles
            for (b in TacticalMap.obstacles) {
                val left = toCanvasX(b.minX)
                val top = toCanvasY(b.minZ)
                val right = toCanvasX(b.maxX)
                val bottom = toCanvasY(b.maxZ)
                drawRect(
                    color = Color(0xFF475569),
                    topLeft = Offset(left, top),
                    size = Size((right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f))
                )
            }

            // Combatants (show teammates always; show enemies if close or in line of sight)
            for (c in snap.combatants) {
                if (!c.alive) continue
                val isSameTeam = local == null || c.team == local.team
                val visibleEnemy = local != null && !isSameTeam &&
                    TacticalMap.hasLineOfSight(local.x, local.z, c.x, c.z)
                if (isSameTeam || visibleEnemy) {
                    val px = toCanvasX(c.x)
                    val py = toCanvasY(c.z)
                    val color = when {
                        c.id == local?.id -> TacticalAmber
                        c.team == TeamSide.ALPHA -> TacticalCyan
                        else -> TacticalCrimson
                    }
                    drawCircle(color = color, radius = if (c.id == local?.id) 4.5f else 3.2f, center = Offset(px, py))
                    if (c.id == local?.id) {
                        drawLine(
                            color = TacticalAmber,
                            start = Offset(px, py),
                            end = Offset(px + cos(c.yaw) * 9f, py + sin(c.yaw) * 9f),
                            strokeWidth = 2f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualJoystick(
    onMove: (forward: Float, right: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    val maxRadiusPx = 110f

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(TacticalObsidian.copy(alpha = 0.55f))
            .border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        knobOffset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        knobOffset = Offset.Zero
                        onMove(0f, 0f)
                    }
                ) { change, dragAmount ->
                    change.consume()
                    val next = knobOffset + dragAmount
                    val len = sqrt(next.x * next.x + next.y * next.y)
                    knobOffset = if (len > maxRadiusPx) {
                        Offset(next.x / len * maxRadiusPx, next.y / len * maxRadiusPx)
                    } else {
                        next
                    }
                    // Up on screen (-Y) = forward (+1), Right on screen (+X) = right (+1)
                    onMove(-knobOffset.y / maxRadiusPx, knobOffset.x / maxRadiusPx)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(knobOffset.x.roundToInt(), knobOffset.y.roundToInt()) }
                .size(46.dp)
                .clip(CircleShape)
                .background(TacticalAmber.copy(alpha = 0.85f))
        )
    }
}
