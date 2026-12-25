package com.meriawaaz.assistant.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

class VoiceOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class OrbState {
        IDLE, SLEEPING, LISTENING, VERIFYING, SUCCESS, REJECTED
    }

    var state: OrbState = OrbState.IDLE
        set(value) {
            field = value
            invalidate()
        }

    private var amplitude = 0f
    private var phase = 0f

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val micPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 54f
    }

    fun setAmplitude(norm01: Float) {
        amplitude = (amplitude * 0.65f) + (norm01.coerceIn(0f, 1f) * 0.35f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val baseRadius = (minOf(width, height) * 0.28f)

        val (primaryHex, secondaryHex, glyph) = when (state) {
            OrbState.IDLE -> Triple("#22D3EE", "#0E7490", "🎤")
            OrbState.SLEEPING -> Triple("#6366F1", "#312E81", "💤")
            OrbState.LISTENING -> Triple("#10B981", "#047857", "🎙️")
            OrbState.VERIFYING -> Triple("#F59E0B", "#B45309", "🔐")
            OrbState.SUCCESS -> Triple("#34D399", "#059669", "✓")
            OrbState.REJECTED -> Triple("#F43F5E", "#9F1239", "✕")
        }

        val primary = Color.parseColor(primaryHex)
        val secondary = Color.parseColor(secondaryHex)

        val speed = when (state) {
            OrbState.LISTENING, OrbState.VERIFYING -> 0.14f
            OrbState.SLEEPING -> 0.03f
            else -> 0.06f
        }
        phase += speed

        val pulse = sin(phase.toDouble()).toFloat() * (if (state == OrbState.LISTENING) 14f else 6f)
        val ampBoost = amplitude * (if (state == OrbState.LISTENING) 36f else 14f)

        // Outer pulsing halo rings
        for (i in 1..2) {
            val r = baseRadius + i * 28f + pulse * i * 0.7f + ampBoost * i * 0.5f
            ringPaint.color = primary
            ringPaint.alpha = (110 - i * 35).coerceAtLeast(25)
            canvas.drawCircle(cx, cy, r, ringPaint)
        }

        // Glow background gradient
        val glowRadius = baseRadius + 55f + ampBoost
        corePaint.shader = RadialGradient(
            cx, cy, glowRadius,
            intArrayOf(primary and 0x00FFFFFF or 0x66000000, Color.TRANSPARENT),
            floatArrayOf(0.25f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, glowRadius, corePaint)

        // Main orb body
        val bodyRadius = baseRadius + pulse * 0.45f + ampBoost * 0.25f
        corePaint.shader = RadialGradient(
            cx - bodyRadius * 0.25f, cy - bodyRadius * 0.25f, bodyRadius * 1.2f,
            intArrayOf(primary, secondary),
            floatArrayOf(0.0f, 1.0f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, bodyRadius, corePaint)
        corePaint.shader = null

        // Center icon glyph
        micPaint.textSize = baseRadius * 0.72f
        val textOffset = (micPaint.descent() + micPaint.ascent()) / 2f
        canvas.drawText(glyph, cx, cy - textOffset, micPaint)

        postInvalidateOnAnimation()
    }
}
