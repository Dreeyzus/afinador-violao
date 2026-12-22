package com.afinador.violao

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : Activity() {

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        private const val STATE_TUNING_INDEX = "tuning_index"
        private const val IN_TUNE_TOLERANCE_CENTS = 3.0f
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val tonePlayer = ReferenceTonePlayer()
    private var pitchEngine: AudioPitchEngine? = null

    private var currentTuningIndex = 0
    private val currentTuning: GuitarTuning get() = Tunings.ALL[currentTuningIndex]

    private var isListening = false
    private var pausedByUser = false
    private var activeStringIndex = -1
    private var smoothedCents = 0f
    private var smoothedFreq = 0f
    private var wasInTune = false
    private var lastHapticMs = 0L

    // Theme colors resolved from light/dark OS mode
    private var colBg = 0
    private var colSurface = 0
    private var colSurfaceActive = 0
    private var colBorder = 0
    private var colText = 0
    private var colMuted = 0
    private var colAccent = 0
    private var colAccentSoft = 0

    // Views
    private lateinit var rootFrame: FrameLayout
    private lateinit var mainContainer: LinearLayout
    private lateinit var permissionOverlay: LinearLayout
    private lateinit var permissionError: TextView

    private lateinit var tuningChip: TextView
    private lateinit var micChip: LinearLayout
    private lateinit var micDot: View
    private lateinit var micLabel: TextView

    private lateinit var noteLetterView: TextView
    private lateinit var noteAccView: TextView
    private lateinit var noteOctView: TextView
    private lateinit var statusView: TextView
    private lateinit var rulerMeter: RulerMeterView
    private lateinit var readoutView: TextView

    private lateinit var stringsRow: LinearLayout
    private val stringCards = ArrayList<StringCardHolder>(6)

    private class StringCardHolder(
        val root: LinearLayout,
        val numText: TextView,
        val noteText: TextView
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
    private fun dpf(value: Float): Float = value * resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            currentTuningIndex = savedInstanceState
                .getInt(STATE_TUNING_INDEX, 0)
                .coerceIn(0, Tunings.ALL.lastIndex)
        }

        resolveThemeColors()
        configureSystemBars()
        buildUi()
        renderStringCards()

        pitchEngine = AudioPitchEngine(
            onPitch = { freq ->
                mainHandler.post { handlePitch(freq) }
            },
            onSilence = {
                mainHandler.post { renderIdle() }
            },
            onError = {
                mainHandler.post {
                    isListening = false
                    updateMicChip()
                    statusView.text = "Microfone indisponível"
                }
            }
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TUNING_INDEX, currentTuningIndex)
    }

    override fun onResume() {
        super.onResume()
        if (hasMicPermission()) {
            permissionOverlay.visibility = View.GONE
            if (!pausedByUser) {
                startListening()
            }
        } else {
            permissionOverlay.visibility = View.VISIBLE
            updateMicChip()
        }
    }

    override fun onPause() {
        super.onPause()
        stopListening()
        tonePlayer.release()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopListening()
        tonePlayer.release()
        mainHandler.removeCallbacksAndMessages(null)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                permissionError.text = ""
                permissionOverlay.visibility = View.GONE
                pausedByUser = false
                startListening()
            } else {
                permissionError.text = "Permita o microfone nas configurações do Android para afinar."
            }
        }
    }

    private fun hasMicPermission(): Boolean {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    private fun resolveThemeColors() {
        colBg = getColor(R.color.bg)
        colSurface = getColor(R.color.surface)
        colSurfaceActive = getColor(R.color.surface_active)
        colBorder = getColor(R.color.border)
        colText = getColor(R.color.text_primary)
        colMuted = getColor(R.color.text_muted)
        colAccent = getColor(R.color.accent)
        colAccentSoft = getColor(R.color.accent_soft)
    }

    private fun isNightMode(): Boolean {
        val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    private fun configureSystemBars() {
        window.statusBarColor = colBg
        window.navigationBarColor = colBg
        val lightBars = !isNightMode()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.post {
                val controller = window.insetsController ?: return@post
                val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                controller.setSystemBarsAppearance(if (lightBars) flags else 0, flags)
            }
        } else {
            @Suppress("DEPRECATION")
            var vis = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            vis = if (lightBars) {
                vis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
            } else {
                vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv() else -1)
            }
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = vis
        }
    }

    private fun pillDrawable(fill: Int, stroke: Int = colBorder, radiusDp: Float = 999f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpf(radiusDp)
            setColor(fill)
            setStroke(dp(1), stroke)
        }
    }

    private fun buildUi() {
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(colBg)
        }

        mainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Respect system bars / cutouts cleanly
        mainContainer.setOnApplyWindowInsetsListener { v, insets ->
            val topInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(android.view.WindowInsets.Type.systemBars()).top
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            val bottomInset = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(android.view.WindowInsets.Type.systemBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            v.setPadding(dp(20), dp(14) + topInset, dp(20), dp(22) + bottomInset)
            insets
        }

        // --- TOP BAR ---
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        tuningChip = TextView(this).apply {
            text = "${currentTuning.chipLabel}  ▾"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colText)
            background = pillDrawable(colSurface)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            setOnClickListener { showTuningPicker() }
        }

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        micDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(7)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colMuted)
            }
        }

        micLabel = TextView(this).apply {
            text = "Pausado"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colText)
        }

        micChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillDrawable(colSurface)
            setPadding(dp(13), dp(9), dp(13), dp(9))
            addView(micDot)
            addView(micLabel)
            setOnClickListener {
                if (isListening) {
                    pausedByUser = true
                    stopListening()
                } else {
                    if (hasMicPermission()) {
                        pausedByUser = false
                        startListening()
                    } else {
                        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
                    }
                }
            }
        }

        topBar.addView(tuningChip)
        topBar.addView(spacer)
        topBar.addView(micChip)
        mainContainer.addView(topBar)

        // --- CENTER STAGE ---
        val stage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val noteRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        }

        noteLetterView = TextView(this).apply {
            text = "—"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 98f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = -0.04f
            fontFeatureSettings = "tnum"
            includeFontPadding = false
            setTextColor(colMuted)
            alpha = 0.45f
        }

        noteAccView = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 36f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colMuted)
            translationY = -dpf(38f)
            setPadding(dp(2), 0, 0, 0)
        }

        noteOctView = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(colMuted)
            setPadding(dp(4), 0, 0, dp(10))
        }

        noteRow.addView(noteLetterView)
        noteRow.addView(noteAccView)
        noteRow.addView(noteOctView)

        statusView = TextView(this).apply {
            text = "Toque uma corda"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colMuted)
            setPadding(0, dp(8), 0, dp(30))
        }

        rulerMeter = RulerMeterView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(64)
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
        }

        readoutView = TextView(this).apply {
            text = "0¢  ·  — Hz"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(colMuted)
            setPadding(0, dp(14), 0, 0)
        }

        stage.addView(noteRow)
        stage.addView(statusView)
        stage.addView(rulerMeter)
        stage.addView(readoutView)
        mainContainer.addView(stage)

        // --- BOTTOM 6-STRING DOCK ---
        stringsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val hintView = TextView(this).apply {
            text = "Toque na corda para ouvir a referência"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(colMuted)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        mainContainer.addView(stringsRow)
        mainContainer.addView(hintView)
        rootFrame.addView(mainContainer)

        // --- MINIMAL PERMISSION OVERLAY (shown only until granted once) ---
        permissionOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(colBg)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val permTitle = TextView(this).apply {
            text = "Afinador"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = -0.03f
            setTextColor(colText)
            gravity = Gravity.CENTER
        }

        val permSub = TextView(this).apply {
            text = "6 cordas. Ative o microfone para começar a afinar."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(colMuted)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(24))
        }

        val permBtn = TextView(this).apply {
            text = "Ativar microfone"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(colBg)
            background = pillDrawable(colText, Color.TRANSPARENT)
            setPadding(dp(28), dp(14), dp(28), dp(14))
            setOnClickListener {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            }
        }

        permissionError = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFFFF9F0A.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        }

        permissionOverlay.addView(permTitle)
        permissionOverlay.addView(permSub)
        permissionOverlay.addView(permBtn)
        permissionOverlay.addView(permissionError)
        rootFrame.addView(permissionOverlay)

        setContentView(rootFrame)
    }

    private fun renderStringCards() {
        stringsRow.removeAllViews()
        stringCards.clear()
        activeStringIndex = -1

        val strings = currentTuning.strings
        for (i in strings.indices) {
            val s = strings[i]
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = pillDrawable(colSurface, colBorder, 16f)
                layoutParams = LinearLayout.LayoutParams(0, dp(60), 1f).apply {
                    marginStart = if (i == 0) 0 else dp(4)
                    marginEnd = if (i == strings.lastIndex) 0 else dp(4)
                }
            }

            val numTv = TextView(this).apply {
                text = s.number.toString()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                fontFeatureSettings = "tnum"
                setTextColor(colMuted)
            }

            val noteTv = TextView(this).apply {
                text = s.shortLabel
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(colText)
            }

            card.addView(numTv)
            card.addView(noteTv)
            card.setOnClickListener {
                tonePlayer.play(s.frequency)
                card.animate()
                    .scaleX(0.93f).scaleY(0.93f)
                    .setDuration(90)
                    .withEndAction {
                        card.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
                    }
                    .start()
            }

            stringsRow.addView(card)
            stringCards.add(StringCardHolder(card, numTv, noteTv))
        }
    }

    private fun showTuningPicker() {
        val titles = Tunings.ALL.map { it.title }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Afinação")
            .setSingleChoiceItems(titles, currentTuningIndex) { dialog, which ->
                if (which != currentTuningIndex) {
                    currentTuningIndex = which
                    tuningChip.text = "${currentTuning.chipLabel}  ▾"
                    renderStringCards()
                    renderIdle()
                }
                dialog.dismiss()
            }
            .show()
    }

    private fun startListening() {
        if (isListening) return
        isListening = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateMicChip()
        statusView.text = "Toque uma corda"
        pitchEngine?.start()
    }

    private fun stopListening() {
        isListening = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        pitchEngine?.stop()
        updateMicChip()
        renderIdle()
    }

    private fun updateMicChip() {
        val dotDrawable = micDot.background as? GradientDrawable
        dotDrawable?.setColor(if (isListening) colAccent else colMuted)
        micLabel.text = if (isListening) "Ouvindo" else "Pausado"
    }

    private fun handlePitch(rawFreq: Float) {
        if (!isListening) return

        val match = Tunings.findNearest(currentTuning, rawFreq)
        val idx = match.stringIndex

        if (idx != activeStringIndex) {
            smoothedCents = match.cents
            smoothedFreq = rawFreq
            wasInTune = false
            updateCardStyle(activeStringIndex, selected = false, inTune = false)
            activeStringIndex = idx
        } else {
            smoothedCents += (match.cents - smoothedCents) * 0.28f
            smoothedFreq += (rawFreq - smoothedFreq) * 0.28f
        }

        val inTune = abs(smoothedCents) <= IN_TUNE_TOLERANCE_CENTS

        noteLetterView.alpha = 1f
        noteLetterView.text = match.string.letter
        noteAccView.text = match.string.accidental
        noteOctView.text = match.string.octave.toString()

        val noteColor = if (inTune) colAccent else colText
        noteLetterView.setTextColor(noteColor)
        noteAccView.setTextColor(if (inTune) colAccent else colMuted)

        if (inTune) {
            statusView.text = "Afinação exata"
            statusView.setTextColor(colAccent)
            val now = SystemClock.elapsedRealtime()
            if (!wasInTune && now - lastHapticMs > 1200L) {
                triggerSubtleHaptic()
                lastHapticMs = now
            }
            wasInTune = true
        } else {
            wasInTune = false
            statusView.setTextColor(colMuted)
            statusView.text = if (smoothedCents < 0f) "Aperte a tarraxa" else "Solte a tarraxa"
        }

        val roundedCents = smoothedCents.roundToInt()
        val sign = if (roundedCents > 0) "+" else ""
        readoutView.text = String.format(Locale.US, "%s%d¢  ·  %.1f Hz", sign, roundedCents, smoothedFreq)

        rulerMeter.setReading(smoothedCents, inTune)
        updateCardStyle(idx, selected = true, inTune = inTune)
    }

    private fun renderIdle() {
        wasInTune = false
        noteLetterView.text = "—"
        noteLetterView.setTextColor(colMuted)
        noteLetterView.alpha = 0.45f
        noteAccView.text = ""
        noteOctView.text = ""
        statusView.setTextColor(colMuted)
        statusView.text = if (isListening) "Toque uma corda" else "Microfone pausado"
        readoutView.text = "0¢  ·  — Hz"
        rulerMeter.setIdle()

        if (activeStringIndex != -1) {
            updateCardStyle(activeStringIndex, selected = false, inTune = false)
            activeStringIndex = -1
        }
    }

    private fun updateCardStyle(index: Int, selected: Boolean, inTune: Boolean) {
        if (index !in stringCards.indices) return
        val holder = stringCards[index]
        when {
            selected && inTune -> {
                holder.root.background = pillDrawable(colAccentSoft, colAccent, 16f)
                holder.numText.setTextColor(colAccent)
                holder.noteText.setTextColor(colAccent)
            }
            selected -> {
                holder.root.background = pillDrawable(colSurfaceActive, colText, 16f)
                holder.numText.setTextColor(colMuted)
                holder.noteText.setTextColor(colText)
            }
            else -> {
                holder.root.background = pillDrawable(colSurface, colBorder, 16f)
                holder.numText.setTextColor(colMuted)
                holder.noteText.setTextColor(colText)
            }
        }
    }

    private fun triggerSubtleHaptic() {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() != true) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(14L, 120))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(14L)
            }
        } catch (_: Throwable) {
        }
    }
}
