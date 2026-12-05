package proton.android.pass.autofill.tavu

import proton.android.pass.data.api.url.UrlSanitizer
import java.security.MessageDigest

/**
 * TAVU: logins that "New PW" / "PW with options" have just saved. When the page is sent, Android asks
 * whether to save the login; without this, saving it created it a second time. Kept in memory only, with
 * a hash instead of the password.
 */
internal object TavuRecentLogins {

    private const val KEEP_NANOS = 60L * 60L * 1_000_000_000L

    private data class Entry(val site: String, val passwordHash: String, val createdAt: Long)

    private val entries = mutableListOf<Entry>()

    @Synchronized
    fun remember(url: String?, packageName: String, password: String) {
        if (password.isEmpty()) return
        dropOld()
        entries += Entry(site(url, packageName), hash(password), System.nanoTime())
    }

    @Synchronized
    fun contains(url: String?, packageName: String, password: String): Boolean {
        if (password.isEmpty()) return false
        dropOld()
        val site = site(url, packageName)
        val passwordHash = hash(password)
        return entries.any { it.site == site && it.passwordHash == passwordHash }
    }

    private fun dropOld() {
        val now = System.nanoTime()
        entries.removeAll { now - it.createdAt > KEEP_NANOS }
    }

    private fun site(url: String?, packageName: String): String =
        url?.let { UrlSanitizer.getDomain(it).getOrNull() }
            ?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: packageName

    private fun hash(password: String): String =
        MessageDigest.getInstance("SHA-256").digest(password.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
