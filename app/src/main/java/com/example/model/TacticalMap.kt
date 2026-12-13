package com.example.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class MapBox(
    val id: String,
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val height: Float,
    val materialType: Int // 0 = Concrete Wall, 1 = Tactical Crate, 2 = Steel Pillar, 3 = Sandbag/Low Cover
) {
    val centerX: Float get() = (minX + maxX) * 0.5f
    val centerZ: Float get() = (minZ + maxZ) * 0.5f
    val sizeX: Float get() = maxX - minX
    val sizeZ: Float get() = maxZ - minZ
}

data class Vec2(val x: Float, val z: Float)

/**
 * Compact, balanced 5v5 Tactical Arena ("Sector Compound": 44m x 34m).
 * Symmetric tactical layout with:
 * - Alpha Spawn (West, X ~ -18) and Bravo Spawn (East, X ~ +18)
 * - North Cargo Corridor (close-quarters SMG/Shotgun angles)
 * - Mid Sightline (fast sniper duels with central cover)
 * - South Objective Site (Control Node at X=0, Z=8.5 with flanking cover)
 */
object TacticalMap {
    const val HALF_WIDTH = 22f
    const val HALF_DEPTH = 17f
    const val PLAYER_RADIUS = 0.48f
    const val EYE_HEIGHT = 1.62f
    const val AGENT_HEIGHT = 1.85f
    const val AGENT_HIT_RADIUS = 0.52f

    val OBJECTIVE_CENTER = Vec2(0f, 8.5f)
    const val OBJECTIVE_RADIUS = 3.4f

    val alphaSpawns: List<Vec2> = listOf(
        Vec2(-18.5f, -4.0f),
        Vec2(-18.5f, -1.5f),
        Vec2(-18.5f, 1.0f),
        Vec2(-17.5f, -5.5f),
        Vec2(-17.5f, 3.5f)
    )

    val bravoSpawns: List<Vec2> = listOf(
        Vec2(18.5f, -4.0f),
        Vec2(18.5f, -1.5f),
        Vec2(18.5f, 1.0f),
        Vec2(17.5f, -5.5f),
        Vec2(17.5f, 3.5f)
    )

    // Patrol / tactical waypoints for AI teammates & enemies
    val tacticalWaypoints: List<Vec2> = listOf(
        Vec2(-10f, -10f), Vec2(0f, -11f), Vec2(10f, -10f),
        Vec2(-8f, 0f), Vec2(0f, 0f), Vec2(8f, 0f),
        Vec2(-9f, 9f), Vec2(0f, 8.5f), Vec2(9f, 9f)
    )

    val obstacles: List<MapBox> = listOf(
        // Outer Compound Perimeter Walls
        MapBox("wall_n", -22f, 22f, -17.5f, -16.8f, 4.2f, 0),
        MapBox("wall_s", -22f, 22f, 16.8f, 17.5f, 4.2f, 0),
        MapBox("wall_w", -22.5f, -21.8f, -17f, 17f, 4.2f, 0),
        MapBox("wall_e", 21.8f, 22.5f, -17f, 17f, 4.2f, 0),

        // Spawn Protective Dividers (Alpha & Bravo)
        MapBox("alpha_screen", -14.5f, -13.4f, -4.5f, 3.5f, 2.8f, 0),
        MapBox("bravo_screen", 13.4f, 14.5f, -4.5f, 3.5f, 2.8f, 0),

        // North Lane Divider Walls & Cargo Crates (CQB Alley)
        MapBox("north_wall_w", -11.0f, -6.5f, -7.2f, -6.0f, 3.0f, 0),
        MapBox("north_wall_e", 6.5f, 11.0f, -7.2f, -6.0f, 3.0f, 0),
        MapBox("north_crate_c", -1.4f, 1.4f, -13.0f, -10.4f, 2.0f, 1),
        MapBox("north_crate_w", -13.0f, -11.0f, -13.5f, -11.5f, 1.6f, 1),
        MapBox("north_crate_e", 11.0f, 13.0f, -13.5f, -11.5f, 1.6f, 1),

        // Mid Lane Tactical Cover & Pillars
        MapBox("mid_pillar_c", -1.1f, 1.1f, -1.8f, 1.8f, 3.2f, 2),
        MapBox("mid_box_w", -6.2f, -4.4f, -2.5f, -0.7f, 1.35f, 3),
        MapBox("mid_box_e", 4.4f, 6.2f, 0.7f, 2.5f, 1.35f, 3),

        // South Objective Site Cover (Control Node at 0, 8.5)
        MapBox("south_wall_w", -11.0f, -6.5f, 5.2f, 6.4f, 3.0f, 0),
        MapBox("south_wall_e", 6.5f, 11.0f, 5.2f, 6.4f, 3.0f, 0),
        MapBox("site_crate_w", -4.2f, -2.2f, 7.6f, 9.8f, 1.7f, 1),
        MapBox("site_crate_e", 2.2f, 4.2f, 7.6f, 9.8f, 1.7f, 1),
        MapBox("site_low_s", -1.6f, 1.6f, 12.6f, 13.8f, 1.25f, 3),
        MapBox("flank_box_sw", -15.5f, -13.5f, 9.8f, 11.8f, 1.8f, 1),
        MapBox("flank_box_se", 13.5f, 15.5f, 9.8f, 11.8f, 1.8f, 1)
    )

