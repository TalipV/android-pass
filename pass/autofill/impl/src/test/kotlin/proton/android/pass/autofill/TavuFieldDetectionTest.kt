package proton.android.pass.autofill

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.entities.AutofillNode
import proton.android.pass.autofill.entities.InputTypeValue
import proton.android.pass.autofill.heuristics.ItemFieldMapper
import proton.android.pass.autofill.heuristics.NodeCluster
import proton.android.pass.autofill.heuristics.NodeClusterer
import proton.android.pass.autofill.heuristics.NodeExtractor
import proton.android.pass.common.api.None
import proton.android.pass.crypto.fakes.context.FakeEncryptionContext

/**
 * TAVU: forms of the TAVU autofill test page (talipv.github.io/autofill-test) that upstream filled
 * wrongly. Each field is described like a browser does: html attributes, autofill hints and keywords
 * (name, label, placeholder).
 */
class TavuFieldDetectionTest {

    @Test
    fun `fills an address with German field names`() {
        val fields = listOf(
            field(id = "vorname", label = "Vorname"),
            field(id = "nachname", label = "Nachname"),
            field(id = "strasse", label = "Straße und Hausnummer"),
            field(id = "plz", label = "PLZ"),
            field(id = "ort", label = "Ort"),
            field(id = "telefon", label = "Telefon")
        )
        assertThat(fill(IDENTITY_A, fields))
            .containsExactly("Anton", "Beispiel", "Musterweg 12", "12345", "Teststadt", "+4915112345678").inOrder()
    }

    @Test
    fun `fills a login with German field names`() {
        val fields = listOf(
            field(id = "benutzername", label = "Benutzername"),
            field(id = "kennwort", label = "Kennwort", password = true)
        )
        assertThat(fill(LOGIN, fields)).containsExactly("login1@example.com", "Test-Passwort-1!").inOrder()
    }

    @Test
    fun `does not take a password field for a city because of "ort"`() {
        val fields = listOf(
            field(id = "email", label = "E-Mail", type = "email"),
            field(id = "passwort", label = "Passwort", password = true)
        )
        assertThat(fill(LOGIN, fields)).containsExactly("login1@example.com", "Test-Passwort-1!").inOrder()
    }

    @Test
    fun `uses the most specific word of a field name, not the first one`() {
        val fields = listOf(
            field(id = "signupEmailFullName", name = "fullName", label = "Full Name"),
            field(id = "signupEmailZipcode", name = "zipcode", label = "Zip Code")
        )
        assertThat(fill(IDENTITY_A, fields)).containsExactly("Anton Beispiel", "12345").inOrder()
    }

    @Test
    fun `the email of a sign-up form with such names is still an email`() {
        val fields = listOf(
            field(id = "signupEmailUsername", name = "username", label = "Username"),
            field(id = "signupEmailPassword", name = "password", label = "Password", password = true),
            field(id = "signupEmailEmail", name = "email", label = "Email")
        )
        val cluster = cluster(fields)
        assertThat(cluster).isInstanceOf(NodeCluster.Login::class.java)
        assertThat(cluster.fields().map { it.type?.name }).doesNotContain("FullName")
    }

    @Test
    fun `fills the expiry date of a card into a cc-exp field`() {
        val fields = listOf(
            field(id = "ccname", autocomplete = "cc-name", label = "Karteninhaber"),
            field(id = "cardnumber", autocomplete = "cc-number", label = "Kartennummer"),
            field(id = "ccexp", autocomplete = "cc-exp", label = "Gültig bis (MM/JJ)", placeholder = "MM/YY"),
            field(id = "cvc", autocomplete = "cc-csc", label = "Prüfnummer")
        )
        assertThat(fill(CARD, fields)).containsExactly("Anton Beispiel", "4111111111111111", "12/30", "123").inOrder()
    }

