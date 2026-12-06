package proton.android.pass.composecomponents.impl.item

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TavuHighlightFullTest {

    @Test
    fun `keeps the whole title around the match`() {
        val res = "Proton Drive Custom: Signing".tavuHighlightFull("signing")
        val expected = buildAnnotatedString {
            append("Proton Drive Custom: ")
            withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                "Signing".forEach { append(it) }
            }
        }
        assertThat(res?.text).isEqualTo(expected.text)
        assertThat(res?.spanStyles?.map { it.start to it.end }).isEqualTo((21 until 28).map { it to it + 1 })
    }

    @Test
    fun `returns null without a match`() {
        assertThat("NotallyX: Signing".tavuHighlightFull("keystore")).isNull()
    }
}
