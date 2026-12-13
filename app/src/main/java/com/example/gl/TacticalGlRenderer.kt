package com.example.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.engine.Combatant
import com.example.engine.MatchStateSnapshot
import com.example.model.TacticalMap
import com.example.model.TeamSide
import com.example.model.WeaponId
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-performance OpenGL ES 2.0 3D Renderer for Sector 5.
 * Renders the 44x34m compound with directional dusk sunlight, distance fog,
 * contact ground shadows, 3D tactical combatants, bullet tracers, and a
 * dynamic first-person weapon viewmodel with recoil & muzzle flash.
 */
class TacticalGlRenderer : GLSurfaceView.Renderer {

    @Volatile
    var snapshot: MatchStateSnapshot? = null

    private var program = 0
    private var aPosLoc = 0
    private var aNormLoc = 0
    private var aUvLoc = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uColorLoc = 0
    private var uTexLoc = 0
    private var uUseTexLoc = 0
    private var uFogColorLoc = 0

    private var textures = IntArray(4)
    private lateinit var cubeBuffer: FloatBuffer
    private lateinit var floorBuffer: FloatBuffer
    private lateinit var tracerBuffer: FloatBuffer

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var viewWidth = 1
    private var viewHeight = 1
    private var lastScoped = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.11f, 0.14f, 0.19f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        program = buildShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosLoc = GLES20.glGetAttribLocation(program, "aPosition")
        aNormLoc = GLES20.glGetAttribLocation(program, "aNormal")
        aUvLoc = GLES20.glGetAttribLocation(program, "aUv")
        uMvpLoc = GLES20.glGetUniformLocation(program, "uMvp")
        uModelLoc = GLES20.glGetUniformLocation(program, "uModel")
        uColorLoc = GLES20.glGetUniformLocation(program, "uTint")
        uTexLoc = GLES20.glGetUniformLocation(program, "uTexture")
        uUseTexLoc = GLES20.glGetUniformLocation(program, "uUseTexture")
        uFogColorLoc = GLES20.glGetUniformLocation(program, "uFogColor")

