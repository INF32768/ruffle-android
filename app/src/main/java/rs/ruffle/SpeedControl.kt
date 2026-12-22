package rs.ruffle

import java.math.BigDecimal
import kotlin.math.roundToInt

/**
 * Pure conversion and validation helpers for the speed control dialog.
 *
 * Slider positions 0..10 represent 0.0x..1.0x in 0.1x steps, and positions
 * 11..19 represent 2.0x..10.0x in 1.0x steps. The numeric input additionally
 * accepts values up to 100x.
 */
object SpeedControl {
    const val MIN_SPEED = 0.0
    const val MAX_INPUT_SPEED = 100.0
    const val MAX_SLIDER_SPEED = 10.0
    const val DEFAULT_SPEED = 1.0
    const val SLIDER_MAX_PROGRESS = 19

    fun clampSpeed(speed: Double): Double {
        return if (speed.isFinite()) {
            speed.coerceIn(MIN_SPEED, MAX_INPUT_SPEED)
        } else {
            DEFAULT_SPEED
        }
    }

    fun effectiveSpeed(enabled: Boolean, speed: Double): Double {
        return if (enabled) clampSpeed(speed) else DEFAULT_SPEED
    }

    /** Maps a slider progress (0..19) to its multiplier. */
    fun progressToSpeed(progress: Int): Double {
        val clamped = progress.coerceIn(0, SLIDER_MAX_PROGRESS)
        return if (clamped <= 10) {
            clamped / 10.0
        } else {
            (clamped - 9).toDouble()
        }
    }

    /** Maps an arbitrary multiplier to the nearest slider progress. */
    fun speedToProgress(speed: Double): Int {
        if (!speed.isFinite()) {
            return 10
        }
        val clamped = speed.coerceIn(MIN_SPEED, MAX_SLIDER_SPEED)
        return when {
            clamped <= 1.0 -> (clamped * 10.0).roundToInt().coerceIn(0, 10)
            clamped < 1.5 -> 10
            clamped < MAX_SLIDER_SPEED -> clamped.roundToInt().coerceIn(2, 10) + 9
            else -> SLIDER_MAX_PROGRESS
        }
    }

    /** Parses and clamps user input. Returns null when the input is not a number. */
    fun parseSpeedInput(text: String): Double? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return null
        }
        val value = trimmed.toDoubleOrNull() ?: return null
        if (!value.isFinite()) {
            return null
        }
        return value.coerceIn(MIN_SPEED, MAX_INPUT_SPEED)
    }

    fun formatSpeed(speed: Double): String {
        val clamped = clampSpeed(speed)
        if (clamped == clamped.toLong().toDouble()) {
            return clamped.toLong().toString()
        }
        return BigDecimal.valueOf(clamped).stripTrailingZeros().toPlainString()
    }
}
