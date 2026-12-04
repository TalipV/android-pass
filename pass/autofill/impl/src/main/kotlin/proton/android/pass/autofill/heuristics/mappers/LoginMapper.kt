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

import me.proton.core.crypto.common.keystore.EncryptedString
import proton.android.pass.autofill.entities.AssistField
import proton.android.pass.autofill.entities.AutofillFieldId
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.entities.AutofillMappings
import proton.android.pass.autofill.entities.DatasetMapping
import proton.android.pass.autofill.heuristics.NodeCluster
import proton.android.pass.crypto.api.context.EncryptionContext
import proton.android.pass.log.api.PassLogger

object LoginMapper {

    private const val TAG = "LoginMapper"

    fun mapLoginFields(
        encryptionContext: EncryptionContext,
        autofillItem: AutofillItem.Login,
        cluster: NodeCluster.Login,
        tavuFillNewPasswords: Boolean = false
    ): AutofillMappings {
        val mappings = mutableListOf<DatasetMapping>()
        when (cluster) {
            is NodeCluster.Login.OnlyPassword -> {
                mappings.add(
                    mappingForPassword(
                        encryptionContext,
                        autofillItem.password,
                        cluster.password.id
                    )
                )
            }

            is NodeCluster.Login.OnlyUsername -> {
                mappings.add(mappingForUsername(autofillItem.username, cluster.username.id))
            }

            is NodeCluster.Login.UsernameAndPassword -> {
                mappings.add(mappingForUsername(autofillItem.username, cluster.username.id))
                mappings.add(
                    mappingForPassword(
                        encryptionContext,
                        autofillItem.password,
                        cluster.password.id
                    )
                )
            }
        }

        if (mappings.isEmpty()) {
            PassLogger.w(TAG, "No mappings found for autofill")
        }

        // TAVU: a login form keeps upstream's behaviour, even if its password field is marked as new
        // (some sites do that to stop browsers from filling it); "Create new password" is offered too
        return AutofillMappings(mappings)
    }

    /**
     * TAVU: on a sign-up form (two password fields) a field for a new password does not get the saved
     * password, as long as something else is filled; "Create new password" offers a new one.
     */
    private fun List<DatasetMapping>.tavuWithoutNewPasswords(fields: List<AssistField>): List<DatasetMapping> {
        val newPasswordIds = fields.filter { it.isNewPassword }.map { it.id }.toSet()
        val rest = filter { it.autofillFieldId !in newPasswordIds }
        return if (rest.isNotEmpty() && rest.size < size) rest else this
    }

    fun mapSignUpFields(
        encryptionContext: EncryptionContext,
        autofillItem: AutofillItem.Login,
        cluster: NodeCluster.SignUp,
        tavuFillNewPasswords: Boolean = false
    ): AutofillMappings {
        val mappings = mutableListOf<DatasetMapping>()

        mappings.add(mappingForUsername(autofillItem.username, cluster.username.id))

        if (cluster.email != null) {
            // We need to autofill username and email
            mappings.add(mappingForUsername(autofillItem.email, cluster.email.id))
        }

        mappings.add(
            mappingForPassword(
                encryptionContext,
                autofillItem.password,
                cluster.password.id
            )
        )
        mappings.add(
            mappingForPassword(
                encryptionContext,
                autofillItem.password,
                cluster.repeatPassword.id
            )
        )

        return AutofillMappings(
            if (tavuFillNewPasswords) mappings else mappings.tavuWithoutNewPasswords(cluster.fields())
        )
    }

    private fun mappingForPassword(
        encryptionContext: EncryptionContext,
        password: EncryptedString?,
        id: AutofillFieldId
    ) = DatasetMapping(
        autofillFieldId = id,
        contents = password?.let { encryptionContext.decrypt(it) } ?: "",
        displayValue = ""
    )

    private fun mappingForUsername(username: String, id: AutofillFieldId) = DatasetMapping(
        autofillFieldId = id,
        contents = username,
        displayValue = username
    )
}
