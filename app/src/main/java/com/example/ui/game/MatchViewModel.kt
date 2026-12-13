package com.example.ui.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ProfileRepository
import com.example.data.RoomRepository
import com.example.engine.MatchSimulationEngine
import com.example.engine.MatchStateSnapshot
import com.example.model.ArmorPurchase
import com.example.model.MatchRoom
import com.example.model.RoomPlayerSlot
import com.example.model.RoomStatus
import com.example.model.TeamSide
import com.example.model.WeaponId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MatchViewModel(
    private val profileRepository: ProfileRepository?,
    private val roomRepository: RoomRepository?,
    private val currentUserId: String,
    private val callsign: String,
    initialOnlineRoom: MatchRoom?,
    private val fillWithBots: Boolean
) : ViewModel() {

    private val isOnline = initialOnlineRoom != null
    private val isHost = initialOnlineRoom == null || initialOnlineRoom.hostId == currentUserId
    private val roomCode = initialOnlineRoom?.roomCode ?: "BOT5V5"

    private val engine = MatchSimulationEngine(
        localPlayerId = currentUserId,
        localCallsign = callsign,
        roomCode = roomCode,
        isOnlineRoom = isOnline,
        isHost = isHost
    )

    private val _snapshot = MutableStateFlow(engine.snapshot())
    val snapshot: StateFlow<MatchStateSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var moveForward = 0f

    @Volatile
    private var moveRight = 0f

    @Volatile
    private var firingHeld = false

    private var simJob: Job? = null
    private var remoteObserveJob: Job? = null
    private var recordedFinalMatch = false
    private var lastRemoteSyncMs = 0L

    init {
        if (initialOnlineRoom == null) {
            engine.startSoloBotMatch()
        } else {
            engine.syncFromOnlineRoom(
                roomPlayers = initialOnlineRoom.parsedPlayers(),
                remoteStatus = initialOnlineRoom.parsedStatus(),
                roundNum = initialOnlineRoom.currentRound.toInt(),
                aScore = initialOnlineRoom.alphaScore.toInt(),
                bScore = initialOnlineRoom.bravoScore.toInt(),
                remotePhaseEndsAtMs = initialOnlineRoom.phaseEndsAtMs,
                roundWinnerRaw = initialOnlineRoom.lastRoundWinner,
                roundReasonRaw = initialOnlineRoom.lastRoundReason,
                fillWithBots = fillWithBots
            )
            setupOnlineCallbacks(initialOnlineRoom.roomCode)
            observeOnlineRoom(initialOnlineRoom.roomCode)
        }
        _snapshot.value = engine.snapshot()
        startLoop()
    }

    private fun setupOnlineCallbacks(code: String) {
        if (isHost) {
            engine.onHostPhaseChanged = { status, round, aScore, bScore, endsMs, winner, reason, humanCombatants ->
                viewModelScope.launch {
                    val slotMap = humanCombatants.associate { c ->
                        val (shotSeq, hitUid) = if (c.id == currentUserId) engine.getLocalSyncPayload() else (0L to "")
                        c.id to RoomPlayerSlot(
                            uid = c.id,
                            callsign = c.callsign,
                            team = c.team.name,
                            ready = true,
                            alive = c.alive,
                            hp = c.hp.toLong(),
                            armor = c.armor.toLong(),
                            credits = c.credits.toLong(),
                            weaponId = c.activeWeapon.name,
                            kills = c.kills.toLong(),
                            deaths = c.deaths.toLong(),
                            streak = c.streak.toLong(),
                            posX = c.x.toDouble(),
                            posZ = c.z.toDouble(),
                            yaw = c.yaw.toDouble(),
                            lastShotSeq = shotSeq,
                            lastShotHitUid = hitUid
                        )
                    }
                    roomRepository?.hostTransitionMatch(
                        roomCode = code,
                        status = status,
                        currentRound = round,
                        alphaScore = aScore,
                        bravoScore = bScore,
                        phaseEndsAtMs = endsMs,
                        lastRoundWinner = winner,
                        lastRoundReason = reason,
                        updatedPlayers = slotMap
                    )
                }
            }
        }
        engine.onLocalDamageHitRemote = { _, _ ->
            pushLocalSlotToFirestore(forceImmediate = true)
        }
    }

    private fun observeOnlineRoom(code: String) {
        remoteObserveJob = viewModelScope.launch {
            roomRepository?.observeRoom(code)?.collect { room ->
                if (room != null) {
                    engine.syncFromOnlineRoom(
                        roomPlayers = room.parsedPlayers(),
                        remoteStatus = room.parsedStatus(),
                        roundNum = room.currentRound.toInt(),
                        aScore = room.alphaScore.toInt(),
                        bScore = room.bravoScore.toInt(),
                        remotePhaseEndsAtMs = room.phaseEndsAtMs,
                        roundWinnerRaw = room.lastRoundWinner,
                        roundReasonRaw = room.lastRoundReason,
                        fillWithBots = fillWithBots
                    )
                }
            }
        }
    }

    private fun startLoop() {
        simJob = viewModelScope.launch {
            var lastTick = System.currentTimeMillis()
            while (isActive) {
                val now = System.currentTimeMillis()
                val dt = ((now - lastTick).coerceIn(8L, 50L)) / 1000f
                lastTick = now

                engine.step(dt, moveForward, moveRight, firingHeld)
                val snap = engine.snapshot()
                _snapshot.value = snap

                if (isOnline && now - lastRemoteSyncMs >= 160L && snap.phase != RoomStatus.FINISHED) {
                    lastRemoteSyncMs = now
                    pushLocalSlotToFirestore(forceImmediate = false)
                }

                if (snap.phase == RoomStatus.FINISHED && !recordedFinalMatch) {
                    recordedFinalMatch = true
                    persistMatchResult(snap)
                }
                delay(16L)
            }
        }
    }

    private fun pushLocalSlotToFirestore(forceImmediate: Boolean) {
        if (!isOnline) return
        val local = engine.snapshot().localPlayer ?: return
        val (shotSeq, hitUid) = engine.getLocalSyncPayload()
        if (forceImmediate) lastRemoteSyncMs = System.currentTimeMillis()
        viewModelScope.launch {
            roomRepository?.updateOwnSlot(
                roomCode = roomCode,
                slot = RoomPlayerSlot(
                    uid = currentUserId,
                    callsign = local.callsign,
                    team = local.team.name,
                    ready = true,
                    alive = local.alive,
                    hp = local.hp.toLong(),
                    armor = local.armor.toLong(),
                    credits = local.credits.toLong(),
                    weaponId = local.activeWeapon.name,
                    kills = local.kills.toLong(),
                    deaths = local.deaths.toLong(),
                    streak = local.streak.toLong(),
                    posX = local.x.toDouble(),
                    posZ = local.z.toDouble(),
                    yaw = local.yaw.toDouble(),
                    lastShotSeq = shotSeq,
                    lastShotHitUid = hitUid
                )
            )
        }
    }

    private fun persistMatchResult(snap: MatchStateSnapshot) {
        val repo = profileRepository ?: return
        val local = snap.localPlayer ?: return
        val won = snap.matchWinner == local.team
        viewModelScope.launch {
            repo.recordMatchResult(
                roomCode = snap.roomCode,
                mode = if (snap.isOnlineRoom) "ONLINE_ROOM" else "BOT_MATCH",
                alphaScore = snap.alphaScore,
                bravoScore = snap.bravoScore,
                playerTeam = local.team.name,
                won = won,
                kills = local.kills,
                deaths = local.deaths,
                finalCredits = local.credits
            )
        }
    }

    fun setMovement(forward: Float, right: Float) {
        moveForward = forward.coerceIn(-1f, 1f)
        moveRight = right.coerceIn(-1f, 1f)
    }

    fun onLookDrag(deltaX: Float, deltaY: Float) {
        engine.applyLookDelta(deltaX * 0.0042f, -deltaY * 0.0032f)
    }

    fun setFiring(active: Boolean) {
        firingHeld = active
        if (active) {
            engine.fireLocalPlayer()
        }
    }

    fun reload() = engine.startReload()
    fun switchWeapon() = engine.switchWeapon()
    fun toggleScope() = engine.toggleScope()
    fun skipBuyPhase() = engine.skipBuyPhaseNow()

    fun buyWeapon(weapon: WeaponId) {
        if (engine.buyWeapon(weapon)) {
            pushLocalSlotToFirestore(forceImmediate = true)
        }
    }

    fun buyAmmo() {
        engine.buyAmmo()
    }

    fun buyArmor(armor: ArmorPurchase) {
        if (engine.buyArmor(armor)) {
            pushLocalSlotToFirestore(forceImmediate = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        simJob?.cancel()
        remoteObserveJob?.cancel()
    }
}