    @Test
    fun `fills the expiry date when only the browser hint names it`() {
        val fields = listOf(
            field(id = "a", hints = listOf("creditCardNumber")),
            field(id = "b", hints = listOf("creditCardExpirationDate"))
        )
        assertThat(fill(CARD, fields)).containsExactly("4111111111111111", "12/30").inOrder()
    }

    @Test
    fun `splits the full name into first and last name`() {
        val fields = listOf(
            field(id = "firstName", autocomplete = "given-name", label = "Vorname"),
            field(id = "lastName", autocomplete = "family-name", label = "Nachname")
        )
        assertThat(fill(IDENTITY_B, fields)).containsExactly("Berta", "Probe").inOrder()
    }

    @Test
    fun `keeps a separate first and last name`() {
        val fields = listOf(
            field(id = "firstName", autocomplete = "given-name"),
            field(id = "lastName", autocomplete = "family-name")
        )
        assertThat(fill(IDENTITY_A, fields)).containsExactly("Anton", "Beispiel").inOrder()
    }

    @Test
    fun `splits street and house number`() {
        listOf(
            "Musterweg 12" to listOf("Musterweg", "12"),
            "Hauptstr. 5a" to listOf("Hauptstr.", "5a"),
            "Am Markt 3-5" to listOf("Am Markt", "3-5"),
            "Hardenbergstraße 52" to listOf("Hardenbergstraße", "52"),
            "12 Main Street" to listOf("Main Street", "12"),
            "Musterweg" to listOf("Musterweg", null)
        ).forEach { (address, expected) ->
            val fields = listOf(
                field(id = "firstName", name = "firstName", label = "Vorname"),
                field(id = "street", name = "street", label = "Straße"),
                field(id = "houseNumber", name = "houseNumber", label = "Hausnummer"),
                field(id = "zip", name = "zip", label = "PLZ")
            )
            assertThat(fill(IDENTITY_A.copy(address = address), fields))
                .containsExactly("Anton", expected[0], expected[1], "12345").inOrder()
        }
    }

    @Test
    fun `fills street and house number of an OBI-like form`() {
        val fields = listOf(
            field(id = "firstName-57900", name = "firstName", autocomplete = "given-name", label = "Vorname*"),
            field(id = "lastName-80624", name = "lastName", autocomplete = "family-name", label = "Nachname*"),
            field(id = "street-6354", name = "street", label = "Straße*"),
            field(id = "streetNo-80289", name = "streetNo", label = "Hausnummer*"),
            field(id = "zip-55737", name = "zip", label = "PLZ*"),
            field(id = "city-79643", name = "city", label = "Ort*")
        )
        assertThat(fill(IDENTITY_A, fields))
            .containsExactly("Anton", "Beispiel", "Musterweg", "12", "12345", "Teststadt").inOrder()
    }

    @Test
    fun `keeps street and house number together without a field for the number`() {
        val fields = listOf(
            field(id = "firstName", autocomplete = "given-name"),
            field(id = "street", label = "Straße und Hausnummer")
        )
        assertThat(fill(IDENTITY_A, fields)).containsExactly("Anton", "Musterweg 12").inOrder()
    }

    @Test
    fun `does not put the saved password into a field for a new password`() {
        val fields = listOf(
            field(id = "email", type = "email", autocomplete = "email", label = "E-Mail"),
            field(id = "password", autocomplete = "new-password", label = "Passwort", password = true)
        )
        assertThat(fill(LOGIN, fields)).containsExactly("login1@example.com", null).inOrder()
    }

    @Test
    fun `fills a new password into it once it was created for this form`() {
        val fields = listOf(
            field(id = "email", type = "email", autocomplete = "email"),
            field(id = "password", autocomplete = "new-password", password = true),
            field(id = "password2", autocomplete = "new-password", password = true)
        )
        val mappings = ItemFieldMapper.mapFields(FakeEncryptionContext, LOGIN, cluster(fields), tavuFillNewPasswords = true)
            .mappings
        assertThat(fields.map { field -> mappings.find { it.autofillFieldId == field.id }?.contents })
            .containsExactly("login1@example.com", "Test-Passwort-1!", "Test-Passwort-1!").inOrder()
    }

