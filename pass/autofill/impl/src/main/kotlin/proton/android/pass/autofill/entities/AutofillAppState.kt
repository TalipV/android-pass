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

package proton.android.pass.autofill.entities

import proton.android.pass.autofill.entities.FieldType
import androidx.compose.runtime.Immutable
import proton.android.pass.autofill.api.suggestions.PackageNameUrlSuggestionAdapter
import proton.android.pass.autofill.extensions.isBrowser
import proton.android.pass.autofill.heuristics.NodeCluster
import proton.android.pass.common.api.None
import proton.android.pass.common.api.Option
import proton.android.pass.common.api.Some
import proton.android.pass.common.api.some
import proton.android.pass.data.api.url.UrlSanitizer
import proton.android.pass.domain.entity.PackageInfo
import proton.android.pass.features.selectitem.navigation.SelectItemState
import proton.android.pass.log.api.PassLogger
import java.net.URI

private const val TAG = "AutofillAppState"

@Immutable
internal data class AutofillAppState(
    internal val autofillData: AutofillData,
    private val packageNameUrlSuggestionAdapter: PackageNameUrlSuggestionAdapter,
    // TAVU: generated password for "Create new password", null otherwise
    internal val tavuNewPassword: String? = null,
    // TAVU: "Hide my email": the suffix the preview showed ("" if none), null otherwise
    internal val tavuNewAlias: String? = null,
    // TAVU: "PW with options": "Create login" with the generator dialog instead of saving right away
    internal val tavuPasswordOptions: Boolean = false
) {
    /**
     * TAVU: "Hide my email" or "Create new password" create their item without a form; both start on
     * the quick-create screen, which "PW with options" also passes through.
     */
    internal val tavuQuickCreate: Boolean
        get() = tavuNewPassword != null || tavuNewAlias != null

    /** TAVU: what the user typed into the email or username field of the page. */
    internal val tavuTypedLogin: String?
        get() = autofillData.assistInfo.cluster.fields()
            .filter { it.type == FieldType.Email || it.type == FieldType.Username }
            .firstNotNullOfOrNull { field ->
                // browsers put the input into the autofill value, apps into the text; upstream stores a
                // missing text as "null"
                listOf(field.value?.takeIf { it.isText }?.textValue?.toString(), field.text)
                    .firstNotNullOfOrNull { value -> value?.trim()?.takeIf { it.isNotEmpty() && it != "null" } }
            }

    private val suggestionsTitle: String by lazy {
        when (autofillData.assistInfo.url) {
            None -> {
                autofillData.packageInfo.appName.value
            }

            is Some -> {
                UrlSanitizer.sanitize(autofillData.assistInfo.url.value).fold(
                    onSuccess = { url ->
                        runCatching { URI(url).host }.getOrDefault("")
                    },
                    onFailure = { error ->
                        PassLogger.i(
                            tag = TAG,
                            e = error,
                            message = "Error sanitizing URL [url=${autofillData.assistInfo.url.value}]"
                        )
                        ""
                    }
                )
            }
        }
    }

    internal fun updateAutofillFields(): Pair<Option<PackageInfo>, Option<String>> {
        val packageInfo = autofillData.packageInfo
        val optionUrl = autofillData.assistInfo.url

        val isVerifiedBrowser = packageInfo.packageName.isBrowser() && !autofillData.isUnverifiedBrowser
        if (isVerifiedBrowser) {
            return None to optionUrl
        }

        // We are sure it's not a verified browser
        if (optionUrl.value().isNullOrBlank()) {
            return packageInfo.some() to None
        }

        // Check if this is an unverified browser (in browsers list but cert failed to verify)
        val isUnverifiedBrowser = packageInfo.packageName.isBrowser() && autofillData.isUnverifiedBrowser
        return if (isUnverifiedBrowser) {
            // Unverified browser: keep packageInfo, don't trust the URL
            packageInfo.some() to None
        } else {
            // Plain app with URL: trust the URL
            None to optionUrl
        }
    }

    internal fun isValid(): Boolean = autofillData.assistInfo.cluster != NodeCluster.Empty

    internal fun toSelectItemState(): SelectItemState.Autofill {
        return when (autofillData.assistInfo.cluster) {
            is NodeCluster.CreditCard -> {
                SelectItemState.Autofill.CreditCard(title = suggestionsTitle)
            }

            is NodeCluster.Login,
            is NodeCluster.SignUp -> {
                SelectItemState.Autofill.Login(
                    title = suggestionsTitle,
                    suggestion = packageNameUrlSuggestionAdapter.adapt(
                        packageName = autofillData.packageInfo.packageName,
                        url = autofillData.assistInfo.url.value().orEmpty(),
                        hashes = autofillData.packageInfo.hashes
                    ).toSuggestion()
                )
            }

            is NodeCluster.Identity -> {
                SelectItemState.Autofill.Identity(title = suggestionsTitle)
            }

            NodeCluster.Empty -> {
                throw IllegalStateException("Empty cluster type")
            }
        }
    }
}
