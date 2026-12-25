package com.nudge.app.platform

import android.content.Context
import android.text.format.DateFormat
import com.nudge.app.domain.format.Formats
import java.time.DayOfWeek

/** Formats that follow the phone's 12/24-hour setting and date order. */
fun deviceFormats(context: Context, weekStart: DayOfWeek = DayOfWeek.MONDAY) =
    Formats(is24Hour = DateFormat.is24HourFormat(context), dayFirst = isDayFirst(context), weekStart = weekStart)

/** Whether "3/4" means 3 April here. */
fun isDayFirst(context: Context): Boolean {
    val order = DateFormat.getDateFormatOrder(context)
    return order.indexOf('d') < order.indexOf('M')
}
