package com.example

import com.example.engine.MatchSimulationEngine
import com.example.model.ArmorPurchase
import com.example.model.EconomyEngine
import com.example.model.RoomPlayerSlot
import com.example.model.RoundEndReason
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.example.model.WeaponId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TacticalCoreUnitTest {

    @Test
    fun economyEngine_enforcesWinLossBonusesAndMinimumFloor() {
        // Loss streak 1 with 0 credits -> Minimum floor ($1,400) applies
        val loss1 = EconomyEngine.computeRoundEndCredits(
            currentCredits = 0,
            wonRound = false,
            reason = RoundEndReason.ELIMINATION,
            teamConsecutiveLosses = 1,
            roundKills = 0,
            roundCleanOrStreakBonus = 0,
            survivedRound = false
        )
        assertEquals(EconomyEngine.MINIMUM_ECONOMY_FLOOR, loss1.newCredits)

        // Win with 2 kills + objective -> $800 + $3000 + $400 + $300 clean/streak bonus
        val winObj = EconomyEngine.computeRoundEndCredits(
            currentCredits = 800,
            wonRound = true,
            reason = RoundEndReason.OBJECTIVE,
            teamConsecutiveLosses = 0,
            roundKills = 2,
            roundCleanOrStreakBonus = 300,
            survivedRound = true
        )
        assertEquals(4500, winObj.newCredits)
    }

    @Test
    fun economyEngine_calculatesKillStreakAndCleanKillRewards() {
        val (base, extra) = EconomyEngine.calculateKillReward(
            weapon = WeaponId.SMG,
            wasHeadshotOrClean = true,
            newKillStreak = 3
        )
        assertEquals(EconomyEngine.BASE_KILL_REWARD + WeaponId.SMG.killBonusExtra, base)
        assertEquals(EconomyEngine.CLEAN_KILL_BONUS + EconomyEngine.STREAK_3_PLUS_BONUS, extra)
    }

    @Test
    fun tacticalMap_resolvesCollisionsAndLineOfSight() {
        // Central mid pillar is at x in [-1.1, 1.1], z in [-1.8, 1.8]
        val resolved = TacticalMap.resolveMovement(0f, 0f)
        assertTrue(resolved.x !in -1.0f..1.0f || resolved.z !in -1.7f..1.7f)

        // Line of sight through mid pillar should be blocked
        assertFalse(TacticalMap.hasLineOfSight(-5f, 0f, 5f, 0f))
        // Open lane in spawn courtyard should have clear LoS
        assertTrue(TacticalMap.hasLineOfSight(-18f, -4f, -18f, 3f))
    }

    @Test
    fun matchSimulationEngine_initializes5v5AndHandlesBuys() {
        val engine = MatchSimulationEngine(
            localPlayerId = "user_1",
            localCallsign = "Viper",
            roomCode = "BOT5V5",
            isOnlineRoom = false,
            isHost = true
        )
        engine.startSoloBotMatch()
        val snap = engine.snapshot()
        assertEquals(10, snap.combatants.size)
        assertEquals(5, snap.combatants.count { it.team == TeamSide.ALPHA })
        assertEquals(5, snap.combatants.count { it.team == TeamSide.BRAVO })

        val local = snap.localPlayer!!
        assertEquals(EconomyEngine.STARTING_CREDITS, local.credits)
        // Cannot afford Rifle ($2700) on round 1 ($800)
        assertFalse(engine.buyWeapon(WeaponId.RIFLE))
        // Can afford Light Vest ($350)
        assertTrue(engine.buyArmor(ArmorPurchase.LIGHT_VEST))
        assertEquals(450, engine.snapshot().localPlayer!!.credits)
        assertEquals(25, engine.snapshot().localPlayer!!.armor)
    }

    @Test
    fun roomPlayerSlot_firestoreMapMatches17Keys() {
        val slot = RoomPlayerSlot(uid = "u1", callsign = "Alpha1", team = "ALPHA")
        val map = slot.toFirestoreMap()
        assertEquals(17, map.size)
        val decoded = RoomPlayerSlot.fromRawMap(map)
        assertEquals("u1", decoded.uid)
        assertEquals("Alpha1", decoded.callsign)
    }
}
