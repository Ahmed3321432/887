package com.example.engine

import com.example.model.ArmorPurchase
import com.example.model.EconomyEngine
import com.example.model.RoomPlayerSlot
import com.example.model.RoomStatus
import com.example.model.RoundEndReason
import com.example.model.RoundPayoutBreakdown
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.example.model.WeaponId
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class Combatant(
    val id: String,
    val callsign: String,
    val team: TeamSide,
    val isLocalPlayer: Boolean,
    val isBot: Boolean,
    val x: Float,
    val z: Float,
    val yaw: Float,     // radians: 0 = +X, PI/2 = +Z
    val pitch: Float,   // radians: clamped [-0.55, 0.55]
    val hp: Int,
    val armor: Int,
    val alive: Boolean,
    val primaryWeapon: WeaponId?,
    val activeWeapon: WeaponId,
    val magAmmo: Int,
    val reserveAmmo: Int,
    val credits: Int,
    val kills: Int,
    val deaths: Int,
    val streak: Int,
    val roundKills: Int,
    val roundBonusCredits: Int,
    val lastFireTimeMs: Long,
    val reloadUntilMs: Long,
    val hitFlashUntilMs: Long,
    val aiTargetWaypointIdx: Int = 0,
    val aiStrafeSign: Float = 1f,
    val aiThinkCooldownMs: Long = 0L
)

data class BulletTracer(
    val startX: Float,
    val startY: Float,
    val startZ: Float,
    val endX: Float,
    val endY: Float,
    val endZ: Float,
    val isHit: Boolean,
    val expiresAtMs: Long
)

data class KillFeedEntry(
    val id: Long,
    val killerName: String,
    val victimName: String,
    val killerTeam: TeamSide,
    val weaponName: String,
    val isHeadshot: Boolean,
    val timestampMs: Long
)

data class MatchStateSnapshot(
    val roomCode: String,
    val isOnlineRoom: Boolean,
    val isHost: Boolean,
    val phase: RoomStatus,
    val currentRound: Int,
    val maxRoundsToWin: Int,
    val alphaScore: Int,
    val bravoScore: Int,
    val phaseRemainingSec: Int,
    val alphaObjectiveProgress: Float, // 0f..1f
    val bravoObjectiveProgress: Float, // 0f..1f
    val combatants: List<Combatant>,
    val localPlayerId: String,
    val tracers: List<BulletTracer>,
    val killFeed: List<KillFeedEntry>,
    val scopedIn: Boolean,
    val recoilKickOffset: Float,
    val muzzleFlashUntilMs: Long,
    val lastHitMarkerUntilMs: Long,
    val lastKillBannerText: String?,
    val lastRoundWinner: TeamSide?,
    val lastRoundReason: RoundEndReason?,
    val lastPayout: RoundPayoutBreakdown?,
    val matchWinner: TeamSide?
) {
    val localPlayer: Combatant?
        get() = combatants.firstOrNull { it.id == localPlayerId }
}

/**
 * Real-time 5v5 Tactical Match Simulation Engine.
 * Runs at 30-60Hz on client for fluid movement, 3D raycast ballistics, recoil,
 * AI tactical squadbots, objective capture, and EconomyEngine round scoring.
 */
