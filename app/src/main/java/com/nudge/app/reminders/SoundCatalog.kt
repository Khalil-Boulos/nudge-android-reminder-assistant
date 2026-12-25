package com.nudge.app.reminders

import android.content.ContentResolver
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import androidx.annotation.RawRes
import androidx.core.net.toUri
import com.nudge.app.R
import com.nudge.app.domain.model.SoundChoice

/** The sounds that ship with the app, plus how to turn any stored choice into something playable. */
enum class BundledSound(val key: String, val label: String, @param:RawRes val resource: Int) {
    NUDGE("nudge", "Nudge", R.raw.nudge),
    TAP("tap", "Tap", R.raw.tap),
    MARIMBA("marimba", "Marimba", R.raw.marimba),
    GLASS("glass", "Glass", R.raw.glass),
    CHIME("chime", "Chime", R.raw.chime),
    DAWN("dawn", "Dawn", R.raw.dawn),
    BEACON("beacon", "Beacon", R.raw.beacon),
    ;

    val choice: String get() = SoundChoice.BUNDLED_PREFIX + key

    companion object {
        fun of(choice: String): BundledSound? = entries.firstOrNull { it.choice == choice }
    }
}

object SoundCatalog {

    /** `null` means silence. */
    fun uri(context: Context, choice: String): Uri? {
        if (choice == SoundChoice.SILENT) return null
        BundledSound.of(choice)?.let { sound ->
            // By name, not by number: channels outlive app updates, resource numbers do not.
            return Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName)
                .appendPath("raw").appendPath(sound.key).build()
        }
        if (choice.startsWith("content://")) return choice.toUri()
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }

    fun label(context: Context, choice: String): String = when {
        choice == SoundChoice.SILENT -> "Silent"
        choice == SoundChoice.SYSTEM -> "Phone default"
        else -> BundledSound.of(choice)?.label ?: titleOf(context, choice)
    }

    private fun titleOf(context: Context, choice: String): String =
        runCatching { RingtoneManager.getRingtone(context, choice.toUri())?.getTitle(context) }.getOrNull() ?: "Custom sound"
}
