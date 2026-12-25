package com.nudge.app

import android.app.Application
import androidx.work.Configuration
import com.nudge.app.di.AppContainer
import com.nudge.app.reminders.LockedReminders

class NudgeApp : Application(), Configuration.Provider {

    val container: AppContainer by lazy { AppContainer(this) }

    /** WorkManager starts on demand, because it cannot run before the phone has been unlocked once. */
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        if (LockedReminders.isPhoneUnlocked(this)) container.start()
    }
}
