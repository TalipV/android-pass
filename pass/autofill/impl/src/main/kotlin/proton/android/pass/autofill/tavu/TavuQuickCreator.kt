package proton.android.pass.autofill.tavu

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import proton.android.pass.autofill.entities.AutofillData
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.extensions.CreatedAlias
import proton.android.pass.autofill.extensions.isBrowser
import proton.android.pass.autofill.extensions.toAutoFillItem
import proton.android.pass.autofill.extensions.toAutofillItem
import proton.android.pass.autofill.service.R
import proton.android.pass.commonrust.api.passwords.PasswordGenerator
import proton.android.pass.commonui.api.toUiModel
import proton.android.pass.crypto.api.context.EncryptionContextProvider
import proton.android.pass.data.api.usecases.CreateAlias
import proton.android.pass.data.api.usecases.CreateItem
import proton.android.pass.data.api.usecases.ObserveAliasOptions
import proton.android.pass.data.api.usecases.defaultvault.ObserveDefaultVault
import proton.android.pass.data.api.usecases.defaultvault.VaultWithFolder
import proton.android.pass.data.api.usecases.passwords.ObservePasswordConfig
import proton.android.pass.domain.AliasOptions
import proton.android.pass.domain.AutofillUrl
import proton.android.pass.domain.AutofillUrlMode
import proton.android.pass.domain.HiddenState
import proton.android.pass.domain.ItemContents
import proton.android.pass.domain.entity.NewAlias
import proton.android.pass.log.api.PassLogger
import proton.android.pass.notifications.api.ToastManager
import javax.inject.Inject

/** TAVU: the alias "Hide my email" would create, shown before it is created. */
data class TavuAliasPreview(
    val prefix: String,
    val suffix: String,
    // the default mailbox, for "Use my email"
    val mailboxEmail: String?
) {
    val email: String get() = prefix + suffix
}

/**
 * TAVU: creates items for "Hide my email" and "Create new password" without a form, in the default
 * vault, like Proton's browser extension does.
 */
interface TavuQuickCreator {

    /** @return null when the alias options cannot be loaded quickly (e.g. offline). */
    suspend fun aliasPreview(autofillData: AutofillData): TavuAliasPreview?

    /** Creates an alias; [preferredSuffix] is the one the preview showed, if it is still offered. */
    suspend fun createAlias(autofillData: AutofillData, preferredSuffix: String?): AutofillItem

    /** Creates a login with [password] and the email or username the page already has. */
    suspend fun createLogin(autofillData: AutofillData, typedLogin: String?, password: String): AutofillItem

    suspend fun generatePassword(): String
}

class TavuQuickCreatorImpl @Inject constructor(
    private val observeDefaultVault: ObserveDefaultVault,
    private val observeAliasOptions: ObserveAliasOptions,
    private val createAlias: CreateAlias,
    private val createItem: CreateItem,
    private val observePasswordConfig: ObservePasswordConfig,
    private val passwordGenerator: PasswordGenerator,
    private val encryptionContextProvider: EncryptionContextProvider,
    private val toastManager: ToastManager
) : TavuQuickCreator {

    override suspend fun aliasPreview(autofillData: AutofillData): TavuAliasPreview? = try {
        withTimeoutOrNull(PREVIEW_TIMEOUT_MS) {
            val options = aliasOptions(defaultVault())
            val suffix = options.suffixes.firstOrNull() ?: return@withTimeoutOrNull null
            TavuAliasPreview(
                prefix = aliasPrefix(autofillData),
                suffix = suffix.suffix,
                mailboxEmail = options.mailboxes.firstOrNull()?.email
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PassLogger.w(TAG, "TAVU: no alias preview")
        null
    }

    override suspend fun createAlias(autofillData: AutofillData, preferredSuffix: String?): AutofillItem {
        val vault = defaultVault()
        val options = aliasOptions(vault)
        val suffix = options.suffixes.firstOrNull { it.suffix == preferredSuffix }
            ?: options.suffixes.first()
        val prefix = aliasPrefix(autofillData)
        val email = prefix + suffix.suffix
        val item = createAlias(
            userId = vault.vault.vault.userId,
            shareId = vault.shareId,
            folderId = vault.folderId.value(),
            newAlias = NewAlias(
                contents = ItemContents.Alias(
                    title = title(autofillData),
                    note = "",
                    customFields = emptyList(),
                    aliasEmail = email
                ),
                prefix = prefix,
                aliasName = null,
                suffix = suffix,
                mailboxes = listOf(options.mailboxes.first())
            )
        )
        toastManager.showToast(R.string.tavu_autofill_saved)
        return CreatedAlias(vault.vault.vault.userId, item.shareId, item.id, email).toAutofillItem()
    }

    override suspend fun createLogin(autofillData: AutofillData, typedLogin: String?, password: String): AutofillItem {
        val vault = defaultVault()
        val url = autofillData.assistInfo.url.value()?.takeIf { it.isNotBlank() }
        val packageInfo = autofillData.packageInfo
        val isApp = !packageInfo.packageName.isBrowser() || autofillData.isUnverifiedBrowser
        val login = typedLogin?.trim()?.takeIf { it.isNotEmpty() }
        val contents = encryptionContextProvider.withEncryptionContext {
            ItemContents.Login(
                title = title(autofillData),
                note = "",
                customFields = emptyList(),
                itemEmail = login?.takeIf { '@' in it }.orEmpty(),
                itemUsername = login?.takeIf { '@' !in it }.orEmpty(),
                password = HiddenState.Concealed(encrypt(password)),
                urls = listOfNotNull(url),
                // like Proton's form: apps (and unverified browsers) are linked by package
                packageInfoSet = if (isApp) setOf(packageInfo) else emptySet(),
                primaryTotp = HiddenState.Empty(encrypt("")),
                passkeys = emptyList(),
                autofillUrls = listOfNotNull(url).map { AutofillUrl(url = it, mode = AutofillUrlMode.Default) }
            )
        }
        val item = createItem(
            userId = vault.vault.vault.userId,
            shareId = vault.shareId,
            folderId = vault.folderId.value(),
            itemContents = contents
        )
        toastManager.showToast(R.string.tavu_autofill_saved)
        return encryptionContextProvider.withEncryptionContext { item.toUiModel(this) }.toAutoFillItem()
    }

    override suspend fun generatePassword(): String =
        withTimeoutOrNull(GENERATE_TIMEOUT_MS) {
            passwordGenerator.generatePassword(observePasswordConfig().first())
        } ?: throw IllegalStateException("password generator timed out")

    private suspend fun defaultVault(): VaultWithFolder =
        observeDefaultVault().first().value() ?: throw IllegalStateException("no default vault")

    private suspend fun aliasOptions(vault: VaultWithFolder): AliasOptions =
        observeAliasOptions(vault.shareId).first()

    private fun title(autofillData: AutofillData): String =
        TavuSiteName.title(autofillData.assistInfo.url.value(), autofillData.packageInfo.appName.value)

    private fun aliasPrefix(autofillData: AutofillData): String =
        TavuSiteName.aliasPrefix(autofillData.assistInfo.url.value(), autofillData.packageInfo.appName.value)

    private companion object {
        const val TAG = "TavuQuickCreator"
        const val PREVIEW_TIMEOUT_MS = 2_000L
        const val GENERATE_TIMEOUT_MS = 5_000L
    }
}
