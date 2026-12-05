package proton.android.pass.autofill.tavu

import proton.android.pass.autofill.entities.AutofillData
import proton.android.pass.autofill.entities.AutofillItem

/** TAVU: records the calls; throws [failure] instead of creating, if set. */
class FakeTavuQuickCreator : TavuQuickCreator {

    var preview: TavuAliasPreview? = null
    var createdItem: AutofillItem? = null
    var failure: Exception? = null
    val createdLogins = mutableListOf<Pair<String?, String>>()
    val createdAliases = mutableListOf<String?>()

    override suspend fun aliasPreview(autofillData: AutofillData): TavuAliasPreview? = preview

    override suspend fun createAlias(autofillData: AutofillData, preferredSuffix: String?): AutofillItem {
        failure?.let { throw it }
        createdAliases += preferredSuffix
        return createdItem ?: error("no item set")
    }

    override suspend fun createLogin(autofillData: AutofillData, typedLogin: String?, password: String): AutofillItem {
        failure?.let { throw it }
        createdLogins += typedLogin to password
        return createdItem ?: error("no item set")
    }

    override suspend fun generatePassword(): String = "generated-password"
}