    @Test
    fun `marks fields for a new password`() {
        val fields = listOf(
            field(id = "email", type = "email", autocomplete = "email"),
            field(id = "password", autocomplete = "new-password", password = true)
        )
        assertThat(cluster(fields).fields().map { it.isNewPassword }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `still fills a field for the current password`() {
        val fields = listOf(
            field(id = "email", type = "email", autocomplete = "username"),
            field(id = "password", autocomplete = "current-password", password = true)
        )
        assertThat(fill(LOGIN, fields)).containsExactly("login1@example.com", "Test-Passwort-1!").inOrder()
    }

    private fun cluster(fields: List<AutofillNode>): NodeCluster {
        val focused = fields.mapIndexed { index, node -> node.copy(isFocused = index == 0) }
        val root = fields.first().copy(
            id = newAutofillFieldId(),
            className = null,
            children = focused,
            htmlAttributes = emptyList(),
            autofillHints = emptyList(),
            hintKeywordList = emptyList()
        )
        val clusters = NodeClusterer.cluster(NodeExtractor().extract(root).fields)
        return clusters.firstOrNull { it.isFocused() } ?: clusters.first()
    }

    /** @return the filled value of every field, null for an empty one. */
    private fun fill(item: AutofillItem, fields: List<AutofillNode>): List<String?> {
        val mappings = ItemFieldMapper.mapFields(FakeEncryptionContext, item, cluster(fields)).mappings
        return fields.map { field -> mappings.find { it.autofillFieldId == field.id }?.contents?.ifEmpty { null } }
    }

    @Suppress("LongParameterList")
    private fun field(
        id: String,
        name: String = id,
        label: String? = null,
        type: String = "text",
        autocomplete: String? = null,
        placeholder: String? = null,
        hints: List<String> = emptyList(),
        password: Boolean = false
    ) = AutofillNode(
        id = newAutofillFieldId(),
        className = "android.widget.EditText",
        isImportantForAutofill = true,
        text = null,
        isFocused = false,
        autofillValue = null,
        inputType = InputTypeValue(if (password) PASSWORD_INPUT_TYPE else TEXT_INPUT_TYPE),
        autofillHints = hints,
        htmlAttributes = listOfNotNull(
            "type" to if (password) "password" else type,
            "name" to name.lowercase(),
            "id" to id.lowercase(),
            autocomplete?.let { "autocomplete" to it }
        ),
        children = emptyList(),
        url = None,
        hintKeywordList = listOfNotNull(name, label, placeholder)
    )

    private companion object {
        const val TEXT_INPUT_TYPE = 0x00000001
        const val PASSWORD_INPUT_TYPE = 0x00000081

        val LOGIN = AutofillItem.Login(
            userId = "user",
            shareId = "share",
            itemId = "item",
            username = "login1@example.com",
            password = FakeEncryptionContext.encrypt("Test-Passwort-1!"),
            totp = null,
            shouldLinkPackageName = false
        )
        val IDENTITY_A = AutofillItem.Identity(
            userId = "user",
            shareId = "share",
            itemId = "item",
            fullName = "Anton Beispiel",
            firstName = "Anton",
            middleName = null,
            lastName = "Beispiel",
            address = "Musterweg 12",
            city = "Teststadt",
            postalCode = "12345",
            phoneNumber = "+4915112345678",
            organization = "Muster GmbH",
            country = "Deutschland"
        )
        val IDENTITY_B = IDENTITY_A.copy(
            fullName = "Berta Probe",
            firstName = null,
            lastName = null,
            address = null,
            city = null,
            postalCode = null,
            phoneNumber = null,
            organization = null,
            country = null
        )
        val CARD = AutofillItem.CreditCard(
            userId = "user",
            shareId = "share",
            itemId = "item",
            number = "4111111111111111",
            cardHolder = "Anton Beispiel",
            expiration = "2030-12",
            cvv = FakeEncryptionContext.encrypt("123")
        )
    }
}
