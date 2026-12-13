package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class RoomStatus {
    WAITING,
    BUY_PHASE,
    COMBAT,
    ROUND_END,
    FINISHED;

    companion object {
        fun fromCode(raw: String?): RoomStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val callsign: String = "Operator",
    val matchesPlayed: Long = 0L,
    val matchesWon: Long = 0L,
    val totalKills: Long = 0L,
    val totalDeaths: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MatchRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomCode: String = "BOT5V5",
    val mode: String = "BOT_MATCH",
    val alphaScore: Long = 0L,
    val bravoScore: Long = 0L,
    val playerTeam: String = "ALPHA",
    val won: Boolean = false,
    val kills: Long = 0L,
    val deaths: Long = 0L,
    val finalCredits: Long = 800L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

/**
 * Synchronized player slot stored inside MatchRoom.players map (max 10 entries for 5v5).
 * Mirrors the exact 17-key schema validated by firestore.rules.
 */
data class RoomPlayerSlot(
    val uid: String = "",
    val callsign: String = "Operator",
    val team: String = "ALPHA",
    val ready: Boolean = false,
    val alive: Boolean = true,
    val hp: Long = 100L,
    val armor: Long = 0L,
    val credits: Long = 800L,
    val weaponId: String = "PISTOL",
    val kills: Long = 0L,
    val deaths: Long = 0L,
    val streak: Long = 0L,
    val posX: Double = -18.0,
    val posZ: Double = 0.0,
    val yaw: Double = 0.0,
    val lastShotSeq: Long = 0L,
    val lastShotHitUid: String = ""
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "uid" to uid,
        "callsign" to callsign.take(24).ifBlank { "Operator" },
        "team" to team,
        "ready" to ready,
        "alive" to alive,
        "hp" to hp.coerceIn(0L, 100L),
        "armor" to armor.coerceIn(0L, 50L),
        "credits" to credits.coerceIn(0L, 25000L),
        "weaponId" to weaponId,
        "kills" to kills.coerceIn(0L, 100L),
        "deaths" to deaths.coerceIn(0L, 100L),
        "streak" to streak.coerceIn(0L, 50L),
        "posX" to posX.coerceIn(-100.0, 100.0),
        "posZ" to posZ.coerceIn(-100.0, 100.0),
        "yaw" to yaw,
        "lastShotSeq" to lastShotSeq.coerceAtLeast(0L),
        "lastShotHitUid" to lastShotHitUid.take(128)
    )

    companion object {
        fun fromRawMap(map: Map<*, *>): RoomPlayerSlot = RoomPlayerSlot(
            uid = (map["uid"] as? String).orEmpty(),
            callsign = (map["callsign"] as? String).orEmpty().ifBlank { "Operator" },
            team = (map["team"] as? String) ?: "ALPHA",
            ready = (map["ready"] as? Boolean) ?: false,
            alive = (map["alive"] as? Boolean) ?: true,
            hp = (map["hp"] as? Number)?.toLong() ?: 100L,
            armor = (map["armor"] as? Number)?.toLong() ?: 0L,
            credits = (map["credits"] as? Number)?.toLong() ?: 800L,
            weaponId = (map["weaponId"] as? String) ?: "PISTOL",
            kills = (map["kills"] as? Number)?.toLong() ?: 0L,
            deaths = (map["deaths"] as? Number)?.toLong() ?: 0L,
            streak = (map["streak"] as? Number)?.toLong() ?: 0L,
            posX = (map["posX"] as? Number)?.toDouble() ?: -18.0,
            posZ = (map["posZ"] as? Number)?.toDouble() ?: 0.0,
            yaw = (map["yaw"] as? Number)?.toDouble() ?: 0.0,
            lastShotSeq = (map["lastShotSeq"] as? Number)?.toLong() ?: 0L,
            lastShotHitUid = (map["lastShotHitUid"] as? String).orEmpty()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class MatchRoom(
    @DocumentId val roomCode: String = "",
    val hostId: String = "",
    val roomName: String = "Sector Match",
    val status: String = RoomStatus.WAITING.name,
    val currentRound: Long = 1L,
    val alphaScore: Long = 0L,
    val bravoScore: Long = 0L,
    val phaseEndsAtMs: Long = 0L,
    val lastRoundWinner: String = "",
    val lastRoundReason: String = "",
    val memberUids: List<String> = emptyList(),
    val players: Map<String, Map<String, Any>> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedPlayers(): Map<String, RoomPlayerSlot> =
        players.mapValues { (_, raw) -> RoomPlayerSlot.fromRawMap(raw) }

    fun parsedStatus(): RoomStatus = RoomStatus.fromCode(status)
}
