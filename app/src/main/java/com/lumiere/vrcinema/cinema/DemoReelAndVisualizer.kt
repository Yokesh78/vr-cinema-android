package com.lumiere.vrcinema.cinema

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class AudioTrackMeta(
    val title: String = "Now Playing",
    val artist: String = "Unknown Artist",
    val album: String = "Hi-Res Audio",
    val coverArt: Bitmap? = null
)

/**
 * Renders either the high-contrast procedural Demo Reel ("Orbital Dawn")
 * or the Apple Music-style Music Visualizer onto a 2D GL texture.
 */
class ProceduralScreenRenderer {
    private val width = 1024
    private val height = 576
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    var textureId: Int = 0
        private set

    private var demoTime = 0f
    var demoPlaying = true
    var audioMode = false
    var trackMeta = AudioTrackMeta()
    var subBassEnergy = 0f

    private var paletteColors = intArrayOf(
        Color.argb(235, 48, 66, 92),
        Color.argb(235, 78, 62, 112),
        Color.argb(220, 116, 78, 98)
    )

    fun initGl() {
        textureId = ShaderUtils.createRgbaTexture(width, height)
        renderDemoFrame(0f)
        uploadToGl()
    }

    fun setTrack(meta: AudioTrackMeta) {
        trackMeta = meta
        audioMode = true
        meta.coverArt?.let { extractPalette(it) }
    }

    private fun extractPalette(bmp: Bitmap) {
        val scaled = Bitmap.createScaledBitmap(bmp, 8, 8, true)
        fun sample(x: Int, y: Int): Int {
            val c = scaled.getPixel(x, y)
            val r = min(220, (Color.red(c) * 0.85f + 18).toInt())
            val g = min(220, (Color.green(c) * 0.85f + 18).toInt())
            val b = min(220, (Color.blue(c) * 0.85f + 18).toInt())
            return Color.argb(235, r, g, b)
        }
        paletteColors = intArrayOf(sample(1, 2), sample(6, 2), sample(4, 6))
        scaled.recycle()
    }

    fun updateAndUpload(dtSec: Float) {
        if (textureId == 0) return
        if (audioMode) {
            demoTime += dtSec
            renderMusicVisualizer(demoTime)
        } else {
            if (demoPlaying) {
                demoTime = (demoTime + dtSec) % 90f
            }
            renderDemoFrame(demoTime)
        }
        uploadToGl()
    }

    private fun uploadToGl() {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bitmap)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    private fun renderDemoFrame(t: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(Color.rgb(3, 4, 10))

        val phase = t * 0.45f
        val lx = w * (0.28f + 0.14f * sin(phase))
        val ly = h * (0.48f + 0.12f * cos(phase * 0.8f))
        paint.shader = RadialGradient(
            lx, ly, w * 0.46f,
            intArrayOf(Color.argb(242, 255, 118, 48), Color.argb(132, 210, 48, 92), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        val rx = w * (0.72f + 0.14f * cos(phase * 0.9f))
        val ry = h * (0.52f + 0.12f * sin(phase * 1.1f))
        paint.shader = RadialGradient(
            rx, ry, w * 0.48f,
            intArrayOf(Color.argb(235, 56, 189, 248), Color.argb(122, 59, 130, 246), Color.TRANSPARENT),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        val cx = w * 0.5f
        val cy = h * 0.52f
        val radius = h * 0.23f

        paint.shader = LinearGradient(
            cx - radius, cy - radius, cx + radius, cy + radius,
            intArrayOf(Color.rgb(15, 23, 42), Color.rgb(7, 10, 20), Color.rgb(2, 3, 7)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius, paint)

        // Rim light
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4.5f
        paint.shader = LinearGradient(
            cx - radius, cy, cx + radius, cy,
            intArrayOf(Color.argb(242, 255, 160, 90), Color.argb(220, 255, 255, 255), Color.argb(242, 90, 200, 255)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, paint)
        paint.style = Paint.Style.FILL
        paint.shader = null

        // Subtle anamorphic flare
        paint.shader = LinearGradient(
            0f, cy, w, cy,
            intArrayOf(Color.TRANSPARENT, Color.argb(42, 255, 190, 140), Color.argb(110, 255, 255, 255), Color.argb(45, 130, 210, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, cy - 2.5f, w, cy + 2.5f, paint)
        paint.shader = null
    }

    private fun renderMusicVisualizer(t: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawColor(Color.rgb(14, 17, 26))

        val blobs = arrayOf(
            floatArrayOf(w * (0.28f + 0.08f * sin(t * 0.45f)), h * 0.38f, w * 0.55f),
            floatArrayOf(w * (0.74f + 0.08f * cos(t * 0.4f)), h * 0.44f, w * 0.52f),
            floatArrayOf(w * 0.5f, h * (0.72f + 0.06f * sin(t * 0.55f)), w * 0.50f)
        )
        for (i in blobs.indices) {
            val b = blobs[i]
            paint.shader = RadialGradient(
                b[0], b[1], b[2] * (1f + subBassEnergy * 0.14f),
                intArrayOf(paletteColors[i], Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        paint.shader = null

        // Centered Album Art Card
        val artSize = h * 0.46f
        val artX = (w - artSize) * 0.5f
        val artY = h * 0.16f
        val rect = RectF(artX, artY, artX + artSize, artY + artSize)

        val cover = trackMeta.coverArt
        if (cover != null) {
            canvas.save()
            val path = android.graphics.Path().apply { addRoundRect(rect, 22f, 22f, android.graphics.Path.Direction.CW) }
            canvas.clipPath(path)
            canvas.drawBitmap(cover, null, rect, null)
            canvas.restore()
        } else {
            paint.color = Color.argb(120, 255, 255, 255)
            canvas.drawRoundRect(rect, 22f, 22f, paint)
        }

        // Track Title & Artist
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.WHITE
        textPaint.textSize = 30f
        textPaint.isFakeBoldText = true
        canvas.drawText(trackMeta.title, w * 0.5f, artY + artSize + 52f, textPaint)

        textPaint.color = Color.argb(190, 230, 236, 250)
        textPaint.textSize = 20f
        textPaint.isFakeBoldText = false
        val sub = if (trackMeta.album.isNotEmpty()) "${trackMeta.artist} · ${trackMeta.album}" else trackMeta.artist
        canvas.drawText(sub, w * 0.5f, artY + artSize + 84f, textPaint)
    }

    fun dispose() {
        if (textureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(textureId), 0)
            textureId = 0
        }
        bitmap.recycle()
    }
}
