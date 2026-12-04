/*
 * Copyright (c) 2023-2026 Proton AG
 * This file is part of Proton AG and Proton Pass.
 *
 * Proton Pass is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Pass is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Pass.  If not, see <https://www.gnu.org/licenses/>.
 */

package proton.android.pass.autofill.heuristics

import android.view.View
import proton.android.pass.autofill.entities.FieldType
import proton.android.pass.autofill.heuristics.Language.English
import proton.android.pass.autofill.heuristics.Language.French
import proton.android.pass.autofill.heuristics.Language.German
import proton.android.pass.autofill.heuristics.Language.Spanish

private const val MOZILLA_BROWSER_PREFIX = "mozac"

internal data class FieldKeywords(
    val fieldType: FieldType,
    val allowedKeywords: Set<String>,
    val deniedKeywords: Set<String>,
    // TAVU: short words that only count as the whole value ("ort" is in "passwort" too)
    val exactKeywords: Set<String> = emptySet(),
    // TAVU: values that look like this type but are not, e.g. "Straße, Hausnr." for a house number
    val tavuRejects: (String) -> Boolean = { false }
)

/**
 * TAVU: as upstream, the first field type in list order that matches a value wins, with two
 * exceptions: a value that is exactly one of the short [FieldKeywords.exactKeywords] counts, and an
 * email match inside a longer name ("signupemailfullname", "signupemailzipcode") goes to the type whose
 * keyword ends later, unless the value offers a choice ("emailorphone").
 */
internal fun Set<FieldKeywords>.match(vararg fields: String): Pair<FieldType, String> {
    for (keywords in this) {
        val (fieldType, allowed, denied, exact) = keywords
        for (value in fields) {
            if (denied.any { value.contains(it) } || keywords.tavuRejects(value)) continue
            if (value in exact) return fieldType to value
            if (allowed.any { value.contains(it) }) {
                val later = if (fieldType == FieldType.Email) tavuLaterMatch(value) else null
                return (later ?: fieldType) to value
            }
        }
    }

    return FieldType.Unknown to ""
}

private val TAVU_CHOICE_WORDS = listOf("or", "oder", "ou", "o")

/** TAVU: the type whose keyword ends after the email keyword in [value], if the value is no choice. */
private fun Set<FieldKeywords>.tavuLaterMatch(value: String): FieldType? {
    val emailEnd = value.lastIndexOf("email").takeIf { it >= 0 }?.plus("email".length) ?: return null
    if (TAVU_CHOICE_WORDS.any { value.startsWith(it, emailEnd) }) return null
    return this
        .filter { it.fieldType != FieldType.Email }
        .filter { keywords -> !keywords.deniedKeywords.any { value.contains(it) } && !keywords.tavuRejects(value) }
        .mapNotNull { keywords ->
            keywords.allowedKeywords
                .filter { value.indexOf(it, emailEnd) >= 0 }
                .maxOfOrNull { value.lastIndexOf(it) + it.length }
                ?.let { end -> keywords.fieldType to end }
        }
        .maxByOrNull { it.second }
        ?.first
}

/** TAVU: one field for street and number ("Straße, Hausnr.", "street_house_number") is the street. */
private fun tavuIsStreetWithNumber(value: String): Boolean {
    val rest = ALLOWED_HOUSE_NUMBER_KEYWORDS.fold(value) { acc, keyword -> acc.replace(keyword, "") }
    return listOf("strasse", "straße", "street", "adress", "address", "calle", "rue").any { rest.contains(it) }
}

enum class Language {
    English,
    Spanish,
    French,
    German // TAVU
}

private val ALLOWED_ADDRESS_KEYWORDS = mapOf(
    English to setOf("address", "street", "home", "house"),
    Spanish to setOf("direccion", "calle", "casa"),
    French to setOf("adresse"),
    German to setOf("strasse", "straße", "anschrift") // TAVU
)
private val DENIED_ADDRESS_KEYWORDS = mapOf(
    English to setOf("line2"),
    Spanish to setOf("linea2"),
    French to setOf("ligne2")
)

private val DENIED_CITY_KEYWORDS = mapOf(
    English to setOf("street"),
    Spanish to setOf("calle"),
    French to setOf("rue"),
    German to setOf("strasse", "straße") // TAVU
)