        textures = TacticalTextures.createAllTextures()
        cubeBuffer = createFloatBuffer(UNIT_CUBE_DATA)
        floorBuffer = createFloatBuffer(FLOOR_QUAD_DATA)
        tracerBuffer = ByteBuffer.allocateDirect(6 * 8 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewWidth, viewHeight)
        updateProjection(scoped = false)
    }

    private fun updateProjection(scoped: Boolean) {
        lastScoped = scoped
        val aspect = viewWidth.toFloat() / viewHeight.toFloat()
        val fov = if (scoped) 32f else 66f
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.1f, 120f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val snap = snapshot ?: return
        val local = snap.localPlayer ?: return
        if (snap.scopedIn != lastScoped) {
            updateProjection(snap.scopedIn)
        }

        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uFogColorLoc, 0.11f, 0.14f, 0.19f)

        // Camera view from local player's perspective (or slight third-person tactical overview if eliminated)
        val eyeX: Float
        val eyeY: Float
        val eyeZ: Float
        val lookX: Float
        val lookY: Float
        val lookZ: Float

        if (local.alive) {
            eyeX = local.x
            eyeY = TacticalMap.EYE_HEIGHT
            eyeZ = local.z
            val pitchWithRecoil = local.pitch + snap.recoilKickOffset * 0.45f
            val cosP = cos(pitchWithRecoil)
            lookX = eyeX + cos(local.yaw) * cosP * 10f
            lookY = eyeY + sin(pitchWithRecoil) * 10f
            lookZ = eyeZ + sin(local.yaw) * cosP * 10f
        } else {
            // Spectator aerial angle over the arena when downed
            eyeX = local.x * 0.45f
            eyeY = 14.5f
            eyeZ = local.z * 0.45f + 10f
            lookX = 0f
            lookY = 1f
            lookZ = 2f
        }

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Arena floor
        drawFloor()

        // 2. Objective Control Zone pad
        drawObjectivePad(snap.alphaObjectiveProgress, snap.bravoObjectiveProgress)

        // 3. Compound cover geometry + ground contact shadows
        for (box in TacticalMap.obstacles) {
            // Subtle shadow footprint
            if (box.materialType != 0) {
                drawBox(
                    cx = box.centerX + 0.25f,
                    cy = 0.012f,
                    cz = box.centerZ + 0.25f,
                    sx = box.sizeX + 0.2f,
                    sy = 0.02f,
                    sz = box.sizeZ + 0.2f,
                    yawDeg = 0f,
                    texIdx = -1,
                    r = 0.03f, g = 0.04f, b = 0.06f, a = 0.45f
                )
            }
            val tex = when (box.materialType) {
                1 -> 1
                2 -> 3
                else -> 0
            }
            val tint = when (box.materialType) {
                3 -> floatArrayOf(0.82f, 0.76f, 0.64f, 1f)
                else -> floatArrayOf(1f, 1f, 1f, 1f)
            }
            drawBox(
                cx = box.centerX,
                cy = box.height * 0.5f,
                cz = box.centerZ,
                sx = box.sizeX,
                sy = box.height,
                sz = box.sizeZ,
                yawDeg = 0f,
                texIdx = tex,
                r = tint[0], g = tint[1], b = tint[2], a = tint[3]
            )
        }

        // 4. Other 3D Combatants (9 teammates + enemies)
        val now = System.currentTimeMillis()
        for (c in snap.combatants) {
            if (!c.alive || c.id == local.id) continue
            drawCombatant(c, now)
        }

        // 5. Bullet tracers
        drawTracers(snap)

        // 6. First-person weapon viewmodel (only when alive & not scoped in)
        if (local.alive && !snap.scopedIn) {
            drawViewModel(local.activeWeapon, snap.recoilKickOffset, snap.muzzleFlashUntilMs > now, local.reloadUntilMs > now)
        }
    }

    private fun drawFloor() {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[2])
        GLES20.glUniform1i(uTexLoc, 0)
        GLES20.glUniform1f(uUseTexLoc, 1f)
        GLES20.glUniform4f(uColorLoc, 1f, 1f, 1f, 1f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)

        bindVertexBuffer(floorBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6)
    }

    private fun drawObjectivePad(alphaProg: Float, bravoProg: Float) {
        val obj = TacticalMap.OBJECTIVE_CENTER
        val r: Float
        val g: Float
        val b: Float
        when {
            alphaProg > bravoProg && alphaProg > 0.05f -> {
                r = 0.15f; g = 0.72f; b = 0.96f
            }
            bravoProg > alphaProg && bravoProg > 0.05f -> {
                r = 0.95f; g = 0.28f; b = 0.26f
            }
            else -> {
                r = 0.96f; g = 0.65f; b = 0.12f
            }
        }
        drawBox(
            cx = obj.x,
            cy = 0.02f,
            cz = obj.z,
            sx = TacticalMap.OBJECTIVE_RADIUS * 1.8f,
            sy = 0.04f,
            sz = TacticalMap.OBJECTIVE_RADIUS * 1.8f,
            yawDeg = 0f,
            texIdx = 3,
            r = r, g = g, b = b, a = 0.85f
        )
    }

    private fun drawCombatant(c: Combatant, now: Long) {
        val yawDeg = Math.toDegrees(-c.yaw.toDouble()).toFloat()
        val hitFlash = c.hitFlashUntilMs > now
        val isAlpha = c.team == TeamSide.ALPHA

        // Contact shadow
        drawBox(
            cx = c.x, cy = 0.015f, cz = c.z,
            sx = 0.82f, sy = 0.02f, sz = 0.82f,
            yawDeg = 0f, texIdx = -1,
            r = 0.02f, g = 0.03f, b = 0.05f, a = 0.55f
        )

        // Legs
        drawBox(
            cx = c.x, cy = 0.42f, cz = c.z,
            sx = 0.46f, sy = 0.84f, sz = 0.34f,
            yawDeg = yawDeg, texIdx = -1,
            r = 0.16f, g = 0.19f, b = 0.24f, a = 1f
        )

        // Tactical Armored Torso
        val tr = if (hitFlash) 1f else if (isAlpha) 0.18f else 0.84f
        val tg = if (hitFlash) 0.85f else if (isAlpha) 0.66f else 0.22f
        val tb = if (hitFlash) 0.85f else if (isAlpha) 0.92f else 0.22f
        drawBox(
            cx = c.x, cy = 1.14f, cz = c.z,
            sx = 0.56f, sy = 0.64f, sz = 0.36f,
            yawDeg = yawDeg, texIdx = 3,
            r = tr, g = tg, b = tb, a = 1f
        )

        // Helmet & Visor
        drawBox(
            cx = c.x, cy = 1.66f, cz = c.z,
            sx = 0.34f, sy = 0.34f, sz = 0.34f,
            yawDeg = yawDeg, texIdx = -1,
            r = if (hitFlash) 1f else 0.24f,
            g = if (hitFlash) 0.7f else 0.28f,
            b = if (hitFlash) 0.7f else 0.33f,
            a = 1f
        )
        // Visor slit in facing direction (+X in local space)
        val vx = c.x + cos(c.yaw) * 0.18f
        val vz = c.z + sin(c.yaw) * 0.18f
        drawBox(
            cx = vx, cy = 1.68f, cz = vz,
            sx = 0.08f, sy = 0.10f, sz = 0.26f,
            yawDeg = yawDeg, texIdx = -1,
            r = if (isAlpha) 0.25f else 1.0f,
            g = if (isAlpha) 0.88f else 0.65f,
            b = if (isAlpha) 1.0f else 0.12f,
            a = 1f
        )

        // Weapon barrel held forward
        val gx = c.x + cos(c.yaw) * 0.42f
        val gz = c.z + sin(c.yaw) * 0.42f
        drawBox(
            cx = gx, cy = 1.24f, cz = gz,
            sx = 0.52f, sy = 0.11f, sz = 0.10f,
            yawDeg = yawDeg, texIdx = -1,
            r = 0.14f, g = 0.15f, b = 0.18f, a = 1f
        )
    }

    private fun drawTracers(snap: MatchStateSnapshot) {
        if (snap.tracers.isEmpty()) return
        GLES20.glUniform1f(uUseTexLoc, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, vpMatrix, 0)
        GLES20.glLineWidth(4f)

        for (t in snap.tracers) {
            if (t.isHit) {
                GLES20.glUniform4f(uColorLoc, 1.0f, 0.42f, 0.18f, 0.95f)
            } else {
                GLES20.glUniform4f(uColorLoc, 1.0f, 0.84f, 0.36f, 0.85f)
            }
            tracerBuffer.clear()
            tracerBuffer.put(floatArrayOf(
                t.startX, t.startY, t.startZ, 0f, 1f, 0f, 0f, 0f,
                t.endX, t.endY, t.endZ, 0f, 1f, 0f, 0f, 0f
            ))
            tracerBuffer.position(0)
            bindVertexBuffer(tracerBuffer)
            GLES20.glDrawArrays(GLES20.GL_LINES, 0, 2)
        }
    }

    private fun drawViewModel(
        weapon: WeaponId,
        recoil: Float,
        muzzleFlash: Boolean,
        reloading: Boolean
    ) {
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
        val vmView = FloatArray(16)
        Matrix.setIdentityM(vmView, 0)
        val vmVp = FloatArray(16)
        Matrix.multiplyMM(vmVp, 0, projMatrix, 0, vmView, 0)

        val reloadDip = if (reloading) -0.18f else 0f
        val kickZ = recoil * 0.45f
        val kickPitch = recoil * 45f

        val (length, height, r, g, b) = when (weapon) {
            WeaponId.PISTOL -> listOf(0.32f, 0.09f, 0.24f, 0.26f, 0.30f)
            WeaponId.SMG -> listOf(0.46f, 0.11f, 0.18f, 0.22f, 0.27f)
            WeaponId.RIFLE -> listOf(0.64f, 0.12f, 0.36f, 0.24f, 0.15f)
            WeaponId.SHOTGUN -> listOf(0.58f, 0.12f, 0.22f, 0.20f, 0.18f)
            WeaponId.SNIPER -> listOf(0.76f, 0.11f, 0.20f, 0.26f, 0.22f)
        }

        // Main receiver + barrel in camera space
        drawCameraSpaceBox(
            vp = vmVp,
            x = 0.24f, y = -0.22f + reloadDip, z = -0.58f + kickZ,
            sx = 0.08f, sy = height, sz = length,
            pitchDeg = kickPitch + (if (reloading) -24f else 0f),
            r = r, g = g, b = b
        )
        // Metallic upper rail
        drawCameraSpaceBox(
            vp = vmVp,
            x = 0.24f, y = -0.16f + reloadDip, z = -0.58f + kickZ,
            sx = 0.05f, sy = 0.04f, sz = length * 0.72f,
            pitchDeg = kickPitch + (if (reloading) -24f else 0f),
            r = 0.46f, g = 0.50f, b = 0.56f
        )
        if (muzzleFlash) {
            drawCameraSpaceBox(
                vp = vmVp,
                x = 0.24f, y = -0.18f, z = -0.58f - length * 0.55f,
                sx = 0.11f, sy = 0.11f, sz = 0.11f,
                pitchDeg = 25f,
                r = 1.0f, g = 0.78f, b = 0.22f
            )
        }
    }

    private fun drawCameraSpaceBox(
        vp: FloatArray,
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        pitchDeg: Float,
        r: Float, g: Float, b: Float
    ) {
        GLES20.glUniform1f(uUseTexLoc, 0f)
        GLES20.glUniform4f(uColorLoc, r, g, b, 1f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vp, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        bindVertexBuffer(cubeBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun drawBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        yawDeg: Float,
        texIdx: Int,
        r: Float, g: Float, b: Float, a: Float
    ) {
        if (texIdx >= 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[texIdx])
            GLES20.glUniform1i(uTexLoc, 0)
            GLES20.glUniform1f(uUseTexLoc, 1f)
        } else {
            GLES20.glUniform1f(uUseTexLoc, 0f)
        }
        GLES20.glUniform4f(uColorLoc, r, g, b, a)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cx, cy, cz)
        if (yawDeg != 0f) {
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        }
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)

        bindVertexBuffer(cubeBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun bindVertexBuffer(buf: FloatBuffer) {
        val stride = 8 * 4
        buf.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(3)
        GLES20.glEnableVertexAttribArray(aNormLoc)
        GLES20.glVertexAttribPointer(aNormLoc, 3, GLES20.GL_FLOAT, false, stride, buf)

        buf.position(6)
        GLES20.glEnableVertexAttribArray(aUvLoc)
        GLES20.glVertexAttribPointer(aUvLoc, 2, GLES20.GL_FLOAT, false, stride, buf)
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private fun buildShaderProgram(vs: String, fs: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vShader)
            GLES20.glAttachShader(prog, fShader)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, src: String): Int =
        GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
        }

    companion object {
        private const val VERTEX_SHADER = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            attribute vec4 aPosition;
            attribute vec3 aNormal;
            attribute vec2 aUv;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying float vDepth;
            void main() {
                vec4 worldPos = uModel * aPosition;
                vNormal = mat3(uModel) * aNormal;
                vUv = aUv;
                vec4 clip = uMvp * aPosition;
                vDepth = clip.z;
                gl_Position = clip;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uUseTexture;
            uniform vec4 uTint;
            uniform vec3 uFogColor;
            varying vec3 vNormal;
            varying vec2 vUv;
            varying float vDepth;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 sunDir = normalize(vec3(0.55, 0.78, 0.35));
                float ndotl = max(dot(n, sunDir), 0.0);
                float hemi = 0.42 + 0.16 * n.y;
                vec3 light = vec3(1.0, 0.93, 0.84) * ndotl * 0.72 + vec3(0.75, 0.82, 0.92) * hemi;
                vec4 texColor = mix(vec4(1.0), texture2D(uTexture, vUv), uUseTexture);
                vec3 lit = texColor.rgb * uTint.rgb * light;
                float fogFactor = clamp((vDepth - 14.0) / 42.0, 0.0, 0.72);
                vec3 finalRgb = mix(lit, uFogColor, fogFactor);
                gl_FragColor = vec4(finalRgb, texColor.a * uTint.a);
            }
        """

        // Floor 44m x 34m quad with tiled UVs (18 x 14 repeats)
        private val FLOOR_QUAD_DATA = floatArrayOf(
            -22f, 0f, -17f,  0f, 1f, 0f,  0f, 0f,
            -22f, 0f,  17f,  0f, 1f, 0f,  0f, 14f,
             22f, 0f,  17f,  0f, 1f, 0f, 18f, 14f,
            -22f, 0f, -17f,  0f, 1f, 0f,  0f, 0f,
             22f, 0f,  17f,  0f, 1f, 0f, 18f, 14f,
             22f, 0f, -17f,  0f, 1f, 0f, 18f, 0f
        )

        // Unit cube (-0.5..0.5) with normals + UVs (36 vertices)
        private val UNIT_CUBE_DATA = floatArrayOf(
            // Front (+Z)
            -0.5f, -0.5f,  0.5f,  0f,  0f,  1f, 0f, 1f,
             0.5f, -0.5f,  0.5f,  0f,  0f,  1f, 1f, 1f,
             0.5f,  0.5f,  0.5f,  0f,  0f,  1f, 1f, 0f,
            -0.5f, -0.5f,  0.5f,  0f,  0f,  1f, 0f, 1f,
             0.5f,  0.5f,  0.5f,  0f,  0f,  1f, 1f, 0f,
            -0.5f,  0.5f,  0.5f,  0f,  0f,  1f, 0f, 0f,
            // Back (-Z)
             0.5f, -0.5f, -0.5f,  0f,  0f, -1f, 0f, 1f,
            -0.5f, -0.5f, -0.5f,  0f,  0f, -1f, 1f, 1f,
            -0.5f,  0.5f, -0.5f,  0f,  0f, -1f, 1f, 0f,
             0.5f, -0.5f, -0.5f,  0f,  0f, -1f, 0f, 1f,
            -0.5f,  0.5f, -0.5f,  0f,  0f, -1f, 1f, 0f,
             0.5f,  0.5f, -0.5f,  0f,  0f, -1f, 0f, 0f,
            // Left (-X)
            -0.5f, -0.5f, -0.5f, -1f,  0f,  0f, 0f, 1f,
            -0.5f, -0.5f,  0.5f, -1f,  0f,  0f, 1f, 1f,
            -0.5f,  0.5f,  0.5f, -1f,  0f,  0f, 1f, 0f,
            -0.5f, -0.5f, -0.5f, -1f,  0f,  0f, 0f, 1f,
            -0.5f,  0.5f,  0.5f, -1f,  0f,  0f, 1f, 0f,
            -0.5f,  0.5f, -0.5f, -1f,  0f,  0f, 0f, 0f,
            // Right (+X)
             0.5f, -0.5f,  0.5f,  1f,  0f,  0f, 0f, 1f,
             0.5f, -0.5f, -0.5f,  1f,  0f,  0f, 1f, 1f,
             0.5f,  0.5f, -0.5f,  1f,  0f,  0f, 1f, 0f,
             0.5f, -0.5f,  0.5f,  1f,  0f,  0f, 0f, 1f,
             0.5f,  0.5f, -0.5f,  1f,  0f,  0f, 1f, 0f,
             0.5f,  0.5f,  0.5f,  1f,  0f,  0f, 0f, 0f,
            // Top (+Y)
            -0.5f,  0.5f,  0.5f,  0f,  1f,  0f, 0f, 1f,
             0.5f,  0.5f,  0.5f,  0f,  1f,  0f, 1f, 1f,
             0.5f,  0.5f, -0.5f,  0f,  1f,  0f, 1f, 0f,
            -0.5f,  0.5f,  0.5f,  0f,  1f,  0f, 0f, 1f,
             0.5f,  0.5f, -0.5f,  0f,  1f,  0f, 1f, 0f,
            -0.5f,  0.5f, -0.5f,  0f,  1f,  0f, 0f, 0f,
            // Bottom (-Y)
            -0.5f, -0.5f, -0.5f,  0f, -1f,  0f, 0f, 1f,
             0.5f, -0.5f, -0.5f,  0f, -1f,  0f, 1f, 1f,
             0.5f, -0.5f,  0.5f,  0f, -1f,  0f, 1f, 0f,
            -0.5f, -0.5f, -0.5f,  0f, -1f,  0f, 0f, 1f,
             0.5f, -0.5f,  0.5f,  0f, -1f,  0f, 1f, 0f,
            -0.5f, -0.5f,  0.5f,  0f, -1f,  0f, 0f, 0f
        )
    }
}
