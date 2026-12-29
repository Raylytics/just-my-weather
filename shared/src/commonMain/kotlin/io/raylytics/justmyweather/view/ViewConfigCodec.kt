package io.raylytics.justmyweather.view

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder

/**
 * Pure JSON (de)serialisation for [ViewConfig], split out from the DataStore
 * repository so it tests on the JVM with no Android. Modules persist by their
 * string [ModuleKey.key], never an ordinal, so reordering or removing one in
 * code cannot corrupt a saved config. Unknown keys (a module deleted from the
 * catalog) are dropped on read; missing keys (a module added) are filled in as
 * hidden by [ViewConfig.normalized]. An entry that cannot be read at all is
 * skipped the same way ([ReadableSettings]), so one bad entry costs that
 * module its place and not the whole layout.
 */
object ViewConfigCodec {
    @Serializable
    private data class StoredSetting(
        val key: String,
        val visible: Boolean,
        val label: String? = null,
        // LEGACY, read-only: the width token from when a module had one of
        // three widths and no height. Folded into columns/rows on read (see
        // [legacySize]) and never written again.
        val span: String? = null,
        // Defaulted null so a config written before modules had sizes decodes;
        // either missing resolves to the module's own default. An out-of-range
        // value is clamped, not rejected: config is user data.
        val columns: Int? = null,
        val rows: Int? = null,
        // Defaulted off: a config written before modules could fold rests
        // every tile open, which is what it always showed.
        val collapsible: Boolean = false,
    )

    /**
     * The entries of "items", read one at a time: an entry that will not
     * decode (no "key", no "visible", a size that is not a number, not an
     * object) is skipped and its neighbours kept. Read as a plain list, one
     * such entry failed the whole config, and the layout came back as the
     * default. `key` and `visible` stay without defaults on purpose: a
     * default is not written, so giving them one would change the stored
     * bytes. Writing is the plain list, unchanged.
     */
    private object ReadableSettings : KSerializer<List<StoredSetting>> {
        private val plain = ListSerializer(StoredSetting.serializer())

        override val descriptor = plain.descriptor

        override fun serialize(
            encoder: Encoder,
            value: List<StoredSetting>,
        ) = plain.serialize(encoder, value)

        override fun deserialize(decoder: Decoder): List<StoredSetting> {
            val input = decoder as? JsonDecoder ?: return plain.deserialize(decoder)
            // Not a list at all: no entries, which reads as no config.
            val entries = input.decodeJsonElement() as? JsonArray ?: return emptyList()
            return entries.mapNotNull { entry ->
                runCatching { input.json.decodeFromJsonElement(StoredSetting.serializer(), entry) }.getOrNull()
            }
        }
    }

