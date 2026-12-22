package com.afinador.violao

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs

/**
 * Minimalist precision ruler meter (-50 to +50 cents) inspired by Apple Measure/Compass.
 * Runs smooth display-synced interpolation with zero allocations inside onDraw.
 */
class RulerMeterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(3.2f)
    }

    private var colorTick = context.getColor(R.color.tick)
    private var colorTickMajor = context.getColor(R.color.tick_major)
    private var colorText = context.getColor(R.color.text_primary)
    private var colorAccent = context.getColor(R.color.accent)

    private var targetCents = 0f
    private var displayedCents = 0f
    private var targetAlpha = 0f
    private var displayedAlpha = 0f
    private var inTune = false
    private var isAnimating = false

    fun setReading(cents: Float, isInTune: Boolean) {
        targetCents = cents.coerceIn(-50f, 50f)
        targetAlpha = 1f
        inTune = isInTune
        startAnimationIfNeeded()
    }

    fun setIdle() {
        targetCents = 0f
        targetAlpha = 0f
        inTune = false
        startAnimationIfNeeded()
    }

    private fun startAnimationIfNeeded() {
        if (!isAnimating) {
            isAnimating = true
            postInvalidateOnAnimation()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredH = dp(64f).toInt()
        val w = resolveSize(dp(340f).toInt(), widthMeasureSpec)
        val h = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val padX = dp(8f)
        val usableW = (width - padX * 2f).coerceAtLeast(1f)
        val cy = height * 0.5f

        // 1. Draw 21 crisp ticks (-50 to +50 cents, step 5)
        val tickCount = 21
        val step = usableW / (tickCount - 1)

        for (i in 0 until tickCount) {
            val idx = i - 10
            val x = padX + i * step
            val isCenter = idx == 0
            val isMajor = idx % 5 == 0

            val halfH = when {
                isCenter -> dp(16f)
                isMajor -> dp(10.5f)
                else -> dp(6f)
            }

            tickPaint.strokeWidth = if (isCenter) dp(2f) else dp(1.5f)
            tickPaint.color = when {
                isCenter && inTune && displayedAlpha > 0.3f -> colorAccent
                isCenter -> colorText
                isMajor -> colorTickMajor
                else -> colorTick
            }
            if (isCenter && !(inTune && displayedAlpha > 0.3f)) {
                tickPaint.alpha = 90
            }

            canvas.drawLine(x, cy - halfH, x, cy + halfH, tickPaint)
        }

        // 2. Interpolate needle position and opacity smoothly (60/120fps)
        val dc = targetCents - displayedCents
        val da = targetAlpha - displayedAlpha
        displayedCents += dc * 0.24f
        displayedAlpha += da * 0.22f

        val settled = abs(dc) < 0.08f && abs(da) < 0.01f
        if (settled) {
            displayedCents = targetCents
            displayedAlpha = targetAlpha
            isAnimating = false
        }

        // 3. Draw active needle
        if (displayedAlpha > 0.01f) {
            val norm = (displayedCents + 50f) / 100f
            val needleX = padX + norm * usableW
            val needleHalfH = dp(23f)

            needlePaint.color = if (inTune) colorAccent else colorText
            needlePaint.alpha = (displayedAlpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawLine(needleX, cy - needleHalfH, needleX, cy + needleHalfH, needlePaint)
        }

        if (!settled) {
            postInvalidateOnAnimation()
        }
    }
}
