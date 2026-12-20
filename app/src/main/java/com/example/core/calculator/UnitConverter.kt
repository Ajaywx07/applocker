package com.example.core.calculator

enum class UnitCategory(val label: String) {
    LENGTH("Length"),
    MASS("Mass"),
    TEMPERATURE("Temperature"),
    DATA("Data"),
    SPEED("Speed"),
    VOLUME("Volume")
}

data class UnitOption(
    val id: String,
    val label: String,
    val symbol: String,
    val toBaseFactor: Double = 1.0
)

object UnitConverter {

    val unitsByCategory: Map<UnitCategory, List<UnitOption>> = mapOf(
        UnitCategory.LENGTH to listOf(
            UnitOption("m", "Meter", "m", 1.0),
            UnitOption("km", "Kilometer", "km", 1000.0),
            UnitOption("cm", "Centimeter", "cm", 0.01),
            UnitOption("mm", "Millimeter", "mm", 0.001),
            UnitOption("mi", "Mile", "mi", 1609.344),
            UnitOption("ft", "Foot", "ft", 0.3048),
            UnitOption("in", "Inch", "in", 0.0254)
        ),
        UnitCategory.MASS to listOf(
            UnitOption("kg", "Kilogram", "kg", 1.0),
            UnitOption("g", "Gram", "g", 0.001),
            UnitOption("mg", "Milligram", "mg", 0.000001),
            UnitOption("lb", "Pound", "lb", 0.45359237),
            UnitOption("oz", "Ounce", "oz", 0.028349523125)
        ),
        UnitCategory.TEMPERATURE to listOf(
            UnitOption("c", "Celsius", "°C"),
            UnitOption("f", "Fahrenheit", "°F"),
            UnitOption("k", "Kelvin", "K")
        ),
        UnitCategory.DATA to listOf(
            UnitOption("b", "Byte", "B", 1.0),
            UnitOption("kb", "Kilobyte", "KB", 1024.0),
            UnitOption("mb", "Megabyte", "MB", 1024.0 * 1024.0),
            UnitOption("gb", "Gigabyte", "GB", 1024.0 * 1024.0 * 1024.0),
            UnitOption("tb", "Terabyte", "TB", 1024.0 * 1024.0 * 1024.0 * 1024.0)
        ),
        UnitCategory.SPEED to listOf(
            UnitOption("ms", "Meters/sec", "m/s", 1.0),
            UnitOption("kmh", "Kilometers/hr", "km/h", 1.0 / 3.6),
            UnitOption("mph", "Miles/hr", "mph", 0.44704),
            UnitOption("kn", "Knot", "kn", 0.514444)
        ),
        UnitCategory.VOLUME to listOf(
            UnitOption("l", "Liter", "L", 1.0),
            UnitOption("ml", "Milliliter", "mL", 0.001),
            UnitOption("gal", "US Gallon", "gal", 3.785411784),
            UnitOption("cup", "US Cup", "cup", 0.2365882365)
        )
    )

    fun convert(
        category: UnitCategory,
        value: Double,
        from: UnitOption,
        to: UnitOption
    ): Double {
        if (from.id == to.id) return value
        return if (category == UnitCategory.TEMPERATURE) {
            val celsius = when (from.id) {
                "c" -> value
                "f" -> (value - 32.0) * 5.0 / 9.0
                "k" -> value - 273.15
                else -> value
            }
            when (to.id) {
                "c" -> celsius
                "f" -> celsius * 9.0 / 5.0 + 32.0
                "k" -> celsius + 273.15
                else -> celsius
            }
        } else {
            val baseValue = value * from.toBaseFactor
            baseValue / to.toBaseFactor
        }
    }
}