    fun resolveMovement(x: Float, z: Float, radius: Float = PLAYER_RADIUS): Vec2 {
        var nx = x.coerceIn(-HALF_WIDTH + radius + 0.3f, HALF_WIDTH - radius - 0.3f)
        var nz = z.coerceIn(-HALF_DEPTH + radius + 0.3f, HALF_DEPTH - radius - 0.3f)

        for (box in obstacles) {
            val closestX = nx.coerceIn(box.minX, box.maxX)
            val closestZ = nz.coerceIn(box.minZ, box.maxZ)
            val dx = nx - closestX
            val dz = nz - closestZ
            val distSq = dx * dx + dz * dz
            if (distSq < radius * radius) {
                val dist = sqrt(distSq)
                if (dist > 0.0001f) {
                    val push = radius - dist
                    nx += (dx / dist) * push
                    nz += (dz / dist) * push
                } else {
                    // Inside box center fallback: push along shallowest axis
                    val penLeft = abs(nx - box.minX)
                    val penRight = abs(box.maxX - nx)
                    val penTop = abs(nz - box.minZ)
                    val penBottom = abs(box.maxZ - nz)
                    val m = min(min(penLeft, penRight), min(penTop, penBottom))
                    when (m) {
                        penLeft -> nx = box.minX - radius
                        penRight -> nx = box.maxX + radius
                        penTop -> nz = box.minZ - radius
                        else -> nz = box.maxZ + radius
                    }
                }
            }
        }
        return Vec2(nx, nz)
    }

    /**
     * 3D Ray-AABB slab intersection returning closest wall hit distance <= maxDist.
     */
    fun raycastWalls(
        ox: Float,
        oy: Float,
        oz: Float,
        dx: Float,
        dy: Float,
        dz: Float,
        maxDist: Float
    ): Float {
        var closest = maxDist
        for (box in obstacles) {
            val t = intersectRayBox(
                ox, oy, oz, dx, dy, dz,
                box.minX, 0f, box.minZ,
                box.maxX, box.height, box.maxZ
            )
            if (t != null && t > 0.02f && t < closest) {
                closest = t
            }
        }
        // Floor plane (y = 0)
        if (dy < -0.001f) {
            val tFloor = -oy / dy
            if (tFloor > 0.02f && tFloor < closest) {
                closest = tFloor
            }
        }
        return closest
    }

    fun hasLineOfSight(x1: Float, z1: Float, x2: Float, z2: Float, eyeY: Float = EYE_HEIGHT): Boolean {
        val vx = x2 - x1
        val vz = z2 - z1
        val dist = sqrt(vx * vx + vz * vz)
        if (dist < 0.05f) return true
        val hitDist = raycastWalls(x1, eyeY, z1, vx / dist, 0f, vz / dist, dist)
        return hitDist >= dist - 0.08f
    }

    private fun intersectRayBox(
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        minX: Float, minY: Float, minZ: Float,
        maxX: Float, maxY: Float, maxZ: Float
    ): Float? {
        var tMin = 0f
        var tMax = Float.MAX_VALUE

        fun slab(o: Float, d: Float, mn: Float, mx: Float): Boolean {
            if (abs(d) < 1e-6f) {
                return o in mn..mx
            }
            var t1 = (mn - o) / d
            var t2 = (mx - o) / d
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            return tMin <= tMax
        }

        if (!slab(ox, dx, minX, maxX)) return null
        if (!slab(oy, dy, minY, maxY)) return null
        if (!slab(oz, dz, minZ, maxZ)) return null
        return if (tMin >= 0f) tMin else null
    }
}
