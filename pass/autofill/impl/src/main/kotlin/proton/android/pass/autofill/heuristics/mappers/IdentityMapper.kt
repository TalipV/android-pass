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

package proton.android.pass.autofill.heuristics.mappers

import me.proton.core.util.kotlin.takeIfNotBlank
import proton.android.pass.autofill.entities.AssistField
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.entities.AutofillMappings
import proton.android.pass.autofill.entities.DatasetMapping
import proton.android.pass.autofill.heuristics.NodeCluster
import proton.android.pass.log.api.PassLogger

object IdentityMapper {

    private const val TAG = "IdentityMapper"

    fun mapIdentityFields(autofillItem: AutofillItem.Identity, cluster: NodeCluster.Identity): AutofillMappings {
        val mappings = mutableListOf<DatasetMapping>()
        mappings.addMapping(cluster.fullName, autofillItem.fullName)
        // TAVU: without first and last name, both come from the full name if the form asks for both
        val splitName = autofillItem.fullName
            ?.takeIf {
                cluster.lastName != null && autofillItem.firstName.isNullOrBlank() && autofillItem.lastName.isNullOrBlank()
            }
            ?.let(::tavuSplitName)
        mappings.addMapping(
            cluster.firstName,
            splitName?.first ?: autofillItem.firstName?.takeIfNotBlank() ?: autofillItem.fullName
        )
        mappings.addMapping(cluster.middleName, autofillItem.middleName)
        mappings.addMapping(cluster.lastName, splitName?.second ?: autofillItem.lastName)
        // TAVU: a separate field for the house number gets it from the street line
        val street = cluster.houseNumber?.let { autofillItem.address?.let(::tavuSplitStreet) }
        mappings.addMapping(cluster.address, street?.first ?: autofillItem.address)
        mappings.addMapping(cluster.houseNumber, street?.second)
        mappings.addMapping(cluster.city, autofillItem.city)
        mappings.addMapping(cluster.postalCode, autofillItem.postalCode)
        mappings.addMapping(cluster.phoneNumber, autofillItem.phoneNumber)
        mappings.addMapping(cluster.organization, autofillItem.organization)
        mappings.addMapping(cluster.country, autofillItem.country)

        if (mappings.isEmpty()) {
            PassLogger.w(TAG, "No mappings found for autofill")
        }

        return AutofillMappings(mappings)
    }

    /** TAVU: "Musterweg 12" to ("Musterweg", "12"), "12 Main Street" to ("Main Street", "12"); null without a number. */
    internal fun tavuSplitStreet(address: String): Pair<String, String>? {
        val line = address.trim()
        if (PO_BOX.containsMatchIn(line)) return null
        // "12 Main Street, Apt 4": the number at the start is the house number
        if (line.first().isDigit()) {
            NUMBER_THEN_STREET.find(line)?.let { return it.groupValues[2].trim() to it.groupValues[1] }
            return null
        }
        STREET_THEN_NUMBER.find(line)?.let { return it.groupValues[1].trim() to it.groupValues[2] }
        return null
    }

    /** TAVU: "Ludwig van Beethoven" to ("Ludwig", "van Beethoven"); null for a single word. */
    internal fun tavuSplitName(fullName: String): Pair<String, String>? {
        val words = fullName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2) return null
        var lastStart = words.lastIndex
        while (lastStart > 1 && words[lastStart - 1] in NAME_PARTICLES) lastStart--
        return words.take(lastStart).joinToString(" ") to words.drop(lastStart).joinToString(" ")
    }

    private val NAME_PARTICLES = setOf(
        "van", "von", "der", "den", "de", "del", "della", "la", "le", "du", "da", "di", "dos", "das",
        "ten", "ter", "zu", "zum", "zur", "bin", "ibn", "al", "el"
    )
    private val PO_BOX = Regex("^(p\\.?\\s?o\\.?\\s?box|postfach)\\b", RegexOption.IGNORE_CASE)

    private const val NUMBER = "\\d+\\s?[a-zA-Z]?(?:\\s?[-/]\\s?\\d+\\s?[a-zA-Z]?)?"
    private val STREET_THEN_NUMBER = Regex("^(.*\\D)[\\s,]+($NUMBER)$")
    private val NUMBER_THEN_STREET = Regex("^($NUMBER)[\\s,]+(\\D.*)$")

    private fun MutableList<DatasetMapping>.addMapping(clusterField: AssistField?, autofillField: String?) {
        if (clusterField != null && autofillField != null) {
            add(
                DatasetMapping(
                    autofillFieldId = clusterField.id,
                    contents = autofillField,
                    displayValue = autofillField
                )
            )
        }
    }
}
