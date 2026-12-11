package com.vincelayte.kidshield.data

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Parent PIN (FR-21, FR-22): 4–6 digits, stored as a salted PBKDF2-HMAC-SHA256 hash in
 * app-private preferences. 5 wrong tries → 5-minute lockout that survives reboots and
 * clock changes.
 */
object PinManager {
    const val MAX_FAILURES = 5
    private const val LOCKOUT_MS = 5 * 60_000L
    private const val ITERATIONS = 60_000

    sealed interface Result {
        data object Ok : Result
        data class Wrong(val triesLeft: Int) : Result
        data class Locked(val secondsLeft: Long) : Result
    }

    fun hasPin() = Prefs.pinHash.isNotEmpty()

    fun isValidFormat(pin: String) = pin.length in 4..6 && pin.all { it in '0'..'9' }

    fun setPin(pin: String) {
        require(isValidFormat(pin))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Prefs.pinSalt = b64(salt)
        Prefs.pinIterations = ITERATIONS
        Prefs.pinHash = b64(hash(pin, salt, ITERATIONS))
        Prefs.pinFailures = 0
    }

    fun lockedSeconds(context: Context): Long {
        if (Prefs.lockUntilElapsed <= 0) return 0
        val boot = Device.bootCount(context)
        if (Prefs.lockBoot != boot) {
            // Rebooted during a lockout: start the full lockout again instead of dropping it.
            Prefs.lockBoot = boot
            Prefs.lockUntilElapsed = Device.elapsed() + LOCKOUT_MS
        }
        val left = Prefs.lockUntilElapsed - Device.elapsed()
        if (left <= 0) {
            Prefs.lockUntilElapsed = 0
            Prefs.pinFailures = 0
            return 0
        }
        return (left + 999) / 1000
    }

    fun verify(context: Context, pin: String): Result {
        lockedSeconds(context).let { if (it > 0) return Result.Locked(it) }
        val salt = Base64.decode(Prefs.pinSalt, Base64.NO_WRAP)
        val expected = Base64.decode(Prefs.pinHash, Base64.NO_WRAP)
        val ok = isValidFormat(pin) && MessageDigest.isEqual(expected, hash(pin, salt, Prefs.pinIterations))
        if (ok) {
            Prefs.pinFailures = 0
            return Result.Ok
        }
        val failures = Prefs.pinFailures + 1
        Prefs.pinFailures = failures
        if (failures >= MAX_FAILURES) {
            Prefs.lockBoot = Device.bootCount(context)
            Prefs.lockUntilElapsed = Device.elapsed() + LOCKOUT_MS
            return Result.Locked(LOCKOUT_MS / 1000)
        }
        return Result.Wrong(MAX_FAILURES - failures)
    }

    private fun hash(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}