    @Serializable
    private data class StoredConfig(
        // Defaulted so a config written before density existed (and any future
        // build that omits it) decodes at the shipped middle rather than failing.
        val density: String = Density.DEFAULT.key,
        // Same defaulting story: configs written before an option existed
        // decode to that option's shipped default.
        //
        // `mode` and `showForecast` are LEGACY keys, kept read-only for
        // migration. `mode` held a screen-wide NOW/HOURLY/DAILY, where "now"
        // meant no forecast at all; `showForecast` was the switch that
        // replaced that third state. Whether the forecast shows is now the
        // forecast MODULE's visibility, like every other tile's, so both are
        // folded on read into that module's entry (see [withLegacyForecast])
        // and never written again. `forecastMode` — which framing it opens
        // on — is still a real option and is still written.
        val mode: String? = null,
        val showForecast: Boolean? = null,
        val forecastMode: String? = null,
        val dailyStyle: String = DailyStyle.DEFAULT.key,
        // Defaulted like every field here, so a config written before the
        // safety banner existed still decodes.
        val alertBannerPosition: String = AlertBannerPosition.DEFAULT.key,
        // Defaulted ON, so a config written before the detail sheet existed
        // opens it: the default is the shipped behaviour, not the opt-out.
        val tapForDetails: Boolean = true,
        // Defaulted to the day the app always showed; clamped on read.
        val hourlyHours: Int = HourlyHours.DEFAULT,
        // Null (absent) means the default set; an empty list is the user's
        // own choice of nothing and is kept. Unknown keys are dropped.
        val forecastElements: List<String>? = null,
        // Defaulted to the phone's clock, which is what the screen showed
        // before the place's zone was known at all.
        val timesIn: String = TimesIn.DEFAULT.key,
        val forecastTileLayout: String = ForecastTileLayout.DEFAULT.key,
        // Defaulted to the week the app always showed; clamped on read.
        val dailyDays: Int = DailyDays.DEFAULT,
        // Defaulted to the two days the sun table always showed; clamped on read.
        val sunDays: Int = SunDays.DEFAULT,
        // LEGACY, read-only: sun times used to be a screen-wide switch rather
        // than a module with a place on the grid. It is folded on read into
        // the "sun" module's visibility and never written again, so someone
        // who had it on still sees it — as a tile they can now move and
        // resize. Defaulted false: an opt-in that switches itself on during an
        // app update is not opt-in.
        val showSunTimes: Boolean = false,
        // Defaulted to Refreshed: a config written before the choice existed
        // gets the default, the same as a fresh install.
        val readingTime: String = ReadingTime.DEFAULT.key,
        @Serializable(with = ReadableSettings::class)
        val items: List<StoredSetting> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(config: ViewConfig): String =
        json.encodeToString(
            StoredConfig(
                density = config.density.key,
                forecastMode = config.defaultForecastMode.key,
                dailyStyle = config.dailyStyle.key,
                alertBannerPosition = config.alertBannerPosition.key,
                tapForDetails = config.tapForDetails,
                hourlyHours = config.hourlyHours,
                forecastElements = config.forecastElements.map { it.key },
                timesIn = config.timesIn.key,
                forecastTileLayout = config.forecastTileLayout.key,
                dailyDays = config.dailyDays,
                sunDays = config.sunDays,
                readingTime = config.readingTime.key,
                items =
                    config.items.map {
                        StoredSetting(
                            key = it.module.key,
                            visible = it.visible,
                            label = it.customLabel,
                            columns = it.size.columns,
                            rows = it.size.rows,
                            collapsible = it.collapsible,
                        )
                    },
            ),
        )

    /** Decode stored JSON, or the [ViewConfig.DEFAULT] on absent/corrupt data —
     * a broken preference must never crash the home view. */
    fun decode(raw: String?): ViewConfig = decodeOrNull(raw) ?: ViewConfig.DEFAULT

    /**
     * As [decode], but null wherever decode falls back to the default:
     * nothing stored, JSON of neither shape, or no module this build knows.
     * For a copy of a layout kept apart from the live one (a saved profile),
     * where the default would pass for something the user saved.
     */
    fun decodeOrNull(raw: String?): ViewConfig? {
        if (raw.isNullOrBlank()) return null
        // Current shape: an object with density + mode + daily options + items.
        runCatching { json.decodeFromString<StoredConfig>(raw) }.getOrNull()?.let {
            return build(it)
        }
        // Legacy shape: a bare array of settings, written before density existed.
        runCatching { json.decodeFromString(ReadableSettings, raw) }.getOrNull()?.let {
            return build(StoredConfig(items = it))
        }
        return null
    }

    // Named property reads only — positional destructuring would silently
    // rebind keys if StoredConfig's field order ever changes, and the codec's
    // fall-back-to-default resilience would mask the corruption.
    private fun build(stored: StoredConfig): ViewConfig? {
        val settings =
            stored.items.mapNotNull { s ->
                ModuleKey.byKey(s.key)?.let { module ->
                    // Like the size, the fold is clamped to what the module
                    // can do: a stored flag on a module that can already be
                    // a cell reads as off rather than as a tap for nothing.
                    ModuleSetting(module, s.visible, s.label, s.size(module), s.collapsible && module.canCollapse)
                }
            }
        // No recognised settings means this wasn't really a config — an empty or
        // foreign JSON object (`{}`, `{"version":2}`) that `ignoreUnknownKeys`
        // happily accepts, or all-unknown module keys. normalize(emptyList) would
        // yield an all-hidden glance (hero "—", no rows), which is worse than the
        // documented contract; decode falls back to DEFAULT instead.
        if (settings.isEmpty()) return null
        val density = Density.byKey(stored.density) ?: Density.DEFAULT
        val bannerPosition = AlertBannerPosition.byKey(stored.alertBannerPosition) ?: AlertBannerPosition.DEFAULT
        val (showForecast, forecastMode) = stored.forecastChoice()
        return ViewConfig.normalized(
            // Fold the retired screen-wide switches into their modules, unless
            // this config already carries the module's own entry — a config
            // written by THIS build is the authority on its own layout, and a
            // leftover legacy key must not re-show a tile the user has since
            // hidden.
            settings.withLegacySunTimes(stored.showSunTimes).withLegacyForecast(showForecast).withLegacyLocation(),
            density,
            forecastMode,
            DailyStyle.byKey(stored.dailyStyle) ?: DailyStyle.DEFAULT,
            bannerPosition,
            stored.tapForDetails,
            stored.hourlyHours,
            stored.forecastElements?.mapNotNull(ForecastElement::byKey)?.toSet() ?: ForecastElement.DEFAULT,
            TimesIn.byKey(stored.timesIn) ?: TimesIn.DEFAULT,
            ForecastTileLayout.byKey(stored.forecastTileLayout) ?: ForecastTileLayout.DEFAULT,
            stored.dailyDays,
            stored.sunDays,
            ReadingTime.byKey(stored.readingTime) ?: ReadingTime.DEFAULT,
        )
    }

    /**
     * The stored footprint, in order of authority: explicit columns/rows from
     * this build; else the legacy width token; else the module's default.
     * Whatever the source, the result is clamped to the module's minimum and
     * the lattice, so a size this build cannot draw never reaches the grid.
     */
    private fun StoredSetting.size(module: ModuleKey): ModuleSize {
        val default = module.defaultSize
        val stored =
            when {
                columns != null || rows != null -> ModuleSize(columns ?: default.columns, rows ?: default.rows)
                // Clamped to the floor those configs were always drawn at, so
                // a layout the user never touched since does not change shape
                // when a module's minimum later drops.
                span != null -> legacySize(span, module).clamp(module.legacyMinSize)
                else -> default
            }
        return stored.clamp(module.minSize)
    }

    /**
     * The minimum a module had while configs still stored a width token.
     * Conditions stopped at two cells then (it reaches one cell now), and
     * every legacy config with it narrowed has been drawn at 2×1 since.
     * Vs. yesterday came after the tokens, so only Conditions differs.
     */
    private val ModuleKey.legacyMinSize: ModuleSize
        get() = if (field == WeatherField.CONDITIONS) ModuleSize(2, 1) else minSize

    /**
     * A width-only config's footprint. Widths carry over as columns. Rows did
     * not exist — a row was as tall as its content — so a module at (or above)
     * its default width keeps the default's height, which is the height that
     * content needed (the hero temperature and the sun table are the two-row
     * cases), and anything narrower was a one-liner and stays one row. An
     * unknown token (a size some other build knew) falls back to the default.
     */
    private fun legacySize(span: String, module: ModuleKey): ModuleSize {
        val default = module.defaultSize
        val columns = LEGACY_SPAN_COLUMNS[span] ?: return default
        return ModuleSize(columns, rows = if (columns >= default.columns) default.rows else 1)
    }

    private val LEGACY_SPAN_COLUMNS = mapOf("quarter" to 1, "half" to 2, "full" to 4)

    private fun List<ModuleSetting>.withLegacySunTimes(showSunTimes: Boolean): List<ModuleSetting> {
        if (!showSunTimes || any { it.module == ModuleKey.Sun }) return this
        return this + ModuleSetting(ModuleKey.Sun, visible = true)
    }

    /**
     * A config with no "forecast" entry predates the forecast being a module.
     * Its forecast was showing unless a legacy key said otherwise — the app
     * has always shown one out of the box — so the module is appended
     * visible, or hidden when [shown] says so. (normalize would append it
     * hidden, which is right for every OTHER newly-added module but would
     * silently switch off a forecast everyone had.)
     */
    private fun List<ModuleSetting>.withLegacyForecast(shown: Boolean?): List<ModuleSetting> {
        if (any { it.module == ModuleKey.Forecast }) return this
        return this + ModuleSetting(ModuleKey.Forecast, visible = shown ?: true)
    }

    /**
     * A config with no "location" entry predates the place's name being a
     * module. The name was always on screen then, above every tile, so it is
     * put first and shown. (normalize would add it last and hidden, and the
     * update would take the name off everyone's glance.) Nothing stored
     * changes: the user's own tiles keep their order beneath it.
     */
    private fun List<ModuleSetting>.withLegacyLocation(): List<ModuleSetting> {
        if (any { it.module == ModuleKey.Location }) return this
        return listOf(ModuleSetting(ModuleKey.Location, visible = true)) + this
    }

    /**
     * Resolve "was the forecast showing, and in which framing" from either
     * legacy shape. `showForecast` wins when present; otherwise the older
     * screen-wide `mode` is split — "now" meant the forecast was hidden, and
     * hourly/daily meant it was shown in that framing. Absent both, the
     * showing is unknown (null: the module entry, or the default, decides)
     * and the framing is the shipped one.
     */
    private fun StoredConfig.forecastChoice(): Pair<Boolean?, ForecastMode> {
        showForecast?.let { shown ->
            return shown to (forecastMode?.let(ForecastMode::byKey) ?: ForecastMode.DEFAULT)
        }
        return when (mode) {
            null -> null to (forecastMode?.let(ForecastMode::byKey) ?: ForecastMode.DEFAULT)
            "now" -> false to ForecastMode.DEFAULT
            else -> true to (ForecastMode.byKey(mode) ?: ForecastMode.DEFAULT)
        }
    }
}
