package proton.android.pass.autofill.tavu

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TavuSiteNameTest {

    @Test
    fun `title is the host without www`() {
        assertThat(TavuSiteName.title("https://www.kaufland.de", "Brave")).isEqualTo("kaufland.de")
        assertThat(TavuSiteName.title("https://accounts.example.com/signup", "Brave")).isEqualTo("accounts.example.com")
    }

    @Test
    fun `title of an app is its name`() {
        assertThat(TavuSiteName.title(null, "Kaufland")).isEqualTo("Kaufland")
    }

    @Test
    fun `alias prefix is the site name`() {
        assertThat(TavuSiteName.aliasPrefix("https://www.kaufland.de", "Brave")).isEqualTo("kaufland")
        assertThat(TavuSiteName.aliasPrefix("https://accounts.google.com", "Brave")).isEqualTo("google")
        assertThat(TavuSiteName.aliasPrefix("https://www.amazon.co.uk", "Brave")).isEqualTo("amazon")
        assertThat(TavuSiteName.aliasPrefix("https://localhost", "Brave")).isEqualTo("localhost")
    }

    @Test
    fun `alias prefix of an app is its name in allowed characters`() {
        assertThat(TavuSiteName.aliasPrefix(null, "Mein Konto!")).isEqualTo("mein-konto")
        assertThat(TavuSiteName.aliasPrefix(null, "Ärzte")).isEqualTo("rzte")
        assertThat(TavuSiteName.aliasPrefix(null, "!!!")).isEqualTo("alias")
    }
}
