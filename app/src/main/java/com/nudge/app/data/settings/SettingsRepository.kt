package com.nudge.app.data.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import com.nudge.app.domain.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

class SettingsRepository(private val store: DataStore<Settings>) {

    val settings: Flow<Settings> = store.data

    suspend fun current(): Settings = store.data.first()

    suspend fun update(change: (Settings) -> Settings) {
        store.updateData(change)
    }

    companion object {
        fun create(context: Context, scope: CoroutineScope) = SettingsRepository(
            DataStoreFactory.create(
                serializer = SettingsSerializer,
                // A damaged file must not lock the user out of their reminders.
                corruptionHandler = ReplaceFileCorruptionHandler { Settings() },
                scope = scope,
                produceFile = { context.dataStoreFile("settings.json") },
            ),
        )
    }
}

object SettingsSerializer : Serializer<Settings> {

    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    override val defaultValue = Settings()

    override suspend fun readFrom(input: InputStream): Settings = try {
        json.decodeFromString(Settings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Settings could not be read", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Settings contain an invalid value", e)
    } catch (e: java.time.DateTimeException) {
        throw CorruptionException("Settings contain an invalid date or time", e)
    }

    override suspend fun writeTo(t: Settings, output: OutputStream) {
        output.write(json.encodeToString(Settings.serializer(), t).encodeToByteArray())
    }
}
