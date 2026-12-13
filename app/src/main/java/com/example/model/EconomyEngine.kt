package com.example.model

enum class TeamSide {
    ALPHA,
    BRAVO;

    fun opposite(): TeamSide = if (this == ALPHA) BRAVO else ALPHA

    companion object {
        fun fromCode(raw: String?): TeamSide =
            entries.firstOrNull { it.name == raw } ?: ALPHA
    }
}

enum class RoundEndReason(val labelAr: String) {
    ELIMINATION("إبادة الفريق المنافس"),
    OBJECTIVE("السيطرة على نقطة الهدف"),
    TIME("انتهاء وقت الجولة");

    companion object {
        fun fromCode(raw: String?): RoundEndReason? =
            entries.firstOrNull { it.name == raw }
    }
}

data class RoundPayoutBreakdown(
    val baseResultBonus: Int,
    val killRewards: Int,
    val cleanAndStreakBonus: Int,
    val objectiveBonus: Int,
    val totalDelta: Int,
    val newCredits: Int,
    val appliedMinFloor: Boolean
)

/**
 * Deterministic Tactical Round & Economy Engine.
 * Enforces starting credits ($800), win/loss payouts, consecutive loss bonus,
 * kill + clean/streak rewards, death equipment penalty, and minimum floor ($1,400)
 * so no player is ever locked out of buying gear.
 */
object EconomyEngine {
    const val STARTING_CREDITS = 800
    const val MAX_CREDITS = 16000
    const val MINIMUM_ECONOMY_FLOOR = 1400
    const val WIN_BONUS = 3000
    const val OBJECTIVE_BONUS = 400
    const val BASE_KILL_REWARD = 300
    const val CLEAN_KILL_BONUS = 150
    const val STREAK_2_BONUS = 150
    const val STREAK_3_PLUS_BONUS = 300

    private val lossBonuses = listOf(1400, 1900, 2400, 2900)

    fun lossBonusForStreak(consecutiveLosses: Int): Int {
        if (consecutiveLosses <= 0) return lossBonuses.first()
        val idx = (consecutiveLosses - 1).coerceIn(0, lossBonuses.lastIndex)
        return lossBonuses[idx]
    }

    fun calculateKillReward(
        weapon: WeaponId,
        wasHeadshotOrClean: Boolean,
        newKillStreak: Int
    ): Pair<Int, Int> {
        val base = BASE_KILL_REWARD + weapon.killBonusExtra
        var extra = 0
        if (wasHeadshotOrClean) extra += CLEAN_KILL_BONUS
        if (newKillStreak == 2) extra += STREAK_2_BONUS
        else if (newKillStreak >= 3) extra += STREAK_3_PLUS_BONUS
        return base to extra
    }

    fun computeRoundEndCredits(
        currentCredits: Int,
        wonRound: Boolean,
        reason: RoundEndReason,
        teamConsecutiveLosses: Int,
        roundKills: Int,
        roundCleanOrStreakBonus: Int,
        survivedRound: Boolean
    ): RoundPayoutBreakdown {
        val baseBonus = if (wonRound) {
            WIN_BONUS
        } else {
            lossBonusForStreak(teamConsecutiveLosses)
        }
        val objBonus = if (wonRound && reason == RoundEndReason.OBJECTIVE) OBJECTIVE_BONUS else 0
        val killPay = roundKills * BASE_KILL_REWARD
        // Surviving saves gear; dying costs small medical/redeploy deduction if rich, while floor protects broke players
        val deathPenalty = if (!survivedRound && currentCredits > 1800) -200 else 0
        val rawTotal = (currentCredits + baseBonus + objBonus + roundCleanOrStreakBonus + deathPenalty)
            .coerceIn(0, MAX_CREDITS)

        val finalCredits = if (!wonRound && rawTotal < MINIMUM_ECONOMY_FLOOR) {
            MINIMUM_ECONOMY_FLOOR
        } else {
            rawTotal
        }
        return RoundPayoutBreakdown(
            baseResultBonus = baseBonus,
            killRewards = killPay,
            cleanAndStreakBonus = roundCleanOrStreakBonus,
            objectiveBonus = objBonus,
            totalDelta = finalCredits - currentCredits,
            newCredits = finalCredits,
            appliedMinFloor = !wonRound && rawTotal < MINIMUM_ECONOMY_FLOOR
        )
    }

    fun canAffordWeapon(credits: Int, weapon: WeaponId): Boolean =
        credits >= weapon.price

    fun canAffordArmor(credits: Int, currentArmor: Int, armor: ArmorPurchase): Boolean =
        credits >= armor.price && currentArmor < armor.armorPoints
}
