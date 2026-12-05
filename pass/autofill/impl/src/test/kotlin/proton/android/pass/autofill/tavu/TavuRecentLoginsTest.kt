package proton.android.pass.autofill.tavu

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TavuRecentLoginsTest {

    @Test
    fun `a login saved for a site is found for the same site and password`() {
        TavuRecentLogins.remember("https://account.rewe.de/register", "com.brave.browser", "Secret-1")

        assertThat(TavuRecentLogins.contains("https://account.rewe.de/login", "com.brave.browser", "Secret-1")).isTrue()
    }

    @Test
    fun `another password or another site is not found`() {
        TavuRecentLogins.remember("https://shop.example.com", "com.brave.browser", "Secret-2")

        assertThat(TavuRecentLogins.contains("https://shop.example.com", "com.brave.browser", "Other")).isFalse()
        assertThat(TavuRecentLogins.contains("https://other.example.org", "com.brave.browser", "Secret-2")).isFalse()
    }

    @Test
    fun `apps without a url are matched by package`() {
        TavuRecentLogins.remember(null, "de.example.app", "Secret-3")

        assertThat(TavuRecentLogins.contains(null, "de.example.app", "Secret-3")).isTrue()
        assertThat(TavuRecentLogins.contains(null, "de.other.app", "Secret-3")).isFalse()
    }

    @Test
    fun `an empty password is never found`() {
        TavuRecentLogins.remember(null, "de.example.app", "")

        assertThat(TavuRecentLogins.contains(null, "de.example.app", "")).isFalse()
    }
}
