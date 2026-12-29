package io.raylytics.justmyweather.view

/**
 * The catalog of modules that can sit on the glance grid.
 *
 * This exists because not every module is a station reading. [Reading] wraps
 * the [WeatherField] catalog — a number or a phrase measured at a station —
 * while [Sun] is worked out on the device from the date and where you are, has
 * no threshold you could sensibly alert on, and draws a table rather than a
 * value, and [Forecast] is a whole grid of NWS's model output with a framing
 * toggle of its own. Forcing it into `WeatherField` would have bent that enum's contract
 * ("how to render its value from a WeatherSnapshot") and put a nonsense entry
 * in the alert builder, which iterates `WeatherField` on purpose.
 *
 * **To add a module:** add a subtype here and a branch wherever the compiler
 * points — the `when`s over this type are exhaustive with no `else`. A module
 * that is just another station reading needs nothing here at all: add it to
 * `WeatherField` and it appears through [Reading].
 *
 * [key] is the stable persistence token — never rename one once shipped.
 */
sealed interface ModuleKey {
    val key: String
    val defaultLabel: String

    /** The footprint a fresh config gives this module. */
    val defaultSize: ModuleSize

    /**
     * The smallest footprint this module can be shrunk to. Sized to what it
     * has to say: a reading or a vs. yesterday or tomorrow pair reads in one cell; the sun
     * table and the forecast grid do not. This is the floor the corner drag, the accessibility actions
     * and the customize screen all stop at, and the codec clamps a stored size
     * up to it, so a module is never drawn in a tile it cannot fill honestly.
     */
    val minSize: ModuleSize

    /** A reading from the weather station: temperature, wind, conditions… */
    data class Reading(val field: WeatherField) : ModuleKey {
        // `this.field` throughout: a bare `field` inside an accessor is
        // Kotlin's backing-field keyword, not this constructor property — the
        // same trap docs/extending.md warns about for FieldSetting.label.
        override val key: String get() = this.field.key
        override val defaultLabel: String get() = this.field.defaultLabel
        override val defaultSize: ModuleSize get() = this.field.defaultSize
        override val minSize: ModuleSize get() = this.field.minSize
    }

    /** Sunrise and sunset. Computed, not fetched, so it works with no signal. */
    data object Sun : ModuleKey {
        override val key: String get() = "sun"
        override val defaultLabel: String get() = "Sun"

        /** Full width and two rows by default: at that size the module draws
         * the two-day table, which is the form that answers "which sunrise?"
         * without hanging a "tomorrow" off a time. Shrink it and it condenses. */
        override val defaultSize: ModuleSize get() = ModuleSize(4, 2)

        /** Two times with their words need two cells side by side; one cell
         * cannot hold "Sunrise 6:57 AM" over "Sunset 8:36 PM" legibly. */
        override val minSize: ModuleSize get() = ModuleSize(2, 1)
    }

    /**
     * The forecast: hours or days ahead, from NWS's model rather than a
     * station. A module like any other so it is moved and resized with the
     * same drag and corner as a reading — the user asked for every tile to
     * carry the same interaction, and a fixed section under the grid did not.
     */
    data object Forecast : ModuleKey {
        override val key: String get() = "forecast"
        override val defaultLabel: String get() = "Forecast"

        /** The full width and four rows: a header plus two rows of hour tiles,
         * which is what "a day at a glance" needs before scrolling. */
        override val defaultSize: ModuleSize get() = ModuleSize(4, 4)

        /** Two cells across is two hour tiles (or one day tile) per row; two
         * down is the header and one row of them. Smaller has no forecast in
         * it. */
        override val minSize: ModuleSize get() = ModuleSize(2, 2)
    }

    /**
     * Today's forecast high and low against yesterday's. Not a station
     * reading — yesterday's half comes from the app's own record of past
     * forecasts (data/DayRangeHistory) — and not offered as a widget: the
     * widget refresh does not keep that record.
     */
    data object VsYesterday : ModuleKey {
        override val key: String get() = "vs_yesterday"
        override val defaultLabel: String get() = "Vs. yesterday"

        /** Two lines, "High 68° ↑5°" over "Low 41° ↓3°", in half the width. */
        override val defaultSize: ModuleSize get() = ModuleSize(2, 1)

        /** One cell swaps the names for a letter each: "H 68° ↑5°" over
         * "L 41° ↓3°", which is all the module has to say. */
        override val minSize: ModuleSize get() = ModuleSize.CELL
    }

    /**
     * Tomorrow's forecast high and low against today's: the mirror of
     * [VsYesterday], sized and drawn the same. Not offered as a widget for
     * the same reason: its today is the one the app's record and the
     * station's reports so far make up, which the widget refresh keeps
     * neither of.
     */
    data object VsTomorrow : ModuleKey {
        override val key: String get() = "vs_tomorrow"
        override val defaultLabel: String get() = "Vs. tomorrow"

