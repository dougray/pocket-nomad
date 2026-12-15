package org.nomadpocket.app.tools

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.PI
import kotlin.math.pow

/**
 * The sums behind Pocket Calculators. Mirrors Shared/PocketMath.swift;
 * both are tested with the same values.
 */
object PocketMath {

    private val ambiguous = Regex("""-?[1-9]\d{0,2}\.\d{3}""")
    private val grouped = Regex("""-?\d{1,3}(,\d{3})+(\.\d*)?""")
    private val plain = Regex("""-?(\d+(\.\d*)?|\.\d+)""")

    /** A typed number, or null when it is not one or could be read two ways. */
    fun parse(text: String, commaIsDecimal: Boolean): Double? {
        var s = text.trim()
        if (commaIsDecimal) {
            if (ambiguous.matches(s)) return null // 1.000: one, or a thousand?
            if (',' in s) {
                if ('.' in s) return null
                s = s.replace(',', '.')
            }
        } else if (grouped.matches(s)) {
            s = s.replace(",", "")
        }
        if (!plain.matches(s)) return null
        return s.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    enum class Dimension { LENGTH, WEIGHT, VOLUME, TEMPERATURE, PRESSURE, SPEED }

    /** [factor] is the size in metres, kilograms, litres, kilopascals or metres per second. */
    enum class Measure(val dimension: Dimension, val factor: Double) {
        INCH(Dimension.LENGTH, 0.0254), FOOT(Dimension.LENGTH, 0.3048), YARD(Dimension.LENGTH, 0.9144),
        MILE(Dimension.LENGTH, 1609.344), MILLIMETRE(Dimension.LENGTH, 0.001), METRE(Dimension.LENGTH, 1.0),
        KILOMETRE(Dimension.LENGTH, 1000.0),
        OUNCE(Dimension.WEIGHT, 0.45359237 / 16), POUND(Dimension.WEIGHT, 0.45359237),
        GRAM(Dimension.WEIGHT, 0.001), KILOGRAM(Dimension.WEIGHT, 1.0),
        US_QUART(Dimension.VOLUME, 3.785411784 / 4), US_GALLON(Dimension.VOLUME, 3.785411784),
        LITRE(Dimension.VOLUME, 1.0),
        // Temperatures are offsets, not factors; handled apart.
        CELSIUS(Dimension.TEMPERATURE, 1.0), FAHRENHEIT(Dimension.TEMPERATURE, 1.0), KELVIN(Dimension.TEMPERATURE, 1.0),
        PSI(Dimension.PRESSURE, 6.894757293), KILOPASCAL(Dimension.PRESSURE, 1.0),
        BAR(Dimension.PRESSURE, 100.0), ATMOSPHERE(Dimension.PRESSURE, 101.325),
        MPH(Dimension.SPEED, 0.44704), KMH(Dimension.SPEED, 1 / 3.6), KNOT(Dimension.SPEED, 1852.0 / 3600),
        METRES_PER_SECOND(Dimension.SPEED, 1.0),
    }

    fun convert(value: Double, from: Measure, to: Measure): Double? {
        if (!value.isFinite() || from.dimension != to.dimension) return null
        if (from.dimension != Dimension.TEMPERATURE) return finite(value * from.factor / to.factor)
        val kelvin = when (from) {
            Measure.CELSIUS -> value + 273.15
            Measure.FAHRENHEIT -> (value - 32) * 5 / 9 + 273.15
            else -> value
        }
        if (kelvin < -1e-9) return null // below absolute zero
        return finite(
            when (to) {
                Measure.CELSIUS -> kelvin - 273.15
                Measure.FAHRENHEIT -> (kelvin - 273.15) * 9 / 5 + 32
                else -> kelvin
            },
        )
    }

    /** AWG numbers from 4/0 (-3) to 30. */
    val gauges = -3..30

    /** Solid annealed copper at 20 °C. */
    fun ohmsPerMetre(awg: Int): Double? {
        if (awg !in gauges) return null
        val millimetres = 0.127 * 92.0.pow((36 - awg) / 39.0)
        return 0.017241 / (PI / 4 * millimetres * millimetres)
    }

    fun voltageDrop(oneWayMetres: Double, amps: Double, awg: Int): Double? {
        val ohms = ohmsPerMetre(awg) ?: return null
        return if (positive(oneWayMetres, amps)) finite(2 * oneWayMetres * amps * ohms) else null // out and back
    }

    /** The thinnest wire (highest AWG number) that keeps the drop within the limit. */
    fun smallestGauge(oneWayMetres: Double, amps: Double, volts: Double, maxPercent: Double): Int? {
        if (!positive(volts, maxPercent)) return null
        return gauges.reversed().firstOrNull { awg ->
            val drop = voltageDrop(oneWayMetres, amps, awg)
            drop != null && drop / volts * 100 <= maxPercent
        }
    }

    fun boxVolume(length: Double, width: Double, height: Double): Double? =
        if (positive(length, width, height)) finite(length * width * height) else null

    fun circleArea(diameter: Double): Double? =
        if (positive(diameter)) finite(PI / 4 * diameter * diameter) else null

    fun cylinderVolume(diameter: Double, height: Double): Double? {
        val area = circleArea(diameter) ?: return null
        return if (positive(height)) finite(area * height) else null
    }

    /** A knot is taken to halve the rope's strength. */
    const val KNOT_FACTOR = 0.5

    fun workingLoad(breaking: Double, safetyFactor: Double, knotted: Boolean): Double? =
        if (positive(breaking, safetyFactor)) finite(breaking * (if (knotted) KNOT_FACTOR else 1.0) / safetyFactor) else null

    /** Six significant digits, no grouping, so a result can be typed back in. */
    fun show(value: Double, commaIsDecimal: Boolean): String {
        if (!value.isFinite()) return "∞"
        val text = if (value == 0.0) "0"
        else BigDecimal(value).round(MathContext(6)).stripTrailingZeros().toPlainString()
        return if (commaIsDecimal) text.replace('.', ',') else text
    }

    /** -3 is written 4/0, 0 is 1/0. */
    fun gaugeName(awg: Int): String = if (awg <= 0) "${1 - awg}/0" else "$awg"

    private fun positive(vararg values: Double) = values.all { it.isFinite() && it > 0 }
    private fun finite(value: Double): Double? = value.takeIf { it.isFinite() }
}
