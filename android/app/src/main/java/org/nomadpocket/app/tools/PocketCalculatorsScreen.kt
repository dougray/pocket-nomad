package org.nomadpocket.app.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nomadpocket.app.tools.PocketMath.Dimension
import org.nomadpocket.app.tools.PocketMath.Measure
import org.nomadpocket.app.ui.FormSection
import org.nomadpocket.app.ui.Footnote
import org.nomadpocket.i18n.tr
import org.nomadpocket.i18n.trf
import java.text.DecimalFormatSymbols

/** Four shop and field sums. A port of App/Sources/Tools/PocketCalculatorsView.swift. */
private enum class Calculator(val title: String) {
    UNITS("Unit Converter"), VOLTAGE("Voltage Drop"), SHAPES("Area & Volume"), ROPE("Rope Working Load")
}

@Composable
fun PocketCalculatorsScreen(modifier: Modifier) {
    var open by rememberSaveable { mutableStateOf<Calculator?>(null) }
    BackHandler(enabled = open != null) { open = null }
    Column(modifier.verticalScroll(rememberScrollState())) {
        val current = open
        if (current == null) {
            for (c in Calculator.entries) {
                ListItem(headlineContent = { Text(tr(c.title)) }, modifier = Modifier.clickable { open = c })
                HorizontalDivider()
            }
        } else {
            TextButton(onClick = { open = null }) { Text("‹ " + tr("Pocket Calculators")) }
            Text(tr(current.title), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            when (current) {
                Calculator.UNITS -> UnitConverter()
                Calculator.VOLTAGE -> VoltageDrop()
                Calculator.SHAPES -> ShapeVolume()
                Calculator.ROPE -> RopeLoad()
            }
        }
    }
}

/** The separator the keyboard types, which follows the phone's region rather than the app language. */
private fun commaIsDecimal() = DecimalFormatSymbols.getInstance().decimalSeparator == ','
private fun number(text: String) = PocketMath.parse(text, commaIsDecimal())
private fun positive(text: String) = number(text)?.takeIf { it > 0 }
private fun show(value: Double) = PocketMath.show(value, commaIsDecimal())

@Composable
private fun NumberField(label: String, text: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        label = { Text(tr(label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun <T> Choice(label: String, value: T, options: List<T>, name: @Composable (T) -> String, onPick: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("${tr(label)}: ${name(value)}") }
        DropdownMenu(expanded, { expanded = false }) {
            for (o in options) DropdownMenuItem(text = { Text(name(o)) }, onClick = { onPick(o); expanded = false })
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    ListItem(headlineContent = { Text(value, fontSize = 22.sp, fontWeight = FontWeight.SemiBold) }, overlineContent = { Text(tr(label)) })
}

@Composable
private fun Prompt(text: String) {
    Text(tr(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val Measure.symbol: String
    get() = when (this) {
        Measure.INCH -> "in"
        Measure.FOOT -> "ft"
        Measure.YARD -> "yd"
        Measure.MILE -> "mi"
        Measure.MILLIMETRE -> "mm"
        Measure.METRE -> "m"
        Measure.KILOMETRE -> "km"
        Measure.OUNCE -> "oz"
        Measure.POUND -> "lb"
        Measure.GRAM -> "g"
        Measure.KILOGRAM -> "kg"
        Measure.US_QUART -> "qt (US)"
        Measure.US_GALLON -> "gal (US)"
        Measure.LITRE -> "L"
        Measure.CELSIUS -> "°C"
        Measure.FAHRENHEIT -> "°F"
        Measure.KELVIN -> "K"
        Measure.PSI -> "psi"
        Measure.KILOPASCAL -> "kPa"
        Measure.BAR -> "bar"
        Measure.ATMOSPHERE -> "atm"
        Measure.MPH -> "mph"
        Measure.KMH -> "km/h"
        Measure.KNOT -> "kn"
        Measure.METRES_PER_SECOND -> "m/s"
    }

private val Dimension.title: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
private val Dimension.units: List<Measure> get() = Measure.entries.filter { it.dimension == this }

@Composable
private fun UnitConverter() {
    var dimension by rememberSaveable { mutableStateOf(Dimension.LENGTH) }
    var from by rememberSaveable { mutableStateOf(Measure.FOOT) }
    var to by rememberSaveable { mutableStateOf(Measure.METRE) }
    var text by rememberSaveable { mutableStateOf("1") }
    FormSection {
        Choice("Measure", dimension, Dimension.entries, { tr(it.title) }) {
            dimension = it
            from = it.units[0]
            to = it.units.getOrElse(1) { _ -> it.units[0] }
        }
        NumberField("Value", text) { text = it }
        Choice("From", from, dimension.units, { it.symbol }) { from = it }
        Choice("To", to, dimension.units, { it.symbol }) { to = it }
    }
    FormSection(tr("Result")) {
        val result = number(text)?.let { PocketMath.convert(it, from, to) }
        if (result != null) Line("Result", "${show(result)} ${to.symbol}") else Prompt("Enter a number.")
    }
}

private enum class LengthUnit(val label: String, val metres: Double) { FT("ft", 0.3048), M("m", 1.0) }

@Composable
private fun VoltageDrop() {
    var length by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(LengthUnit.FT) }
    var amps by rememberSaveable { mutableStateOf("") }
    var volts by rememberSaveable { mutableStateOf("12") }
    var awg by rememberSaveable { mutableStateOf(12) }
    var percent by rememberSaveable { mutableStateOf(3) }
    FormSection {
        NumberField("One-way length", length) { length = it }
        Choice("Unit", unit, LengthUnit.entries, { it.label }) { unit = it }
        NumberField("Current (A)", amps) { amps = it }
        NumberField("Supply voltage (V)", volts) { volts = it }
        Choice("Wire gauge (AWG)", awg, PocketMath.gauges.toList(), { PocketMath.gaugeName(it) }) { awg = it }
        Choice("Largest drop allowed", percent, listOf(1, 2, 3, 5, 10), { "$it%" }) { percent = it }
    }
    FormSection(tr("Result")) {
        val metres = positive(length)?.times(unit.metres)
        val a = positive(amps)
        val v = positive(volts)
        val drop = if (metres != null && a != null) PocketMath.voltageDrop(metres, a, awg) else null
        if (metres != null && a != null && v != null && drop != null) {
            Line("Drop", "${show(drop)} V  ·  ${show(drop / v * 100)}%")
            val best = PocketMath.smallestGauge(metres, a, v, percent.toDouble())
            Text(
                if (best != null) trf("Thinnest wire within %@ (voltage drop only): AWG %@", "$percent%", PocketMath.gaugeName(best))
                else tr("No gauge up to 4/0 meets that."),
            )
        } else {
            Prompt("Enter a number above zero.")
        }
        Footnote(tr("Solid copper at 20 °C. This does not say the wire can safely carry the current."))
    }
}

private enum class Shape(val title: String) { BOX("Box"), CYLINDER("Cylinder"), CIRCLE("Circle") }

@Composable
private fun ShapeVolume() {
    var shape by rememberSaveable { mutableStateOf(Shape.BOX) }
    var unit by rememberSaveable { mutableStateOf(LengthUnit.FT) }
    var length by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    var diameter by rememberSaveable { mutableStateOf("") }
    fun metres(text: String) = positive(text)?.times(unit.metres)

    FormSection {
        Choice("Shape", shape, Shape.entries, { tr(it.title) }) { shape = it }
        Choice("Unit", unit, LengthUnit.entries, { it.label }) { unit = it }
        if (shape == Shape.BOX) {
            NumberField("Length", length) { length = it }
            NumberField("Width", width) { width = it }
        } else {
            NumberField("Diameter", diameter) { diameter = it }
        }
        if (shape != Shape.CIRCLE) NumberField("Height", height) { height = it }
    }
    FormSection(tr("Result")) {
        val area = if (shape == Shape.CIRCLE) metres(diameter)?.let { PocketMath.circleArea(it) } else null
        val volume = when (shape) {
            Shape.BOX -> {
                val l = metres(length)
                val w = metres(width)
                val h = metres(height)
                if (l != null && w != null && h != null) PocketMath.boxVolume(l, w, h) else null
            }
            Shape.CYLINDER -> {
                val d = metres(diameter)
                val h = metres(height)
                if (d != null && h != null) PocketMath.cylinderVolume(d, h) else null
            }
            Shape.CIRCLE -> null
        }
        when {
            area != null -> Line("Area", "${show(area)} m²  ·  ${show(area / (0.3048 * 0.3048))} ft²")
            volume != null -> {
                Line("Volume", "${show(volume)} m³  ·  ${show(volume / (0.3048 * 0.3048 * 0.3048))} ft³")
                Line("US gallons", show(volume * 1000 / 3.785411784))
                Line("Litres", show(volume * 1000))
                // Water at about 1000 kg per cubic metre.
                Line("Water weight", "${show(volume * 1000)} kg  ·  ${show(volume * 1000 / 0.45359237)} lb")
            }
            else -> Prompt("Enter a number above zero.")
        }
    }
}

@Composable
private fun RopeLoad() {
    var breaking by rememberSaveable { mutableStateOf("") }
    var factor by rememberSaveable { mutableStateOf(10) }
    var knotted by rememberSaveable { mutableStateOf(false) }
    FormSection {
        NumberField("Breaking strength", breaking) { breaking = it }
        Choice("Safety factor", factor, listOf(5, 10, 15), { "$it" }) { factor = it }
        ToggleRow(tr("Knotted"), knotted) { knotted = it }
    }
    FormSection(tr("Result")) {
        val load = positive(breaking)?.let { PocketMath.workingLoad(it, factor.toDouble(), knotted) }
        if (load != null) Line("Working load", show(load)) else Prompt("Enter a number above zero.")
        Text("⚠ " + tr("Not for lifting or holding people."), color = MaterialTheme.colorScheme.error)
        Footnote(tr("Use the breaking strength on the rope's label; the result is in the same unit. A knot is taken to halve the rope's strength."))
    }
}
