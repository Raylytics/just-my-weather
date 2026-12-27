package io.raylytics.justmyweather.data

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * What the settings store does with a file it cannot read at all (a damaged
 * disk, a restore that hands over something that is not a settings file):
 * the file is moved aside, to [setAside] beside it, and the app starts from
 * empty settings.
 *
 * Without this DataStore throws on every read of such a file, nothing
 * catches it, and the app cannot open until its data is cleared, which
 * loses the settings as well. Set aside, the file is still there for whoever
 * wants to see what went wrong. A second unreadable file replaces the first.
 *
 * Only a file DataStore calls corrupt comes here. A read that fails for
 * another reason (the disk, a permission) still throws and leaves the file
 * alone, so a passing fault cannot cost anyone their settings.
 *
 * It never fails itself: if the file cannot be moved, DataStore writes the
 * empty settings over it and the app still opens. Both platforms' stores
 * take this (decision 2026-12-27, just-my-weather-cf8u).
 */
fun setAsideUnreadable(
    fileSystem: FileSystem = FileSystem.SYSTEM,
    file: () -> Path,
): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler {
        val unreadable = file()
        try {
            fileSystem.atomicMove(unreadable, setAside(unreadable))
        } catch (_: IOException) {
            // Nowhere to keep it. The app opening matters more than the copy.
        }
        emptyPreferences()
    }

/**
 * Where an unreadable [file] is kept: beside it, under a name that does not
 * end in `.preferences_pb`, so nothing takes it for a store.
 */
fun setAside(file: Path): Path {
    val name = "${file.name}.unreadable"
    return file.parent?.let { it / name } ?: name.toPath()
}
