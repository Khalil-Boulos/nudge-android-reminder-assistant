package com.nudge.app.platform

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** The phone's own lock, which the app lock borrows. */
object ScreenLock {
    /** Without a PIN, pattern, password or fingerprint there is nothing to ask for. */
    fun isSetUp(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java).isDeviceSecure &&
            BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
}
