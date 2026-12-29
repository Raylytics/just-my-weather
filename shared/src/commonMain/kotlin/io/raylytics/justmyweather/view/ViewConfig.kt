package io.raylytics.justmyweather.view

/**
 * One module's place in the user's view: whether it shows, an optional label
 * override, how much of the grid it occupies, and whether it rests folded.
 * The effective [label] falls back to the module's default.
 *
 * [collapsible] is for a module that cannot be shrunk to one cell
 * ([ModuleKey.canCollapse]): on the glance it then rests as a single cell
 * carrying only its name, and a tap opens it to [size] for the session. The
 * flag is only ever true for a module that can collapse — [ViewConfig
 * .setCollapsible] and the codec both refuse it for the others — so a reader
 * of the flag never has to ask twice.
 */
data class ModuleSetting(
    val module: ModuleKey,
    val visible: Boolean,
    val customLabel: String? = null,
    val size: ModuleSize = module.defaultSize,
    val collapsible: Boolean = false,
) {
    val label: String
        get() = customLabel?.takeIf { it.isNotBlank() } ?: module.defaultLabel
}

/**
 * The user's view as data: an ordered list of every module's setting. The
 * visible modules pack onto the glance's grid in this order, each at its
 * [ModuleSetting.size] — size is what makes a module prominent, so promote
 * one by enlarging it or moving it up; remove it by hiding it. All edits are
 * pure transforms returning a new config, so the customize screen and the
 * arrange gesture have no mutable state to get wrong and the logic is testable.
 *
 * The invariant: a ViewConfig always contains exactly one setting per entry in
 * [ModuleKey.catalog]. [normalized] enforces it, so loading an old or partial
 * config (e.g. after an app update adds a module) yields a complete, valid one.
 */