private val ALLOWED_CITY_KEYWORDS = mapOf(
    English to setOf("city"),
    Spanish to setOf("ciudad"),
    French to setOf("ville"),
    German to setOf("stadt", "wohnort") // TAVU; "ort" alone: TAVU_EXACT_CITY_KEYWORDS
)

private val ALLOWED_COUNTRY_KEYWORDS = mapOf(
    English to setOf("country"),
    Spanish to setOf("pais"),
    French to setOf("pays")
)
private val ALLOWED_POSTAL_CODE_KEYWORDS = mapOf(
    English to setOf("postal", "zip", "zipcode", "postcode"),
    German to setOf("postleitzahl", "plz") // TAVU
)
private val ALLOWED_PHONE_KEYWORDS = mapOf(
    English to setOf("phone", "teleph", "mobile", "cellphone"),
    Spanish to setOf("telef", "movil", "celular"),
    German to setOf("handy", "mobilnummer", "rufnummer") // TAVU; "telefon" is covered by "telef"
)
private val ALLOWED_EMAIL_KEYWORDS = setOf("email")
private val ALLOWED_ORGANIZATION_KEYWORDS = mapOf(
    English to setOf("organi", "company", "business"),
    German to setOf("firma", "unternehmen") // TAVU
)
private val ALLOWED_FIRST_NAME_KEYWORDS = mapOf(
    English to setOf("firstname", "givenname"),
    German to setOf("vorname") // TAVU
)
private val ALLOWED_MIDDLE_NAME_KEYWORDS = mapOf(
    English to setOf("middlename", "additionalname")
)
private val ALLOWED_LAST_NAME_KEYWORDS = mapOf(
    English to setOf("lastname", "familyname"),
    German to setOf("nachname", "familienname", "zuname") // TAVU
)
// TAVU: a separate field for the house number (upstream knows only one street line)
private val ALLOWED_HOUSE_NUMBER_KEYWORDS = setOf(
    "housenumber", "houseno", "streetnumber", "streetno", "streetnr", "hausnummer", "hausnr"
)


// TAVU: one field for the whole name ("Vor- und Nachname") is a full name
private val TAVU_DENIED_PART_NAME_KEYWORDS = setOf("vorund", "vornameund", "undnachname")

// TAVU: words too short to look for inside other words
private val TAVU_EXACT_CITY_KEYWORDS = setOf("ort")
private val TAVU_EXACT_COUNTRY_KEYWORDS = setOf("land")

private val DEFAULT_DENIED_KEYWORDS = setOf(
    "composer",
    "message",
    MOZILLA_BROWSER_PREFIX
)

@Suppress("ForbiddenComment")
internal val DENIED_USERNAME_KEYWORDS = setOf(
    "connectionsroletag", // discord specific
    "toot_text" // Mastodon specific
)

