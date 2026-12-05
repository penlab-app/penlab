package dev.penlab.app.security

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal

/**
 * Host-native biometric / device-credential prompt (Android API 30+ platform API, zero extra
 * library dependencies). Uses `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` as required for folder locks.
 */
object HostBiometricPrompt {

  private const val ALLOWED_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or
      BiometricManager.Authenticators.DEVICE_CREDENTIAL

  /**
   * True if the device has a strong biometric or screen-lock credential enrolled. Any failure of the
   * system check (for example a missing USE_BIOMETRIC permission) counts as "no lock available", so
   * the caller explains instead of crashing, and nothing is ever locked or unlocked without a prompt.
   */
  fun isDeviceLockAvailable(context: Context): Boolean {
    val manager = context.getSystemService(BiometricManager::class.java) ?: return false
    return runCatching { manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS }
      .getOrDefault(false)
  }

  /**
   * Prompts the user with Android's system biometric / device PIN dialog.
   * Calls [onNoDeviceLock] if no device lock is set up (never silently unlocks).
   * Returns a [CancellationSignal] the caller may cancel if the activity finishes.
   */
  fun authenticate(
    activity: Activity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onCancel: () -> Unit,
    onNoDeviceLock: () -> Unit,
  ): CancellationSignal? {
    if (!isDeviceLockAvailable(activity)) {
      onNoDeviceLock()
      return null
    }
    val signal = CancellationSignal()
    val prompt = BiometricPrompt.Builder(activity)
      .setTitle(title)
      .setSubtitle(subtitle)
      .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
      .build()
    prompt.authenticate(
      signal,
      activity.mainExecutor,
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
          onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
          onCancel()
        }
      },
    )
    return signal
  }
}
