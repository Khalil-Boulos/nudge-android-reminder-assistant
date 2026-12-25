package com.nudge.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** The current moment and zone. Read fresh every time, because the user can travel or change the clock. */
interface AppClock {
    fun now(): Instant
    fun zone(): ZoneId

    fun today(): LocalDate = now().atZone(zone()).toLocalDate()
    fun local(): LocalDateTime = now().atZone(zone()).toLocalDateTime()

    object System : AppClock {
        /** No finer than what the database keeps. Otherwise a moment would no longer equal itself once it has been saved. */
        override fun now(): Instant = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        override fun zone(): ZoneId = ZoneId.systemDefault()
    }
}
