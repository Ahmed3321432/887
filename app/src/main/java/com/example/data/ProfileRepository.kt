package com.example.data

import com.example.model.MatchRecord
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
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

    fun observeMatchHistory(userId: String): Flow<List<MatchRecord>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user match history observation." }
        val path = "users/$uid/matchHistory"
        emitAll(
            db.collection("users").document(uid).collection("matchHistory")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(15)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MatchRecord::class.java,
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
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(defaultCallsign: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeCallsign = defaultCallsign.trim().take(24).ifBlank { "Operator" }
                    .let { if (it.length < 2) "Op$it" else it }
                val payload = mapOf(
                    "userId" to uid,
                    "callsign" to safeCallsign,
                    "matchesPlayed" to 0L,
                    "matchesWon" to 0L,
                    "totalKills" to 0L,
                    "totalDeaths" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCallsign(callsign: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val clean = callsign.trim().take(24)
            require(clean.length in 2..24) { "Callsign must be between 2 and 24 characters." }
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            docRef.update(
                mapOf(
                    "callsign" to clean,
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

    suspend fun recordMatchResult(
        roomCode: String,
        mode: String,
        alphaScore: Int,
        bravoScore: Int,
        playerTeam: String,
        won: Boolean,
        kills: Int,
        deaths: Int,
        finalCredits: Int
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            val historyRef = userRef.collection("matchHistory").document()
            path = historyRef.path

            val safeMode = if (mode == "ONLINE_ROOM") "ONLINE_ROOM" else "BOT_MATCH"
            val safeTeam = if (playerTeam == "BRAVO") "BRAVO" else "ALPHA"
            val safeCode = roomCode.trim().take(12).ifBlank { "BOT5V5" }

            val batch = db.batch()
            batch.set(
                historyRef,
                mapOf(
                    "userId" to uid,
                    "roomCode" to safeCode,
                    "mode" to safeMode,
                    "alphaScore" to alphaScore.coerceIn(0, 20).toLong(),
                    "bravoScore" to bravoScore.coerceIn(0, 20).toLong(),
                    "playerTeam" to safeTeam,
                    "won" to won,
                    "kills" to kills.coerceIn(0, 100).toLong(),
                    "deaths" to deaths.coerceIn(0, 100).toLong(),
                    "finalCredits" to finalCredits.coerceIn(0, 25000).toLong(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "matchesPlayed" to FieldValue.increment(1L),
                    "matchesWon" to FieldValue.increment(if (won) 1L else 0L),
                    "totalKills" to FieldValue.increment(kills.coerceAtLeast(0).toLong()),
                    "totalDeaths" to FieldValue.increment(deaths.coerceAtLeast(0).toLong()),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
