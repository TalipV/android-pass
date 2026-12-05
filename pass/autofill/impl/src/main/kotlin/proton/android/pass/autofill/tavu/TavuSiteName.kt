package proton.android.pass.autofill.tavu

import proton.android.pass.data.api.url.UrlSanitizer

/**
 * TAVU: names for items that "Hide my email" and "Create new password" create without a form.
 */
internal object TavuSiteName {

    private const val MAX_PREFIX_LENGTH = 40
    private const val FALLBACK_PREFIX = "alias"

    // second-level labels that are part of the public suffix, e.g. "co" in "amazon.co.uk"
    private val SECOND_LEVEL_SUFFIXES = setOf("co", "com", "org", "net", "gov", "ac", "edu", "or", "ne", "gv")

    /** "kaufland.de" for https://www.kaufland.de/..., the app name for apps. */
    fun title(url: String?, appName: String): String =
        url?.let(::host)?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: appName

    /** "kaufland" for kaufland.de, "amazon" for amazon.co.uk, the app name for apps. */
    fun aliasPrefix(url: String?, appName: String): String {
        val name = url?.let(::host)?.let(::siteLabel) ?: appName
        return name.lowercase()
            .replace(' ', '-')
            .filter { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' || it == '.' }
            .trim('.', '-', '_')
            .take(MAX_PREFIX_LENGTH)
            .trim('.', '-', '_')
            .ifEmpty { FALLBACK_PREFIX }
    }

    private fun host(url: String): String? = UrlSanitizer.getDomain(url).getOrNull()?.takeIf { it.isNotBlank() }

    private fun siteLabel(host: String): String {
        val labels = host.lowercase().removePrefix("www.").split('.').filter { it.isNotEmpty() }
        return when {
            labels.size >= 3 && labels[labels.size - 2] in SECOND_LEVEL_SUFFIXES -> labels[labels.size - 3]
            labels.size >= 2 -> labels[labels.size - 2]
            else -> labels.firstOrNull().orEmpty()
        }
    }
}