data class ViewConfig(
    val items: List<ModuleSetting>,
    val density: Density = Density.DEFAULT,
    /** Which framing the forecast module opens on; its toggle can still
     * switch away for the session. Whether the forecast shows at all is the
     * module's own visibility, like every other tile's. */
    val defaultForecastMode: ForecastMode = ForecastMode.DEFAULT,
    /** How the Daily framing draws each period. */
    val dailyStyle: DailyStyle = DailyStyle.DEFAULT,
    /** How many hours the Hourly framing shows. Always within [HourlyHours]'s
     * bounds — every path in clamps. */
    val hourlyHours: Int = HourlyHours.DEFAULT,
    /** How many days the Daily framing shows. Always within [DailyDays]'s
     * bounds — every path in clamps. */
    val dailyDays: Int = DailyDays.DEFAULT,
    /** How many days the sun module's table shows. Always within
     * [SunDays]'s bounds — every path in clamps. */
    val sunDays: Int = SunDays.DEFAULT,
    /** What forecast tiles show beside the temperature. An empty set is
     * legal: just the hour and the number. */
    val forecastElements: Set<ForecastElement> = ForecastElement.DEFAULT,
    /** Which clock the screen's times read in. */
    val timesIn: TimesIn = TimesIn.DEFAULT,
    /** Which time the line under the reading shows: observed, refreshed, or both. */
    val readingTime: ReadingTime = ReadingTime.DEFAULT,
    /** How a forecast tile arranges its zones. */
    val forecastTileLayout: ForecastTileLayout = ForecastTileLayout.DEFAULT,
    /** Where a safety-alert banner sits on the days there is one. */
    val alertBannerPosition: AlertBannerPosition = AlertBannerPosition.DEFAULT,
    /**
     * Whether a tap on a tile opens its detail sheet — the whole observation
     * behind a reading, every field of a forecast hour. On by default: the
     * detail is where the fields a tile has no room for live, and a glance
     * that cannot be opened is a glance that hides them. Off is for the user
     * who wants the screen inert.
     */
    val tapForDetails: Boolean = true,
) {
    val visible: List<ModuleSetting> get() = items.filter { it.visible }

    /** Whether a module is on the glance — the question the ViewModel asks
     * before working out data only that module needs. */
    fun shows(module: ModuleKey): Boolean = items.any { it.module == module && it.visible }

    fun toggle(module: ModuleKey): ViewConfig =
        copy(items = items.map { if (it.module == module) it.copy(visible = !it.visible) else it })

    fun setVisible(module: ModuleKey, visible: Boolean): ViewConfig =
        copy(items = items.map { if (it.module == module) it.copy(visible = visible) else it })

    fun relabel(module: ModuleKey, label: String?): ViewConfig =
        copy(items = items.map { if (it.module == module) it.copy(customLabel = label) else it })

    /**
     * Give a module a new footprint — what the corner drag, the Wider/Taller
     * accessibility actions and the customize screen's chips all do. Clamped
     * to the module's own minimum and the lattice, so no caller can request a
     * size the module cannot fill; the drag in particular asks for whatever
     * rectangle the finger draws and relies on this to say no.
     */
    fun resize(module: ModuleKey, size: ModuleSize): ViewConfig =
        copy(items = items.map { if (it.module == module) it.copy(size = size.clamp(module.minSize)) else it })

    /**
     * Let a module rest folded to one cell, or stop. Ignored for a module
     * that can already be a cell ([ModuleKey.canCollapse]): resizing it is
     * the honest way to make it small, and the customize screen never offers
     * the switch for one, so a true here could only come from stale data.
     */
    fun setCollapsible(module: ModuleKey, collapsible: Boolean): ViewConfig =
        copy(
            items =
                items.map {
                    if (it.module == module) it.copy(collapsible = collapsible && module.canCollapse) else it
                },
        )

    /**
     * Move a visible module so it lands at [toVisibleIndex] among the *visible*
     * modules — the drop half of the drag gesture, which only ever sees the
     * tiles actually on the grid. Hidden settings keep their relative order; an
     * unknown module or an out-of-range target clamps to a safe no-op rather
     * than corrupting the list.
     */
    fun moveVisible(module: ModuleKey, toVisibleIndex: Int): ViewConfig {
        val visibleModules = visible.map { it.module }
        val from = visibleModules.indexOf(module)
        if (from == -1 || visibleModules.size < 2) return this
        val target = toVisibleIndex.coerceIn(0, visibleModules.lastIndex)
        if (target == from) return this
        val moving = items.first { it.module == module }
        val without = items.filterNot { it.module == module }
        val remainingVisible = without.filter { it.visible }
        // Insert before the setting that currently holds the target slot; past
        // the last slot means "after the final visible setting".
        val insertAt =
            if (target < remainingVisible.size) {
                without.indexOf(remainingVisible[target])
            } else {
                without.indexOfLast { it.visible } + 1
            }
        val next = without.toMutableList()
        next.add(insertAt, moving)
        return copy(items = next)
    }

    /**
     * The same options with exactly one module on the grid — what a home
     * screen widget is. Every other module is hidden, not removed, so the
     * labels the user gave them survive a change of mind in the widget's
     * configure screen. An unknown module (none are, today) leaves the config
     * untouched rather than blanking it.
     */
    fun showingOnly(module: ModuleKey): ViewConfig {
        if (items.none { it.module == module }) return this
        // Never folded: a widget has no tap to open it with, so a collapsed
        // tile there would be a name with no way to the weather behind it.
        return copy(items = items.map { it.copy(visible = it.module == module, collapsible = false) })
    }

    fun setDensity(density: Density): ViewConfig = copy(density = density)

    fun setDefaultForecastMode(mode: ForecastMode): ViewConfig = copy(defaultForecastMode = mode)

    fun setDailyStyle(style: DailyStyle): ViewConfig = copy(dailyStyle = style)

    fun setHourlyHours(hours: Int): ViewConfig = copy(hourlyHours = HourlyHours.clamp(hours))

    fun setDailyDays(days: Int): ViewConfig = copy(dailyDays = DailyDays.clamp(days))

    fun setSunDays(days: Int): ViewConfig = copy(sunDays = SunDays.clamp(days))

    fun setTimesIn(timesIn: TimesIn): ViewConfig = copy(timesIn = timesIn)

    fun setReadingTime(readingTime: ReadingTime): ViewConfig = copy(readingTime = readingTime)

    fun setForecastTileLayout(layout: ForecastTileLayout): ViewConfig = copy(forecastTileLayout = layout)

    fun toggleForecastElement(element: ForecastElement): ViewConfig =
        copy(
            forecastElements =
                if (element in forecastElements) forecastElements - element else forecastElements + element,
        )

    fun setAlertBannerPosition(position: AlertBannerPosition): ViewConfig =
        copy(alertBannerPosition = position)

    fun setTapForDetails(enabled: Boolean): ViewConfig = copy(tapForDetails = enabled)

    /**
     * One press of the customize screen's ↑: [module] moves one place earlier
     * on the glance. See [step].
     */
    fun stepUp(module: ModuleKey): ViewConfig = step(module, -1)

    /** One press of ↓: [module] moves one place later on the glance. */
    fun stepDown(module: ModuleKey): ViewConfig = step(module, +1)

    /**
     * Move [module] one place along the glance, the same way the arrange drag
     * does. A shown module steps past the next *shown* module: stepping past
     * a hidden one changed nothing on the glance, so the arrows looked dead.
     * A full-width module crosses the whole row it meets (wholeRowTarget),
     * because stepping into a row only splits it. A folded module counts at
     * the one cell it rests at. A hidden module has no tile to move; it
     * steps one place in the list, which is where it appears once shown.
     * Returns this unchanged at either end, which is how the screen knows to
     * disable an arrow.
     */
    private fun step(
        module: ModuleKey,
        direction: Int,
    ): ViewConfig {
        val index = items.indexOfFirst { it.module == module }
        if (index == -1) return this
        if (!items[index].visible) return swap(index, index + direction)
        val shown = visible
        val from = shown.indexOfFirst { it.module == module }
        val to = from + direction
        if (to !in shown.indices) return this
        val target = wholeRowTarget(shown, from, to) { if (it.collapsible) ModuleSize.CELL else it.size }
        return moveVisible(module, target)
    }

    private fun swap(a: Int, b: Int): ViewConfig {
        if (a !in items.indices || b !in items.indices) return this
        val next = items.toMutableList()
        next[a] = items[b]
        next[b] = items[a]
        return copy(items = next)
    }

    companion object {
        /** The calm default: the place's name, then temperature as the hero,
         * conditions beneath it, the forecast under that, everything else is available but
         * hidden. Mirrors the zero-setup glance the app ships with. */
        val DEFAULT =
            ViewConfig(
                ModuleKey.catalog.map { module ->
                    ModuleSetting(
                        module = module,
                        // The place, temperature, conditions and the forecast
                        // are the shipped glance; everything else is available but
                        // something you go and turn on.
                        visible =
                            module == ModuleKey.Location ||
                                module == ModuleKey.Reading(WeatherField.TEMPERATURE) ||
                                module == ModuleKey.Reading(WeatherField.CONDITIONS) ||
                                module == ModuleKey.Forecast,
                    )
                },
            )

        /**
         * Complete a possibly-partial, possibly-stale list of settings into a
         * valid config: keep recognised settings in their stored order, drop
         * duplicates, then add any module the list is missing (a newly-added
         * data point, or one that did not exist in an older build) as hidden.
         * A module that names a partner ([placedAfter]) goes directly after
         * it, wherever the user has put it; the rest go last, in catalog
         * order. Either way the stored settings keep their order and nothing
         * on the glance moves: what is added is hidden.
         */
        fun normalized(
            settings: List<ModuleSetting>,
            density: Density = Density.DEFAULT,
            defaultForecastMode: ForecastMode = ForecastMode.DEFAULT,
            dailyStyle: DailyStyle = DailyStyle.DEFAULT,
            alertBannerPosition: AlertBannerPosition = AlertBannerPosition.DEFAULT,
            tapForDetails: Boolean = true,
            hourlyHours: Int = HourlyHours.DEFAULT,
            forecastElements: Set<ForecastElement> = ForecastElement.DEFAULT,
            timesIn: TimesIn = TimesIn.DEFAULT,
            forecastTileLayout: ForecastTileLayout = ForecastTileLayout.DEFAULT,
            dailyDays: Int = DailyDays.DEFAULT,
            sunDays: Int = SunDays.DEFAULT,
            readingTime: ReadingTime = ReadingTime.DEFAULT,
        ): ViewConfig {
            val seen = LinkedHashMap<ModuleKey, ModuleSetting>()
            settings.forEach { setting -> seen.getOrPut(setting.module) { setting } }
            val items = seen.values.toMutableList()
            ModuleKey.catalog.forEach { module ->
                if (module in seen) return@forEach
                val partner = module.placedAfter
                val after = if (partner == null) -1 else items.indexOfFirst { it.module == partner }
                items.add(if (after == -1) items.size else after + 1, ModuleSetting(module, visible = false))
            }
            return ViewConfig(
                items,
                density,
                defaultForecastMode,
                dailyStyle,
                alertBannerPosition = alertBannerPosition,
                tapForDetails = tapForDetails,
                hourlyHours = HourlyHours.clamp(hourlyHours),
                forecastElements = forecastElements,
                timesIn = timesIn,
                forecastTileLayout = forecastTileLayout,
                dailyDays = DailyDays.clamp(dailyDays),
                sunDays = SunDays.clamp(sunDays),
                readingTime = readingTime,
            )
        }
    }
}