internal val fieldKeywordsList = setOf(
    kw(
        fieldType = FieldType.Username,
        allowedKeywords = setOf(
            View.AUTOFILL_HINT_USERNAME,
            "username",
            "identifier",
            "accountname",
            "userid",
            "benutzername", // TAVU
            "nutzername", // TAVU
            "anmeldename" // TAVU
        ),
        deniedKeywords = DENIED_USERNAME_KEYWORDS
    ),
    kw(
        fieldType = FieldType.Email,
        allowedKeywords = ALLOWED_EMAIL_KEYWORDS
    ),
    kw(
        fieldType = FieldType.Password,
        allowedKeywords = setOf("password"),
        deniedKeywords = setOf("search", "buscar")
    ),
    kw(
        fieldType = FieldType.Totp,
        allowedKeywords = setOf("otp", "totp", "mfa", "2fa", "tfa")
    ),
    kw(
        fieldType = FieldType.CardNumber,
        allowedKeywords = setOf(
            "cardnumber",
            "cardnum",
            "ccnumber",
            "inputcard",
            "numerodetarjeta"
        )
    ),
    kw(
        fieldType = FieldType.CardCvv,
        allowedKeywords = setOf("cvc", "cvv", "securitycode")
    ),
    kw(
        fieldType = FieldType.FirstName,
        allowedKeywords = ALLOWED_FIRST_NAME_KEYWORDS.flattenedValues(),
        deniedKeywords = TAVU_DENIED_PART_NAME_KEYWORDS
    ),
    kw(
        fieldType = FieldType.MiddleName,
        allowedKeywords = ALLOWED_MIDDLE_NAME_KEYWORDS.flattenedValues()
    ),
    kw(
        fieldType = FieldType.LastName,
        allowedKeywords = ALLOWED_LAST_NAME_KEYWORDS.flattenedValues(),
        deniedKeywords = TAVU_DENIED_PART_NAME_KEYWORDS
    ),
    kw(
        fieldType = FieldType.FullName,
        allowedKeywords = setOf(
            "cardholder",
            "cardname",
            "holdername",
            "ccname",
            "namefull",
            "fullname",
            "vorundnachname", // TAVU
            "vornameundnachname", // TAVU
            "vollername", // TAVU
            "vollständigername" // TAVU
        )
    ),

    // Keywords for expiration are order-sensitive. First we want to test for MMYY.
    // If we don't find it, we test for MM, and for the year, YYYY is more specific than YY,
    // so it needs to be evaluated first.
    kw(
        fieldType = FieldType.CardExpirationMMYY,
        allowedKeywords = setOf("mmyy", "mmaa")
    ),
    kw(
        fieldType = FieldType.CardExpirationMM,
        allowedKeywords = setOf(
            "cardmonth",
            "expmonth",
            "expirationmonth",
            "expirationdatemonth",
            "mesmm"
        )
    ),
    kw(
        fieldType = FieldType.CardExpirationYYYY,
        allowedKeywords = setOf("4digityear", "yyyy")
    ),
    kw(
        fieldType = FieldType.CardExpirationYY,
        allowedKeywords = setOf(
            "cardyear",
            "expyear",
            "expirationyear",
            "expirationdateyear",
            "yy",
            "anoaa"
        )
    ),
    kw(
        fieldType = FieldType.City,
        allowedKeywords = ALLOWED_CITY_KEYWORDS.values.flatten().toSet(),
        deniedKeywords = ALLOWED_PHONE_KEYWORDS.flattenedValues() + DENIED_CITY_KEYWORDS.flattenedValues() +
            setOf("geburt", "stadtteil", "ortsteil"), // TAVU: birthplace, district
        exactKeywords = TAVU_EXACT_CITY_KEYWORDS
    ),
    kw(
        fieldType = FieldType.PostalCode,
        allowedKeywords = ALLOWED_POSTAL_CODE_KEYWORDS.flattenedValues(),
        // TAVU: one field for postal code and city ("PLZ / Ort") is left empty rather than half filled
        deniedKeywords = setOf("address", "direccion", "adresse", "plzort", "plzundort", "plzstadt", "zipcity")
    ),
    kw( // TAVU
        fieldType = FieldType.HouseNumber,
        allowedKeywords = ALLOWED_HOUSE_NUMBER_KEYWORDS,
        tavuRejects = ::tavuIsStreetWithNumber
    ),
    kw(
        fieldType = FieldType.Address,
        allowedKeywords = ALLOWED_ADDRESS_KEYWORDS.flattenedValues(),
        deniedKeywords = DENIED_ADDRESS_KEYWORDS.flattenedValues() +
            ALLOWED_EMAIL_KEYWORDS +
            ALLOWED_PHONE_KEYWORDS.flattenedValues() +
            ALLOWED_COUNTRY_KEYWORDS.flattenedValues() +
            setOf("button")
    ),
    kw(
        fieldType = FieldType.Phone,
        allowedKeywords = ALLOWED_PHONE_KEYWORDS.flattenedValues()
    ),
    kw(
        fieldType = FieldType.Country,
        allowedKeywords = ALLOWED_COUNTRY_KEYWORDS.flattenedValues(),
        exactKeywords = TAVU_EXACT_COUNTRY_KEYWORDS
    ),
    kw(
        fieldType = FieldType.Organization,
        allowedKeywords = ALLOWED_ORGANIZATION_KEYWORDS.flattenedValues()
    )
)

private fun Map<Language, Set<String>>.flattenedValues() = values.flatten().toSet()

private fun kw(
    fieldType: FieldType,
    allowedKeywords: Set<String>,
    deniedKeywords: Set<String> = emptySet(),
    exactKeywords: Set<String> = emptySet(),
    tavuRejects: (String) -> Boolean = { false }
) = FieldKeywords(fieldType, allowedKeywords, deniedKeywords + DEFAULT_DENIED_KEYWORDS, exactKeywords, tavuRejects)
