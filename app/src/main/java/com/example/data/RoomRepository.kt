package com.example.data

import com.example.model.EconomyEngine
import com.example.model.MatchRoom
import com.example.model.RoomPlayerSlot
import com.example.model.RoomStatus
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class RoomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private val roomCodeAlphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing rooms.")

    fun generateRoomCode(): String =
        buildString(6) {
            repeat(6) {
                append(roomCodeAlphabet[Random.nextInt(roomCodeAlphabet.length)])
            }
        }

    fun observeMyRooms(userId: String): Flow<List<MatchRoom>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user room listing." }
        val path = "rooms"
        emitAll(
            db.collection("rooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MatchRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { it.parsedStatus() != RoomStatus.FINISHED }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeRoom(roomCode: String): Flow<MatchRoom?> = flow {
        val uid = requireUserId()
        val normalized = roomCode.trim().uppercase()
        val path = "rooms/$normalized"
        emitAll(
            db.collection("rooms").document(normalized)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        MatchRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createRoom(roomName: String, callsign: String): Result<String> {
        var path = "rooms"
        return try {
            val uid = requireUserId()
            val cleanName = roomName.trim().take(32).let { if (it.length < 2) "Sector 5 Room" else it }
            val cleanCallsign = callsign.trim().take(24).ifBlank { "Operator" }

            var chosenCode = generateRoomCode()
            repeat(4) {
                val existing = db.collection("rooms").document(chosenCode).get().await()
                if (!existing.exists()) return@repeat
                chosenCode = generateRoomCode()
            }

            val docRef = db.collection("rooms").document(chosenCode)
            path = docRef.path
            val spawn = TacticalMap.alphaSpawns.first()
            val hostSlot = RoomPlayerSlot(
                uid = uid,
                callsign = cleanCallsign,
                team = TeamSide.ALPHA.name,
                ready = true,
                alive = true,
                hp = 100L,
                armor = 0L,
                credits = EconomyEngine.STARTING_CREDITS.toLong(),
                weaponId = "PISTOL",
                posX = spawn.x.toDouble(),
                posZ = spawn.z.toDouble(),
                yaw = 0.0
            )
            val payload = mapOf(
                "hostId" to uid,
                "roomName" to cleanName,
                "status" to RoomStatus.WAITING.name,
                "currentRound" to 1L,
                "alphaScore" to 0L,
                "bravoScore" to 0L,
                "phaseEndsAtMs" to 0L,
                "lastRoundWinner" to "",
                "lastRoundReason" to "",
                "memberUids" to listOf(uid),
                "players" to mapOf(uid to hostSlot.toFirestoreMap()),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(chosenCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(roomCode: String, callsign: String): Result<String> {
        val code = roomCode.trim().uppercase()
        var path = "rooms/$code"
        return try {
            val uid = requireUserId()
            require(code.length == 6 && code.all { it in 'A'..'Z' || it in '0'..'9' }) {
                "كود الغرفة يجب أن يتكون من 6 أحرف أو أرقام."
            }
            val docRef = db.collection("rooms").document(code)
            path = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(IllegalStateException("لا توجد غرفة بهذا الكود ($code)."))
            }
            val room = snapshot.toObject(
                MatchRoom::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("تعذر قراءة بيانات الغرفة."))

            if (uid in room.memberUids) {
                return Result.success(code)
            }
            if (room.parsedStatus() != RoomStatus.WAITING) {
                return Result.failure(IllegalStateException("المباراة قد بدأت بالفعل في هذه الغرفة."))
            }
            if (room.memberUids.size >= 10) {
                return Result.failure(IllegalStateException("الغرفة ممتلئة (10/10 لاعبين)."))
            }

            val parsed = room.parsedPlayers()
            val alphaCount = parsed.values.count { it.team == TeamSide.ALPHA.name }
            val bravoCount = parsed.values.count { it.team == TeamSide.BRAVO.name }
            val assignedTeam = if (bravoCount <= alphaCount && bravoCount < 5) TeamSide.BRAVO else TeamSide.ALPHA
            val spawnList = if (assignedTeam == TeamSide.ALPHA) TacticalMap.alphaSpawns else TacticalMap.bravoSpawns
            val spawn = spawnList[(if (assignedTeam == TeamSide.ALPHA) alphaCount else bravoCount).coerceIn(0, 4)]

            val newSlot = RoomPlayerSlot(
                uid = uid,
                callsign = callsign.trim().take(24).ifBlank { "Operator" },
                team = assignedTeam.name,
                ready = false,
                alive = true,
                hp = 100L,
                armor = 0L,
                credits = EconomyEngine.STARTING_CREDITS.toLong(),
                weaponId = "PISTOL",
                posX = spawn.x.toDouble(),
                posZ = spawn.z.toDouble(),
                yaw = if (assignedTeam == TeamSide.ALPHA) 0.0 else Math.PI
            )

            docRef.update(
                mapOf(
                    "memberUids" to (room.memberUids + uid),
                    "players.$uid" to newSlot.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveOrDisbandRoom(room: MatchRoom): Result<Unit> {
        val code = room.roomCode
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("rooms").document(code)
            if (room.hostId == uid && room.parsedStatus() == RoomStatus.WAITING) {
                docRef.delete().await()
            } else if (uid in room.memberUids && uid != room.hostId) {
                docRef.update(
                    mapOf(
                        "memberUids" to room.memberUids.filterNot { it == uid },
                        "players.$uid" to FieldValue.delete(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateOwnSlot(roomCode: String, slot: RoomPlayerSlot): Result<Unit> {
        val code = roomCode.trim().uppercase()
        val path = "rooms/$code"
        return try {
            val uid = requireUserId()
            check(slot.uid == uid) { "Cannot update another player's slot." }
            db.collection("rooms").document(code).update(
                mapOf(
                    "players.$uid" to slot.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun hostTransitionMatch(
        roomCode: String,
        status: RoomStatus,
        currentRound: Int,
        alphaScore: Int,
        bravoScore: Int,
        phaseEndsAtMs: Long,
        lastRoundWinner: String,
        lastRoundReason: String,
        updatedPlayers: Map<String, RoomPlayerSlot>
    ): Result<Unit> {
        val code = roomCode.trim().uppercase()
        val path = "rooms/$code"
        return try {
            requireUserId()
            db.collection("rooms").document(code).update(
                mapOf(
                    "status" to status.name,
                    "currentRound" to currentRound.coerceIn(1, 13).toLong(),
                    "alphaScore" to alphaScore.coerceIn(0, 13).toLong(),
                    "bravoScore" to bravoScore.coerceIn(0, 13).toLong(),
                    "phaseEndsAtMs" to phaseEndsAtMs.coerceAtLeast(0L),
                    "lastRoundWinner" to lastRoundWinner,
                    "lastRoundReason" to lastRoundReason,
                    "players" to updatedPlayers.mapValues { (_, v) -> v.toFirestoreMap() },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
