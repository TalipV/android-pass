package proton.android.pass.autofill

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import proton.android.pass.autofill.entities.AutofillFieldId
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.entities.AutofillNode
import proton.android.pass.autofill.entities.InputTypeValue
import proton.android.pass.autofill.heuristics.ItemFieldMapper
import proton.android.pass.autofill.heuristics.NodeClusterer
import proton.android.pass.autofill.heuristics.NodeExtractor
import proton.android.pass.autofill.heuristics.focused
import proton.android.pass.common.api.None
import proton.android.pass.crypto.fakes.context.FakeEncryptionContext

/** TAVU: the standard autocomplete values `address-level1` to `address-level4`. */
class TavuAddressLevelTest {

    private enum class Source { HtmlAttribute, Hint, Keyword }

    @Test
    fun `fills the city into address-level2`() = Source.entries.forEach { source ->
        val result = fill(source, "given-name", "family-name", "street-address", "postal-code", "address-level2")
        assertThat(result).containsExactly("Anton", "Beispiel", "Musterweg 12", "12345", "Teststadt").inOrder()
    }

    @Test
    fun `fills the city when it comes before the street`() = Source.entries.forEach { source ->
        assertThat(fill(source, "address-level2", "address-line1", "postal-code"))
            .containsExactly("Teststadt", "Musterweg 12", "12345").inOrder()
    }

    @Test
    fun `accepts shipping and billing addresses`() = Source.entries.forEach { source ->
        assertThat(fill(source, "shipping street-address", "shipping address-level2"))
            .containsExactly("Musterweg 12", "Teststadt").inOrder()
        assertThat(fill(source, "section-a billing address-level2", "section-a billing postal-code"))
            .containsExactly("Teststadt", "12345").inOrder()
    }

    @Test
    fun `leaves state and district empty`() = Source.entries.forEach { source ->
        listOf("address-level1", "address-level3", "address-level4").forEach { level ->
            assertThat(fill(source, level, "given-name", "street-address", "postal-code"))
                .containsExactly(null, "Anton", "Musterweg 12", "12345").inOrder()
        }
    }

    @Test
    fun `leaves a state field empty even if its name contains address`() {
        val state = node(listOf("name" to "address_state", "autocomplete" to "address-level1"))
        assertThat(fill(listOf(state, node(Source.HtmlAttribute, "street-address"), node(Source.HtmlAttribute, "given-name"))))
            .containsExactly(null, "Musterweg 12", "Anton").inOrder()
    }

    @Test
    fun `still fills a field that is only named city`() {
        val city = node(listOf("name" to "city"))
        assertThat(fill(listOf(city, node(Source.HtmlAttribute, "street-address"))))
            .containsExactly("Teststadt", "Musterweg 12").inOrder()
    }

    private fun fill(source: Source, vararg autocomplete: String) = fill(autocomplete.map { node(source, it) })

    /** @return the filled value of every field, null for an empty one. */
    private fun fill(fields: List<AutofillNode>): List<String?> {
        val focused = fields.map { it.copy(isFocused = true) }
        val root = fields.first().copy(
            id = newAutofillFieldId(),
            className = null,
            children = focused,
            htmlAttributes = emptyList(),
            autofillHints = emptyList(),
            hintKeywordList = emptyList()
        )
        val cluster = NodeClusterer.cluster(NodeExtractor().extract(root).fields).focused()
        val mappings = ItemFieldMapper.mapFields(FakeEncryptionContext, IDENTITY, cluster).mappings
        return fields.map { field -> mappings.find { it.autofillFieldId == field.id }?.contents }
    }

    private fun node(source: Source, value: String) = when (source) {
        Source.HtmlAttribute -> node(listOf("type" to "text", "autocomplete" to value))
        Source.Hint -> node(hints = listOf(value))
        Source.Keyword -> node(keywords = listOf("", value))
    }

    private fun node(
        html: List<Pair<String, String>> = emptyList(),
        hints: List<String> = emptyList(),
        keywords: List<String> = emptyList(),
        id: AutofillFieldId = newAutofillFieldId()
    ) = AutofillNode(
        id = id,
        className = "android.widget.EditText",
        isImportantForAutofill = true,
        text = null,
        isFocused = false,
        autofillValue = null,
        inputType = InputTypeValue(1),
        autofillHints = hints,
        htmlAttributes = html,
        children = emptyList(),
        url = None,
        hintKeywordList = keywords
    )

    private companion object {
        val IDENTITY = AutofillItem.Identity(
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
            phoneNumber = null,
            organization = null,
            country = null
        )
    }
}