        /** Two lines, "High 63° ↓5°" over "Low 44° ↑3°", in half the width. */
        override val defaultSize: ModuleSize get() = ModuleSize(2, 1)

        /** One cell swaps the names for a letter each, as [VsYesterday]. */
        override val minSize: ModuleSize get() = ModuleSize.CELL
    }

    /**
     * Where the weather is for: the place's name, and the way into choosing
     * another. A box fixed above the grid up to 0.5.3, and a module like any
     * other after it, so it moves and resizes with the same drag and corner.
     *
     * Shown from the start, unlike every other module added later: everyone
     * already had it on screen, so a layout saved before it was a module
     * gets it shown, first (ViewConfigCodec). Not offered as a widget: a
     * widget has no tap that opens Places.
     */
    data object Location : ModuleKey {
        override val key: String get() = "location"
        override val defaultLabel: String get() = "Location"

        /** One full-width row at the top, where the fixed box used to be. */
        override val defaultSize: ModuleSize get() = ModuleSize(4, 1)

        /** A name wraps and shrinks to fit a cell, as a phrase does. */
        override val minSize: ModuleSize get() = ModuleSize.CELL
    }

    companion object {
        /** Every module, in the order a fresh config lists them: the place
         * the weather is for, the station's readings, the computed extras,
         * then the forecast, with modules that belong together side by side.
         * An upgrade adds a new module to a saved view at the end, or beside
         * the module it names ([placedAfter]); [Location] alone goes first. */
        val catalog: List<ModuleKey> =
            listOf(Location) + WeatherField.entries.map(::Reading) + Sun + Forecast + VsYesterday + VsTomorrow

        /** The modules a home screen widget can show: all but the place's
         * name, which is not weather, and those whose data the widget
         * refresh does not fetch. */
        val widgetable: List<ModuleKey> get() = catalog - Location - VsYesterday - VsTomorrow

        fun byKey(key: String): ModuleKey? = catalog.firstOrNull { it.key == key }
    }
}

/** The field behind a [ModuleKey.Reading], or null for a module that is not
 * one. Saves callers a `when` when all they want is "is this a reading?". */
val ModuleKey.field: WeatherField?
    get() = (this as? ModuleKey.Reading)?.field

/**
 * The module this one belongs beside, or null when it stands alone. A saved
 * view lists modules in the user's own order, so an update that adds a
 * module cannot rely on [ModuleKey.catalog] to keep a pair together: the
 * user may have moved the older half anywhere. Naming it here puts the new
 * module directly after it ([ViewConfig.normalized]), hidden, so the two
 * are neighbours in Customize and on the glance once it is switched on.
 *
 * The module named must come earlier in the catalog, so it is already in
 * the list when this one is placed. Exhaustive on purpose: a new module or
 * field has to say whether it has a partner.
 */
val ModuleKey.placedAfter: ModuleKey?
    get() =
        when (this) {
            is ModuleKey.Reading ->
                when (this.field) {
                    WeatherField.FEELS_LIKE -> ModuleKey.Reading(WeatherField.TEMPERATURE)
                    WeatherField.DEW_POINT -> ModuleKey.Reading(WeatherField.HUMIDITY)
                    WeatherField.TEMPERATURE,
                    WeatherField.CONDITIONS,
                    WeatherField.WIND,
                    WeatherField.PRECIPITATION,
                    WeatherField.PRESSURE,
                    WeatherField.HUMIDITY,
                    WeatherField.VISIBILITY,
                    -> null
                }
            ModuleKey.VsTomorrow -> ModuleKey.VsYesterday
            ModuleKey.Location, ModuleKey.Sun, ModuleKey.Forecast, ModuleKey.VsYesterday -> null
        }

/**
 * Whether this module may be folded to a single cell that carries only its
 * name, to be opened with a tap ([ModuleSetting.collapsible]). Offered to
 * everything but a single number and the place's name: a number reads whole
 * in one cell, so a fold would add a tap for nothing, and a tap on the
 * name already means "choose a place". By contrast, a phrase, a table or the
 * forecast grid is cramped there or has no one-cell form at all.
 *
 * Stated outright rather than read off [ModuleKey.minSize]: the codec drops
 * a stored fold on a module that cannot fold, so tying the two together
 * meant letting Conditions and Vs. yesterday shrink to one cell would have
 * silently unfolded them for every user who had folded them.
 */
val ModuleKey.canCollapse: Boolean
    get() = this != ModuleKey.Location && this.field?.isNumeric != true
