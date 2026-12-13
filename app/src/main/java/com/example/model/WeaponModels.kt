package com.example.model

enum class WeaponId(
    val displayNameAr: String,
    val displayNameEn: String,
    val category: String,
    val price: Int,
    val ammoPackPrice: Int,
    val damage: Int,
    val headshotMultiplier: Float,
    val fireIntervalMs: Long,
    val magazineSize: Int,
    val reserveMax: Int,
    val reloadDurationMs: Long,
    val recoilKick: Float,
    val baseSpreadRad: Float,
    val effectiveRangeM: Float,
    val pellets: Int,
    val killBonusExtra: Int,
    val supportsScope: Boolean
) {
    PISTOL(
        displayNameAr = "مسدس تكتيكي P9",
        displayNameEn = "P9 Tactical",
        category = "Sidearm",
        price = 0,
        ammoPackPrice = 100,
        damage = 28,
        headshotMultiplier = 2.4f,
        fireIntervalMs = 240L,
        magazineSize = 12,
        reserveMax = 48,
        reloadDurationMs = 1100L,
        recoilKick = 0.018f,
        baseSpreadRad = 0.010f,
        effectiveRangeM = 34f,
        pellets = 1,
        killBonusExtra = 50,
        supportsScope = false
    ),
    SMG(
        displayNameAr = "رشاش خفيف Spectre-9",
        displayNameEn = "Spectre-9 SMG",
        category = "SMG",
        price = 1250,
        ammoPackPrice = 200,
        damage = 22,
        headshotMultiplier = 2.0f,
        fireIntervalMs = 90L,
        magazineSize = 30,
        reserveMax = 120,
        reloadDurationMs = 1500L,
        recoilKick = 0.016f,
        baseSpreadRad = 0.024f,
        effectiveRangeM = 28f,
        pellets = 1,
        killBonusExtra = 150,
        supportsScope = false
    ),
    RIFLE(
        displayNameAr = "بندقية هجومية AK-47",
        displayNameEn = "Vanguard AK-47",
        category = "Rifle",
        price = 2700,
        ammoPackPrice = 300,
        damage = 38,
        headshotMultiplier = 2.8f,
        fireIntervalMs = 115L,
        magazineSize = 30,
        reserveMax = 90,
        reloadDurationMs = 1900L,
        recoilKick = 0.032f,
        baseSpreadRad = 0.014f,
        effectiveRangeM = 55f,
        pellets = 1,
        killBonusExtra = 0,
        supportsScope = false
    ),
    SHOTGUN(
        displayNameAr = "شوتغن Breacher M8",
        displayNameEn = "Breacher M8",
        category = "Shotgun",
        price = 1850,
        ammoPackPrice = 200,
        damage = 16,
        headshotMultiplier = 1.6f,
        fireIntervalMs = 680L,
        magazineSize = 6,
        reserveMax = 24,
        reloadDurationMs = 2000L,
        recoilKick = 0.055f,
        baseSpreadRad = 0.068f,
        effectiveRangeM = 16f,
        pellets = 7,
        killBonusExtra = 200,
        supportsScope = false
    ),
    SNIPER(
        displayNameAr = "قناصة Longbow .338",
        displayNameEn = "Longbow .338",
        category = "Sniper",
        price = 4200,
        ammoPackPrice = 400,
        damage = 105,
        headshotMultiplier = 2.2f,
        fireIntervalMs = 1150L,
        magazineSize = 5,
        reserveMax = 15,
        reloadDurationMs = 2400L,
        recoilKick = 0.075f,
        baseSpreadRad = 0.002f,
        effectiveRangeM = 95f,
        pellets = 1,
        killBonusExtra = 0,
        supportsScope = true
    );

    companion object {
        fun fromCode(raw: String?): WeaponId =
            entries.firstOrNull { it.name == raw } ?: PISTOL
    }
}

enum class ArmorPurchase(
    val displayNameAr: String,
    val price: Int,
    val armorPoints: Int
) {
    LIGHT_VEST("درع خفيف (25 AP)", 350, 25),
    TACTICAL_KEVLAR("درع تكتيكي كامل (50 AP)", 650, 50)
}
