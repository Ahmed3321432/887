package com.example.ui.lobby

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ProfileRepository
import com.example.data.RoomRepository
import com.example.model.MatchRecord
import com.example.model.MatchRoom
import com.example.model.RoomPlayerSlot
import com.example.model.RoomStatus
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.example.model.UserProfile
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

class LobbyViewModel(
    private val profileRepository: ProfileRepository,
    private val roomRepository: RoomRepository,
    val currentUserId: String,
    defaultDisplayName: String
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = profileRepository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Profile observe error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل الملف الشخصي"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val matchHistoryState: StateFlow<UiState<List<MatchRecord>>> = profileRepository.observeMatchHistory(currentUserId)
        .map<List<MatchRecord>, UiState<List<MatchRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "History observe error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل سجل المباريات"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val myRoomsState: StateFlow<UiState<List<MatchRoom>>> = roomRepository.observeMyRooms(currentUserId)
        .map<List<MatchRoom>, UiState<List<MatchRoom>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Rooms observe error", root)
            emit(UiState.Error(root.message ?: "تعذر تحميل الغرف"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _activeRoom = MutableStateFlow<MatchRoom?>(null)
    val activeRoom: StateFlow<MatchRoom?> = _activeRoom.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var roomWatchJob: Job? = null

    init {
        viewModelScope.launch {
            profileRepository.ensureProfileExists(defaultDisplayName)
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun updateCallsign(newCallsign: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = profileRepository.updateCallsign(newCallsign)
            _isBusy.value = false
            res.onSuccess { _actionMessage.value = "تم تحديث الاسم الحركي بنجاح" }
                .onFailure { _actionMessage.value = it.localizedMessage ?: "تعذر تحديث الاسم" }
        }
    }

    fun createRoom(roomName: String, callsign: String, onRoomEntered: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = roomRepository.createRoom(roomName, callsign)
            _isBusy.value = false
            res.onSuccess { code ->
                watchRoom(code)
                onRoomEntered(code)
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "تعذر إنشاء الغرفة"
            }
        }
    }

    fun joinRoomByCode(code: String, callsign: String, onRoomEntered: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = roomRepository.joinRoomByCode(code, callsign)
            _isBusy.value = false
            res.onSuccess { joinedCode ->
                watchRoom(joinedCode)
                onRoomEntered(joinedCode)
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "تعذر الانضمام للغرفة"
            }
        }
    }

    fun watchRoom(roomCode: String) {
        roomWatchJob?.cancel()
        roomWatchJob = viewModelScope.launch {
            roomRepository.observeRoom(roomCode)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    _actionMessage.value = (firestoreError ?: error).message ?: "فقدان الاتصال بالغرفة"
                    _activeRoom.value = null
                }
                .collect { room ->
                    _activeRoom.value = room
                }
        }
    }

    fun stopWatchingRoom() {
        roomWatchJob?.cancel()
        roomWatchJob = null
        _activeRoom.value = null
    }

    fun toggleReady(room: MatchRoom) {
        val current = room.parsedPlayers()[currentUserId] ?: return
        viewModelScope.launch {
            roomRepository.updateOwnSlot(
                room.roomCode,
                current.copy(ready = !current.ready)
            ).onFailure {
                _actionMessage.value = it.localizedMessage ?: "تعذر تغيير حالة الجاهزية"
            }
        }
    }

    fun switchTeam(room: MatchRoom) {
        if (room.parsedStatus() != RoomStatus.WAITING) return
        val slots = room.parsedPlayers()
        val me = slots[currentUserId] ?: return
        val targetTeam = if (me.team == TeamSide.ALPHA.name) TeamSide.BRAVO else TeamSide.ALPHA
        val targetCount = slots.values.count { it.team == targetTeam.name }
        if (targetCount >= 5) {
            _actionMessage.value = "الفريق ${targetTeam.name} ممتلئ (5/5)"
            return
        }
        val spawn = if (targetTeam == TeamSide.ALPHA) {
            TacticalMap.alphaSpawns[targetCount]
        } else {
            TacticalMap.bravoSpawns[targetCount]
        }
        viewModelScope.launch {
            roomRepository.updateOwnSlot(
                room.roomCode,
                me.copy(
                    team = targetTeam.name,
                    posX = spawn.x.toDouble(),
                    posZ = spawn.z.toDouble(),
                    yaw = if (targetTeam == TeamSide.ALPHA) 0.0 else Math.PI
                )
            ).onFailure {
                _actionMessage.value = it.localizedMessage ?: "تعذر تبديل الفريق"
            }
        }
    }

    fun startOnlineMatchAsHost(room: MatchRoom) {
        if (room.hostId != currentUserId) return
        val slots = room.parsedPlayers()
        val everyoneReady = slots.values.all { it.ready || it.uid == room.hostId }
        if (!everyoneReady) {
            _actionMessage.value = "بانتظار جاهزية جميع اللاعبين في الغرفة"
            return
        }
        val resetPlayers = mutableMapOf<String, RoomPlayerSlot>()
        var aIdx = 0
        var bIdx = 0
        for ((uid, slot) in slots) {
            val isAlpha = slot.team == TeamSide.ALPHA.name
            val sp = if (isAlpha) TacticalMap.alphaSpawns[(aIdx++).coerceIn(0, 4)] else TacticalMap.bravoSpawns[(bIdx++).coerceIn(0, 4)]
            resetPlayers[uid] = slot.copy(
                alive = true,
                hp = 100L,
                armor = 0L,
                credits = 800L,
                weaponId = "PISTOL",
                kills = 0L,
                deaths = 0L,
                streak = 0L,
                posX = sp.x.toDouble(),
                posZ = sp.z.toDouble(),
                yaw = if (isAlpha) 0.0 else Math.PI,
                lastShotSeq = 0L,
                lastShotHitUid = ""
            )
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = roomRepository.hostTransitionMatch(
                roomCode = room.roomCode,
                status = RoomStatus.BUY_PHASE,
                currentRound = 1,
                alphaScore = 0,
                bravoScore = 0,
                phaseEndsAtMs = System.currentTimeMillis() + 12_000L,
                lastRoundWinner = "",
                lastRoundReason = "",
                updatedPlayers = resetPlayers
            )
            _isBusy.value = false
            res.onFailure {
                _actionMessage.value = it.localizedMessage ?: "تعذر بدء المباراة"
            }
        }
    }

    fun leaveRoom(room: MatchRoom, onLeft: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            roomRepository.leaveOrDisbandRoom(room)
            _isBusy.value = false
            stopWatchingRoom()
            onLeft()
        }
    }

    private companion object {
        const val TAG = "LobbyVM"
    }
}
