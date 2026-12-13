package com.example.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlin.random.Random

/**
 * Generates compact 128x128 procedural PBR-inspired textures directly in memory
 * so the APK keeps a minimal footprint while delivering crisp semi-realistic surfaces.
 */
object TacticalTextures {

    fun createAllTextures(): IntArray {
        val ids = IntArray(4)
        GLES20.glGenTextures(4, ids, 0)
        uploadBitmap(ids[0], buildConcreteWallBitmap())
        uploadBitmap(ids[1], buildCrateBitmap())
        uploadBitmap(ids[2], buildGroundBitmap())
        uploadBitmap(ids[3], buildSteelBitmap())
        return ids
    }

    private fun uploadBitmap(texId: Int, bmp: Bitmap) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        bmp.recycle()
    }

    private fun buildConcreteWallBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(122, 118, 110))
        val rnd = Random(42)
        val p = Paint()
        for (i in 0 until 700) {
            val v = 104 + rnd.nextInt(36)
            p.color = Color.rgb(v + 4, v, v - 6)
            val x = rnd.nextInt(size).toFloat()
            val y = rnd.nextInt(size).toFloat()
            c.drawRect(x, y, x + 3f, y + 3f, p)
        }
        // Subtle panel seams
        p.color = Color.rgb(86, 83, 77)
        p.strokeWidth = 2f
        c.drawLine(0f, 64f, size.toFloat(), 64f, p)
        c.drawLine(64f, 0f, 64f, size.toFloat(), p)
        // Amber tactical stripe near bottom
        p.color = Color.rgb(184, 130, 48)
        c.drawRect(0f, 112f, size.toFloat(), 118f, p)
        return bmp
    }

    private fun buildCrateBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(78, 88, 72))
        val p = Paint()
        p.color = Color.rgb(54, 62, 50)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 10f
        c.drawRect(5f, 5f, size - 5f, size - 5f, p)
        p.strokeWidth = 6f
        c.drawLine(8f, 8f, size - 8f, size - 8f, p)
        c.drawLine(size - 8f, 8f, 8f, size - 8f, p)
        p.style = Paint.Style.FILL
        p.color = Color.rgb(196, 146, 46)
        c.drawRect(44f, 56f, 84f, 72f, p)
        return bmp
    }

    private fun buildGroundBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(58, 63, 70))
        val rnd = Random(99)
        val p = Paint()
        for (i in 0 until 900) {
            val v = 48 + rnd.nextInt(26)
            p.color = Color.rgb(v, v + 3, v + 7)
            val x = rnd.nextInt(size).toFloat()
            val y = rnd.nextInt(size).toFloat()
            c.drawRect(x, y, x + 2f, y + 2f, p)
        }
        p.color = Color.rgb(44, 48, 54)
        p.strokeWidth = 2f
        c.drawLine(0f, 0f, size.toFloat(), 0f, p)
        c.drawLine(0f, 0f, 0f, size.toFloat(), p)
        return bmp
    }

    private fun buildSteelBitmap(): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(86, 98, 114))
        val p = Paint()
        p.color = Color.rgb(66, 76, 90)
        for (y in 0 until size step 16) {
            c.drawRect(0f, y.toFloat(), size.toFloat(), y + 2f, p)
        }
        p.color = Color.rgb(112, 126, 144)
        p.strokeWidth = 3f
        p.style = Paint.Style.STROKE
        c.drawRect(3f, 3f, size - 3f, size - 3f, p)
        return bmp
    }
}