class MatchSimulationEngine(
    private val localPlayerId: String,
    private val localCallsign: String,
    private val roomCode: String,
    private val isOnlineRoom: Boolean,
    private val isHost: Boolean
) {
    companion object {
        const val ROUNDS_TO_WIN = 7
        const val BUY_PHASE_MS = 12_000L
        const val COMBAT_PHASE_MS = 90_000L
        const val ROUND_END_PAUSE_MS = 5_000L
        const val PLAYER_MOVE_SPEED = 5.4f
        const val OBJECTIVE_CAPTURE_RATE = 0.14f // ~7.2s uncontested hold
    }

    private var phase: RoomStatus = RoomStatus.BUY_PHASE
    private var currentRound = 1
    private var alphaScore = 0
    private var bravoScore = 0
    private var alphaLossStreak = 0
    private var bravoLossStreak = 0
    private var phaseEndMs = System.currentTimeMillis() + BUY_PHASE_MS

    private var alphaObjProgress = 0f
    private var bravoObjProgress = 0f

    private var combatants = mutableListOf<Combatant>()
    private val tracers = mutableListOf<BulletTracer>()
    private val killFeed = mutableListOf<KillFeedEntry>()
    private var nextEventId = 1L

    private var scopedIn = false
    private var recoilOffset = 0f
    private var muzzleFlashUntilMs = 0L
    private var lastHitMarkerUntilMs = 0L
    private var lastKillBannerText: String? = null
    private var lastKillBannerUntilMs = 0L
    private var lastRoundWinner: TeamSide? = null
    private var lastRoundReason: RoundEndReason? = null
    private var lastPayout: RoundPayoutBreakdown? = null
    private var matchWinner: TeamSide? = null

    private var localShotSeq = 0L
    private var lastShotHitUid = ""
    private val processedRemoteShots = mutableMapOf<String, Long>()

    // Callback emitted when host needs to push round transition to Firestore
    var onHostPhaseChanged: ((RoomStatus, Int, Int, Int, Long, String, String, List<Combatant>) -> Unit)? = null
    var onLocalDamageHitRemote: ((targetUid: String, shotSeq: Long) -> Unit)? = null

    fun startSoloBotMatch() {
        val alphaNames = listOf(localCallsign, "سيف-02", "صقر-03", "طارق-04", "راشد-05")
        val bravoNames = listOf("فهد-X1", "ذئب-X2", "عقاب-X3", "كاسر-X4", "برق-X5")
        combatants.clear()

        alphaNames.forEachIndexed { idx, name ->
            val sp = TacticalMap.alphaSpawns[idx]
            combatants.add(
                createFreshCombatant(
                    id = if (idx == 0) localPlayerId else "bot_alpha_$idx",
                    callsign = name,
                    team = TeamSide.ALPHA,
                    isLocal = idx == 0,
                    isBot = idx != 0,
                    x = sp.x,
                    z = sp.z,
                    yaw = 0f
                )
            )
        }
        bravoNames.forEachIndexed { idx, name ->
            val sp = TacticalMap.bravoSpawns[idx]
            combatants.add(
                createFreshCombatant(
                    id = "bot_bravo_$idx",
                    callsign = name,
                    team = TeamSide.BRAVO,
                    isLocal = false,
                    isBot = true,
                    x = sp.x,
                    z = sp.z,
                    yaw = PI.toFloat()
                )
            )
        }
        currentRound = 1
        alphaScore = 0
        bravoScore = 0
        alphaLossStreak = 0
        bravoLossStreak = 0
        phase = RoomStatus.BUY_PHASE
        phaseEndMs = System.currentTimeMillis() + BUY_PHASE_MS
        matchWinner = null
    }

    fun syncFromOnlineRoom(
        roomPlayers: Map<String, RoomPlayerSlot>,
        remoteStatus: RoomStatus,
        roundNum: Int,
        aScore: Int,
        bScore: Int,
        remotePhaseEndsAtMs: Long,
        roundWinnerRaw: String,
        roundReasonRaw: String,
        fillWithBots: Boolean
    ) {
        val now = System.currentTimeMillis()
        if (combatants.isEmpty()) {
            // Initialize from room roster
            val alphas = roomPlayers.values.filter { it.team == TeamSide.ALPHA.name }
            val bravos = roomPlayers.values.filter { it.team == TeamSide.BRAVO.name }

            alphas.forEachIndexed { i, slot ->
                val sp = TacticalMap.alphaSpawns[i.coerceIn(0, 4)]
                combatants.add(slotToCombatant(slot, sp.x, sp.z, 0f))
            }
            if (fillWithBots) {
                for (i in alphas.size until 5) {
                    val sp = TacticalMap.alphaSpawns[i]
                    combatants.add(
                        createFreshCombatant("bot_alpha_$i", "حليف-0${i + 1}", TeamSide.ALPHA, false, true, sp.x, sp.z, 0f)
                    )
                }
            }
            bravos.forEachIndexed { i, slot ->
                val sp = TacticalMap.bravoSpawns[i.coerceIn(0, 4)]
                combatants.add(slotToCombatant(slot, sp.x, sp.z, PI.toFloat()))
            }
            if (fillWithBots) {
                for (i in bravos.size until 5) {
                    val sp = TacticalMap.bravoSpawns[i]
                    combatants.add(
                        createFreshCombatant("bot_bravo_$i", "خصم-X${i + 1}", TeamSide.BRAVO, false, true, sp.x, sp.z, PI.toFloat())
                    )
                }
            }
        }

        // Merge remote human positions, weapons, and incoming hits
        for ((uid, slot) in roomPlayers) {
            if (uid == localPlayerId) {
                // If host updated round credits/alive state during phase transition
                val idx = combatants.indexOfFirst { it.id == uid }
                if (idx >= 0 && (!isHost && remoteStatus == RoomStatus.BUY_PHASE && phase != RoomStatus.BUY_PHASE)) {
                    combatants[idx] = combatants[idx].copy(
                        hp = slot.hp.toInt(),
                        armor = slot.armor.toInt(),
                        alive = slot.alive,
                        credits = slot.credits.toInt(),
                        x = slot.posX.toFloat(),
                        z = slot.posZ.toFloat(),
                        yaw = slot.yaw.toFloat()
                    )
                }
                continue
            }
            val idx = combatants.indexOfFirst { it.id == uid }
            if (idx >= 0) {
                val prev = combatants[idx]
                val weapon = WeaponId.fromCode(slot.weaponId)
                combatants[idx] = prev.copy(
                    x = slot.posX.toFloat(),
                    z = slot.posZ.toFloat(),
                    yaw = slot.yaw.toFloat(),
                    hp = slot.hp.toInt(),
                    armor = slot.armor.toInt(),
                    alive = slot.alive,
                    activeWeapon = weapon,
                    credits = slot.credits.toInt(),
                    kills = slot.kills.toInt(),
                    deaths = slot.deaths.toInt()
                )

                // Check if remote player shot local player
                val prevSeq = processedRemoteShots[uid] ?: 0L
                if (slot.lastShotSeq > prevSeq) {
                    processedRemoteShots[uid] = slot.lastShotSeq
                    if (slot.lastShotHitUid == localPlayerId && phase == RoomStatus.COMBAT) {
                        applyDamageToCombatant(
                            victimId = localPlayerId,
                            attackerId = uid,
                            rawDamage = weapon.damage,
                            isHeadshot = false,
                            nowMs = now
                        )
                    }
                }
            }
        }

        if (!isHost) {
            phase = remoteStatus
            currentRound = roundNum
            alphaScore = aScore
            bravoScore = bScore
            if (remotePhaseEndsAtMs > 0L) phaseEndMs = remotePhaseEndsAtMs
            lastRoundWinner = if (roundWinnerRaw.isBlank()) null else TeamSide.fromCode(roundWinnerRaw)
            lastRoundReason = RoundEndReason.fromCode(roundReasonRaw)
            if (remoteStatus == RoomStatus.FINISHED) {
                matchWinner = if (alphaScore >= bravoScore) TeamSide.ALPHA else TeamSide.BRAVO
            }
        }
    }

    private fun slotToCombatant(slot: RoomPlayerSlot, fallbackX: Float, fallbackZ: Float, fallbackYaw: Float): Combatant {
        val weapon = WeaponId.fromCode(slot.weaponId)
        return Combatant(
            id = slot.uid,
            callsign = slot.callsign,
            team = TeamSide.fromCode(slot.team),
            isLocalPlayer = slot.uid == localPlayerId,
            isBot = false,
            x = if (slot.posX == 0.0 && slot.posZ == 0.0) fallbackX else slot.posX.toFloat(),
            z = if (slot.posX == 0.0 && slot.posZ == 0.0) fallbackZ else slot.posZ.toFloat(),
            yaw = fallbackYaw,
            pitch = 0f,
            hp = slot.hp.toInt(),
            armor = slot.armor.toInt(),
            alive = slot.alive,
            primaryWeapon = if (weapon == WeaponId.PISTOL) null else weapon,
            activeWeapon = weapon,
            magAmmo = weapon.magazineSize,
            reserveAmmo = weapon.reserveMax,
            credits = slot.credits.toInt(),
            kills = slot.kills.toInt(),
            deaths = slot.deaths.toInt(),
            streak = slot.streak.toInt(),
            roundKills = 0,
            roundBonusCredits = 0,
            lastFireTimeMs = 0L,
            reloadUntilMs = 0L,
            hitFlashUntilMs = 0L
        )
    }

    private fun createFreshCombatant(
        id: String,
        callsign: String,
        team: TeamSide,
        isLocal: Boolean,
        isBot: Boolean,
        x: Float,
        z: Float,
        yaw: Float
    ): Combatant = Combatant(
        id = id,
        callsign = callsign,
        team = team,
        isLocalPlayer = isLocal,
        isBot = isBot,
        x = x,
        z = z,
        yaw = yaw,
        pitch = 0f,
        hp = 100,
        armor = 0,
        alive = true,
        primaryWeapon = null,
        activeWeapon = WeaponId.PISTOL,
        magAmmo = WeaponId.PISTOL.magazineSize,
        reserveAmmo = WeaponId.PISTOL.reserveMax,
        credits = EconomyEngine.STARTING_CREDITS,
        kills = 0,
        deaths = 0,
        streak = 0,
        roundKills = 0,
        roundBonusCredits = 0,
        lastFireTimeMs = 0L,
        reloadUntilMs = 0L,
        hitFlashUntilMs = 0L
    )

    fun skipBuyPhaseNow() {
        if (phase == RoomStatus.BUY_PHASE && (!isOnlineRoom || isHost)) {
            phase = RoomStatus.COMBAT
            phaseEndMs = System.currentTimeMillis() + COMBAT_PHASE_MS
            emitHostPhase()
        }
    }

    fun buyWeapon(weapon: WeaponId): Boolean {
        if (phase != RoomStatus.BUY_PHASE) return false
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return false
        val me = combatants[idx]
        if (!EconomyEngine.canAffordWeapon(me.credits, weapon)) return false
        val newCredits = me.credits - weapon.price
        combatants[idx] = me.copy(
            credits = newCredits,
            primaryWeapon = if (weapon == WeaponId.PISTOL) me.primaryWeapon else weapon,
            activeWeapon = weapon,
            magAmmo = weapon.magazineSize,
            reserveAmmo = weapon.reserveMax,
            reloadUntilMs = 0L
        )
        return true
    }

    fun buyAmmo(): Boolean {
        if (phase != RoomStatus.BUY_PHASE) return false
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return false
        val me = combatants[idx]
        val w = me.activeWeapon
        if (me.credits < w.ammoPackPrice || me.reserveAmmo >= w.reserveMax) return false
        combatants[idx] = me.copy(
            credits = me.credits - w.ammoPackPrice,
            magAmmo = w.magazineSize,
            reserveAmmo = w.reserveMax
        )
        return true
    }

    fun buyArmor(armor: ArmorPurchase): Boolean {
        if (phase != RoomStatus.BUY_PHASE) return false
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return false
        val me = combatants[idx]
        if (!EconomyEngine.canAffordArmor(me.credits, me.armor, armor)) return false
        combatants[idx] = me.copy(
            credits = me.credits - armor.price,
            armor = armor.armorPoints
        )
        return true
    }

    fun switchWeapon() {
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return
        val me = combatants[idx]
        val next = if (me.activeWeapon == WeaponId.PISTOL && me.primaryWeapon != null) {
            me.primaryWeapon
        } else {
            WeaponId.PISTOL
        }
        if (next != me.activeWeapon) {
            scopedIn = false
            combatants[idx] = me.copy(
                activeWeapon = next,
                magAmmo = next.magazineSize,
                reserveAmmo = min(me.reserveAmmo.coerceAtLeast(next.magazineSize), next.reserveMax),
                reloadUntilMs = 0L
            )
        }
    }

    fun toggleScope() {
        val me = combatants.firstOrNull { it.id == localPlayerId } ?: return
        if (me.activeWeapon.supportsScope && me.alive) {
            scopedIn = !scopedIn
        } else {
            scopedIn = false
        }
    }

    fun startReload() {
        val now = System.currentTimeMillis()
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return
        val me = combatants[idx]
        if (!me.alive || me.reloadUntilMs > now) return
        if (me.magAmmo >= me.activeWeapon.magazineSize || me.reserveAmmo <= 0) return
        scopedIn = false
        combatants[idx] = me.copy(reloadUntilMs = now + me.activeWeapon.reloadDurationMs)
    }

    fun applyLookDelta(deltaYawRad: Float, deltaPitchRad: Float) {
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return
        val me = combatants[idx]
        if (!me.alive) return
        val sensScale = if (scopedIn) 0.42f else 1f
        combatants[idx] = me.copy(
            yaw = me.yaw + deltaYawRad * sensScale,
            pitch = (me.pitch + deltaPitchRad * sensScale).coerceIn(-0.48f, 0.48f)
        )
    }

    /**
     * Fires local player's weapon if cooldown and ammo allow. Returns true if a shot was fired.
     */
    fun fireLocalPlayer(): Boolean {
        if (phase != RoomStatus.COMBAT) return false
        val now = System.currentTimeMillis()
        val idx = combatants.indexOfFirst { it.id == localPlayerId }
        if (idx < 0) return false
        val me = combatants[idx]
        if (!me.alive || me.reloadUntilMs > now) return false
        if (now - me.lastFireTimeMs < me.activeWeapon.fireIntervalMs) return false
        if (me.magAmmo <= 0) {
            startReload()
            return false
        }

        val w = me.activeWeapon
        val remainingMag = me.magAmmo - 1
        combatants[idx] = me.copy(
            magAmmo = remainingMag,
            lastFireTimeMs = now,
            pitch = (me.pitch + w.recoilKick * 0.45f).coerceIn(-0.48f, 0.48f)
        )
        recoilOffset = (recoilOffset + w.recoilKick).coerceAtMost(0.18f)
        muzzleFlashUntilMs = now + 75L
        localShotSeq++
        lastShotHitUid = ""

        performBallisticRay(me, w, now, isLocal = true)

        if (remainingMag == 0 && me.reserveAmmo > 0) {
            combatants[idx] = combatants[idx].copy(reloadUntilMs = now + w.reloadDurationMs)
        }
        return true
    }

    fun step(dtSec: Float, moveForward: Float, moveRight: Float, firingHeld: Boolean) {
        val now = System.currentTimeMillis()
        val clampedDt = dtSec.coerceIn(0.001f, 0.05f)

        // Expire transient visual effects
        tracers.removeAll { it.expiresAtMs <= now }
        recoilOffset = max(0f, recoilOffset - clampedDt * 0.35f)
        if (now > lastKillBannerUntilMs) lastKillBannerText = null

        // Complete pending reloads
        for (i in combatants.indices) {
            val c = combatants[i]
            if (c.reloadUntilMs in 1..now) {
                val needed = c.activeWeapon.magazineSize - c.magAmmo
                val transfer = min(needed, c.reserveAmmo)
                combatants[i] = c.copy(
                    magAmmo = c.magAmmo + transfer,
                    reserveAmmo = c.reserveAmmo - transfer,
                    reloadUntilMs = 0L
                )
            }
        }

        // Local player movement (enabled in COMBAT, locked in BUY_PHASE near spawn)
        val localIdx = combatants.indexOfFirst { it.id == localPlayerId }
        if (localIdx >= 0 && combatants[localIdx].alive && phase == RoomStatus.COMBAT) {
            val me = combatants[localIdx]
            val mag = sqrt(moveForward * moveForward + moveRight * moveRight)
            if (mag > 0.05f) {
                val nf = moveForward / max(1f, mag)
                val nr = moveRight / max(1f, mag)
                val fwdX = cos(me.yaw)
                val fwdZ = sin(me.yaw)
                val rightX = -sin(me.yaw)
                val rightZ = cos(me.yaw)
                val stepDist = PLAYER_MOVE_SPEED * clampedDt
                val targetX = me.x + (fwdX * nf + rightX * nr) * stepDist
                val targetZ = me.z + (fwdZ * nf + rightZ * nr) * stepDist
                val resolved = TacticalMap.resolveMovement(targetX, targetZ)
                combatants[localIdx] = me.copy(x = resolved.x, z = resolved.z)
            }
            if (firingHeld) {
                fireLocalPlayer()
            }
        }

        // Update AI bots and objective capture during COMBAT
        if (phase == RoomStatus.COMBAT) {
            updateBots(clampedDt, now)
            updateObjectiveProgress(clampedDt)
        }

        // Check phase transitions (authoritative in Solo or Online Host)
        if (!isOnlineRoom || isHost) {
            checkPhaseTransitions(now)
        }
    }

    private fun updateBots(dtSec: Float, now: Long) {
        for (i in combatants.indices) {
            val bot = combatants[i]
            if (!bot.isBot || !bot.alive) continue

            // Find closest visible enemy
            val enemies = combatants.filter { it.team != bot.team && it.alive }
            var visibleTarget: Combatant? = null
            var closestDist = Float.MAX_VALUE
            for (e in enemies) {
                val dx = e.x - bot.x
                val dz = e.z - bot.z
                val d = sqrt(dx * dx + dz * dz)
                if (d < closestDist && TacticalMap.hasLineOfSight(bot.x, bot.z, e.x, e.z)) {
                    closestDist = d
                    visibleTarget = e
                }
            }

            if (visibleTarget != null) {
                val aimYaw = atan2(visibleTarget.z - bot.z, visibleTarget.x - bot.x)
                // Strafe slightly in firefight
                val strafeX = -sin(aimYaw) * bot.aiStrafeSign * 2.1f * dtSec
                val strafeZ = cos(aimYaw) * bot.aiStrafeSign * 2.1f * dtSec
                val approachScale = if (closestDist > bot.activeWeapon.effectiveRangeM * 0.55f) 2.5f * dtSec else 0f
                val targetPos = TacticalMap.resolveMovement(
                    bot.x + strafeX + cos(aimYaw) * approachScale,
                    bot.z + strafeZ + sin(aimYaw) * approachScale
                )
                val newStrafe = if (now > bot.aiThinkCooldownMs) -bot.aiStrafeSign else bot.aiStrafeSign
                val nextCooldown = if (now > bot.aiThinkCooldownMs) now + 1400L + Random.nextLong(900L) else bot.aiThinkCooldownMs

                combatants[i] = bot.copy(
                    x = targetPos.x,
                    z = targetPos.z,
                    yaw = aimYaw,
                    aiStrafeSign = newStrafe,
                    aiThinkCooldownMs = nextCooldown
                )

                // Fire with tactical burst pacing (never instant-aimbot lethal)
                val botFireGap = max(bot.activeWeapon.fireIntervalMs + 190L, 320L)
                if (bot.reloadUntilMs <= now && now - bot.lastFireTimeMs >= botFireGap && closestDist <= bot.activeWeapon.effectiveRangeM) {
                    val freshBot = combatants[i]
                    if (freshBot.magAmmo > 0) {
                        combatants[i] = freshBot.copy(
                            magAmmo = freshBot.magAmmo - 1,
                            lastFireTimeMs = now
                        )
                        performBallisticRay(freshBot, freshBot.activeWeapon, now, isLocal = false)
                    } else if (freshBot.reserveAmmo > 0) {
                        combatants[i] = freshBot.copy(reloadUntilMs = now + freshBot.activeWeapon.reloadDurationMs)
                    }
                }
            } else {
                // Move toward objective or tactical waypoint
                val wp = if (Random.nextFloat() < 0.01f || now > bot.aiThinkCooldownMs) {
                    val nextIdx = if (Random.nextFloat() < 0.45f) 7 else Random.nextInt(TacticalMap.tacticalWaypoints.size)
                    combatants[i] = bot.copy(
                        aiTargetWaypointIdx = nextIdx,
                        aiThinkCooldownMs = now + 3500L
                    )
                    TacticalMap.tacticalWaypoints[nextIdx]
                } else {
                    TacticalMap.tacticalWaypoints[bot.aiTargetWaypointIdx.coerceIn(0, TacticalMap.tacticalWaypoints.lastIndex)]
                }

                val dx = wp.x - bot.x
                val dz = wp.z - bot.z
                val dist = sqrt(dx * dx + dz * dz)
                if (dist > 1.0f) {
                    val yaw = atan2(dz, dx)
                    val moveDist = (PLAYER_MOVE_SPEED * 0.78f) * dtSec
                    val pos = TacticalMap.resolveMovement(bot.x + (dx / dist) * moveDist, bot.z + (dz / dist) * moveDist)
                    combatants[i] = combatants[i].copy(x = pos.x, z = pos.z, yaw = yaw)
                }
            }
        }
    }

    private fun performBallisticRay(shooter: Combatant, weapon: WeaponId, now: Long, isLocal: Boolean) {
        val ox = shooter.x
        val oy = TacticalMap.EYE_HEIGHT
        val oz = shooter.z

        var anyHit = false
        repeat(weapon.pellets) {
            val spreadYaw = (Random.nextFloat() - 0.5f) * weapon.baseSpreadRad * (if (isLocal && scopedIn) 0.2f else 1.4f)
            val spreadPitch = (Random.nextFloat() - 0.5f) * weapon.baseSpreadRad * (if (isLocal && scopedIn) 0.2f else 1.4f)
            val ry = shooter.yaw + spreadYaw
            val rp = shooter.pitch + spreadPitch
            val cosP = cos(rp)
            val dx = cos(ry) * cosP
            val dy = sin(rp)
            val dz = sin(ry) * cosP

            val wallDist = TacticalMap.raycastWalls(ox, oy, oz, dx, dy, dz, weapon.effectiveRangeM)

            var bestEnemy: Combatant? = null
            var bestDist = wallDist
            var bestHitY = oy + dy * wallDist

            for (target in combatants) {
                if (!target.alive || target.team == shooter.team) continue
                // Ray-cylinder intersection in XZ
                val vx = target.x - ox
                val vz = target.z - oz
                val horizLenSq = dx * dx + dz * dz
                if (horizLenSq < 1e-5f) continue
                val tProj = (vx * dx + vz * dz) / horizLenSq
                if (tProj <= 0.1f || tProj >= bestDist) continue
                val closestX = ox + dx * tProj
                val closestZ = oz + dz * tProj
                val perpDistSq = (target.x - closestX) * (target.x - closestX) + (target.z - closestZ) * (target.z - closestZ)
                val hitRadius = if (isLocal) TacticalMap.AGENT_HIT_RADIUS * 1.15f else TacticalMap.AGENT_HIT_RADIUS
                if (perpDistSq <= hitRadius * hitRadius) {
                    val hitY = oy + dy * tProj
                    if (hitY in 0.05f..TacticalMap.AGENT_HEIGHT) {
                        bestDist = tProj
                        bestEnemy = target
                        bestHitY = hitY
                    }
                }
            }

            val endX = ox + dx * bestDist
            val endY = oy + dy * bestDist
            val endZ = oz + dz * bestDist
            tracers.add(
                BulletTracer(
                    startX = ox + cos(shooter.yaw) * 0.45f,
                    startY = oy - 0.12f,
                    startZ = oz + sin(shooter.yaw) * 0.45f,
                    endX = endX,
                    endY = endY,
                    endZ = endZ,
                    isHit = bestEnemy != null,
                    expiresAtMs = now + 95L
                )
            )

            if (bestEnemy != null) {
                anyHit = true
                val isHeadshot = bestHitY >= 1.42f
                val falloff = (1f - (bestDist / weapon.effectiveRangeM) * 0.35f).coerceIn(0.55f, 1f)
                val dmg = (weapon.damage * falloff * if (isHeadshot) weapon.headshotMultiplier else 1f).toInt()
                if (!bestEnemy.isBot && isOnlineRoom && isLocal) {
                    lastShotHitUid = bestEnemy.id
                    onLocalDamageHitRemote?.invoke(bestEnemy.id, localShotSeq)
                }
                applyDamageToCombatant(
                    victimId = bestEnemy.id,
                    attackerId = shooter.id,
                    rawDamage = dmg,
                    isHeadshot = isHeadshot,
                    nowMs = now
                )
            }
        }
        if (isLocal && anyHit) {
            lastHitMarkerUntilMs = now + 180L
        }
    }

    private fun applyDamageToCombatant(
        victimId: String,
        attackerId: String,
        rawDamage: Int,
        isHeadshot: Boolean,
        nowMs: Long
    ) {
        val vIdx = combatants.indexOfFirst { it.id == victimId }
        if (vIdx < 0) return
        val victim = combatants[vIdx]
        if (!victim.alive) return

        // Armor absorbs 45% of incoming damage
        val armorAbsorb = min(victim.armor, (rawDamage * 0.45f).toInt())
        val hpDamage = (rawDamage - armorAbsorb).coerceAtLeast(1)
        val newArmor = (victim.armor - armorAbsorb).coerceAtLeast(0)
        val newHp = (victim.hp - hpDamage).coerceAtLeast(0)
        val died = newHp == 0

        combatants[vIdx] = victim.copy(
            hp = newHp,
            armor = newArmor,
            alive = !died,
            deaths = if (died) victim.deaths + 1 else victim.deaths,
            streak = if (died) 0 else victim.streak,
            primaryWeapon = if (died) null else victim.primaryWeapon,
            activeWeapon = if (died) WeaponId.PISTOL else victim.activeWeapon,
            hitFlashUntilMs = nowMs + 160L
        )

        if (died) {
            val aIdx = combatants.indexOfFirst { it.id == attackerId }
            if (aIdx >= 0) {
                val attacker = combatants[aIdx]
                val newStreak = attacker.streak + 1
                val cleanKill = isHeadshot || attacker.hp >= 75
                val (basePay, bonusPay) = EconomyEngine.calculateKillReward(
                    weapon = attacker.activeWeapon,
                    wasHeadshotOrClean = cleanKill,
                    newKillStreak = newStreak
                )
                combatants[aIdx] = attacker.copy(
                    kills = attacker.kills + 1,
                    streak = newStreak,
                    roundKills = attacker.roundKills + 1,
                    roundBonusCredits = attacker.roundBonusCredits + bonusPay,
                    credits = (attacker.credits + basePay).coerceAtMost(EconomyEngine.MAX_CREDITS)
                )
                killFeed.add(
                    0,
                    KillFeedEntry(
                        id = nextEventId++,
                        killerName = attacker.callsign,
                        victimName = victim.callsign,
                        killerTeam = attacker.team,
                        weaponName = attacker.activeWeapon.displayNameEn,
                        isHeadshot = isHeadshot,
                        timestampMs = nowMs
                    )
                )
                if (killFeed.size > 5) killFeed.removeAt(killFeed.lastIndex)

                if (attacker.id == localPlayerId) {
                    val bonusTag = if (isHeadshot) "إصابة رأس +$${basePay + bonusPay}" else "+$${basePay + bonusPay}"
                    lastKillBannerText = "${victim.callsign} • $bonusTag"
                    lastKillBannerUntilMs = nowMs + 2200L
                }
            }
        }
    }

    private fun updateObjectiveProgress(dtSec: Float) {
        val obj = TacticalMap.OBJECTIVE_CENTER
        val rSq = TacticalMap.OBJECTIVE_RADIUS * TacticalMap.OBJECTIVE_RADIUS
        val alphaInZone = combatants.any {
            it.alive && it.team == TeamSide.ALPHA &&
                ((it.x - obj.x) * (it.x - obj.x) + (it.z - obj.z) * (it.z - obj.z)) <= rSq
        }
        val bravoInZone = combatants.any {
            it.alive && it.team == TeamSide.BRAVO &&
                ((it.x - obj.x) * (it.x - obj.x) + (it.z - obj.z) * (it.z - obj.z)) <= rSq
        }
        if (alphaInZone && !bravoInZone) {
            alphaObjProgress = (alphaObjProgress + OBJECTIVE_CAPTURE_RATE * dtSec).coerceIn(0f, 1f)
            bravoObjProgress = (bravoObjProgress - OBJECTIVE_CAPTURE_RATE * 0.5f * dtSec).coerceIn(0f, 1f)
        } else if (bravoInZone && !alphaInZone) {
            bravoObjProgress = (bravoObjProgress + OBJECTIVE_CAPTURE_RATE * dtSec).coerceIn(0f, 1f)
            alphaObjProgress = (alphaObjProgress - OBJECTIVE_CAPTURE_RATE * 0.5f * dtSec).coerceIn(0f, 1f)
        }
    }

    private fun checkPhaseTransitions(now: Long) {
        when (phase) {
            RoomStatus.BUY_PHASE -> {
                if (now >= phaseEndMs) {
                    // Bots buy tactical gear based on their credits!
                    equipBotsForRound()
                    phase = RoomStatus.COMBAT
                    phaseEndMs = now + COMBAT_PHASE_MS
                    emitHostPhase()
                }
            }
            RoomStatus.COMBAT -> {
                val alphaAlive = combatants.count { it.team == TeamSide.ALPHA && it.alive }
                val bravoAlive = combatants.count { it.team == TeamSide.BRAVO && it.alive }
                when {
                    alphaAlive == 0 -> finishRound(TeamSide.BRAVO, RoundEndReason.ELIMINATION, now)
                    bravoAlive == 0 -> finishRound(TeamSide.ALPHA, RoundEndReason.ELIMINATION, now)
                    alphaObjProgress >= 1f -> finishRound(TeamSide.ALPHA, RoundEndReason.OBJECTIVE, now)
                    bravoObjProgress >= 1f -> finishRound(TeamSide.BRAVO, RoundEndReason.OBJECTIVE, now)
                    now >= phaseEndMs -> {
                        val winner = if (alphaAlive >= bravoAlive) TeamSide.ALPHA else TeamSide.BRAVO
                        finishRound(winner, RoundEndReason.TIME, now)
                    }
                }
            }
            RoomStatus.ROUND_END -> {
                if (now >= phaseEndMs) {
                    if (alphaScore >= ROUNDS_TO_WIN || bravoScore >= ROUNDS_TO_WIN) {
                        phase = RoomStatus.FINISHED
                        matchWinner = if (alphaScore >= ROUNDS_TO_WIN) TeamSide.ALPHA else TeamSide.BRAVO
                        emitHostPhase()
                    } else {
                        startNextRound(now)
                    }
                }
            }
            else -> Unit
        }
    }

    private fun equipBotsForRound() {
        for (i in combatants.indices) {
            val bot = combatants[i]
            if (!bot.isBot) continue
            var credits = bot.credits
            var weapon = bot.primaryWeapon ?: WeaponId.PISTOL
            if (bot.primaryWeapon == null) {
                val desired = when {
                    credits >= WeaponId.SNIPER.price && Random.nextFloat() < 0.25f -> WeaponId.SNIPER
                    credits >= WeaponId.RIFLE.price -> WeaponId.RIFLE
                    credits >= WeaponId.SHOTGUN.price && Random.nextFloat() < 0.35f -> WeaponId.SHOTGUN
                    credits >= WeaponId.SMG.price -> WeaponId.SMG
                    else -> WeaponId.PISTOL
                }
                if (desired != WeaponId.PISTOL && credits >= desired.price) {
                    credits -= desired.price
                    weapon = desired
                }
            }
            var armor = bot.armor
            if (armor < 50 && credits >= ArmorPurchase.TACTICAL_KEVLAR.price) {
                credits -= ArmorPurchase.TACTICAL_KEVLAR.price
                armor = ArmorPurchase.TACTICAL_KEVLAR.armorPoints
            } else if (armor < 25 && credits >= ArmorPurchase.LIGHT_VEST.price) {
                credits -= ArmorPurchase.LIGHT_VEST.price
                armor = ArmorPurchase.LIGHT_VEST.armorPoints
            }
            combatants[i] = bot.copy(
                credits = credits,
                armor = armor,
                primaryWeapon = if (weapon == WeaponId.PISTOL) null else weapon,
                activeWeapon = weapon,
                magAmmo = weapon.magazineSize,
                reserveAmmo = weapon.reserveMax
            )
        }
    }

    private fun finishRound(winner: TeamSide, reason: RoundEndReason, now: Long) {
        if (winner == TeamSide.ALPHA) {
            alphaScore++
            alphaLossStreak = 0
            bravoLossStreak++
        } else {
            bravoScore++
            bravoLossStreak = 0
            alphaLossStreak++
        }

        lastRoundWinner = winner
        lastRoundReason = reason
        scopedIn = false

        for (i in combatants.indices) {
            val c = combatants[i]
            val won = c.team == winner
            val streak = if (c.team == TeamSide.ALPHA) alphaLossStreak else bravoLossStreak
            val breakdown = EconomyEngine.computeRoundEndCredits(
                currentCredits = c.credits,
                wonRound = won,
                reason = reason,
                teamConsecutiveLosses = streak,
                roundKills = c.roundKills,
                roundCleanOrStreakBonus = c.roundBonusCredits,
                survivedRound = c.alive
            )
            if (c.id == localPlayerId) {
                lastPayout = breakdown
            }
            combatants[i] = c.copy(credits = breakdown.newCredits)
        }

        phase = RoomStatus.ROUND_END
        phaseEndMs = now + ROUND_END_PAUSE_MS
        emitHostPhase()
    }

    private fun startNextRound(now: Long) {
        currentRound++
        alphaObjProgress = 0f
        bravoObjProgress = 0f
        lastPayout = null
        var alphaIdx = 0
        var bravoIdx = 0

        for (i in combatants.indices) {
            val c = combatants[i]
            val sp = if (c.team == TeamSide.ALPHA) {
                TacticalMap.alphaSpawns[(alphaIdx++).coerceIn(0, 4)]
            } else {
                TacticalMap.bravoSpawns[(bravoIdx++).coerceIn(0, 4)]
            }
            val startWeapon = c.primaryWeapon ?: WeaponId.PISTOL
            combatants[i] = c.copy(
                x = sp.x,
                z = sp.z,
                yaw = if (c.team == TeamSide.ALPHA) 0f else PI.toFloat(),
                pitch = 0f,
                hp = 100,
                alive = true,
                activeWeapon = startWeapon,
                magAmmo = startWeapon.magazineSize,
                reserveAmmo = startWeapon.reserveMax,
                roundKills = 0,
                roundBonusCredits = 0,
                reloadUntilMs = 0L
            )
        }
        phase = RoomStatus.BUY_PHASE
        phaseEndMs = now + BUY_PHASE_MS
        emitHostPhase()
    }

    private fun emitHostPhase() {
        onHostPhaseChanged?.invoke(
            phase,
            currentRound,
            alphaScore,
            bravoScore,
            phaseEndMs,
            lastRoundWinner?.name.orEmpty(),
            lastRoundReason?.name.orEmpty(),
            combatants.filter { !it.isBot }
        )
    }

    fun getLocalSyncPayload(): Pair<Long, String> = localShotSeq to lastShotHitUid

    fun snapshot(): MatchStateSnapshot {
        val now = System.currentTimeMillis()
        val remSec = ((phaseEndMs - now).coerceAtLeast(0L) / 1000L).toInt()
        return MatchStateSnapshot(
            roomCode = roomCode,
            isOnlineRoom = isOnlineRoom,
            isHost = isHost,
            phase = phase,
            currentRound = currentRound,
            maxRoundsToWin = ROUNDS_TO_WIN,
            alphaScore = alphaScore,
            bravoScore = bravoScore,
            phaseRemainingSec = remSec,
            alphaObjectiveProgress = alphaObjProgress,
            bravoObjectiveProgress = bravoObjProgress,
            combatants = combatants.toList(),
            localPlayerId = localPlayerId,
            tracers = tracers.toList(),
            killFeed = killFeed.toList(),
            scopedIn = scopedIn,
            recoilKickOffset = recoilOffset,
            muzzleFlashUntilMs = muzzleFlashUntilMs,
            lastHitMarkerUntilMs = lastHitMarkerUntilMs,
            lastKillBannerText = lastKillBannerText,
            lastRoundWinner = lastRoundWinner,
            lastRoundReason = lastRoundReason,
            lastPayout = lastPayout,
            matchWinner = matchWinner
        )
    }
}
