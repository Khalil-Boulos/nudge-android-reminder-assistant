package com.nudge.app.testing

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nudge.app.data.db.NudgeDatabase
import com.nudge.app.data.settings.SettingsRepository
import com.nudge.app.domain.AppClock
import com.nudge.app.domain.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** A clock the test moves by hand. */
class FakeClock(local: String, private var zone: ZoneId = ZoneId.of("Europe/Berlin")) : AppClock {
    private var instant: Instant = LocalDateTime.parse(local).atZone(zone).toInstant()

    override fun now(): Instant = instant
    override fun zone(): ZoneId = zone

    fun set(local: String) {
        instant = LocalDateTime.parse(local).atZone(zone).toInstant()
    }

    fun advance(duration: Duration) {
        instant = instant.plus(duration)
    }

    fun travelTo(zone: ZoneId) {
        this.zone = zone
    }

    fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()
}

class FakeSettingsStore(initial: Settings = Settings()) : DataStore<Settings> {
    override val data = MutableStateFlow(initial)
    override suspend fun updateData(transform: suspend (t: Settings) -> Settings): Settings {
        data.value = transform(data.value)
        return data.value
    }
}

fun fakeSettings(initial: Settings = Settings()) = SettingsRepository(FakeSettingsStore(initial))

/** The real database, in memory, including the seeded categories. */
fun testDatabase(): NudgeDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NudgeDatabase::class.java)
        .addCallback(NudgeDatabase.SeedCategories)
        .allowMainThreadQueries()
        .build()
