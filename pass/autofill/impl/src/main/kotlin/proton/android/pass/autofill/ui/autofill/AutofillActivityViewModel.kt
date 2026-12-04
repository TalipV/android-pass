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

package proton.android.pass.autofill.ui.autofill

import kotlinx.coroutines.ExperimentalCoroutinesApi
import proton.android.pass.domain.PasswordHistoryEntryId
import proton.android.pass.domain.PasswordHistoryEntry
import proton.android.pass.data.api.usecases.passwords.ObservePasswordConfig
import proton.android.pass.data.api.usecases.passwordHistoryEntry.AddOnePasswordHistoryEntryToUser
import proton.android.pass.crypto.api.context.EncryptionContextProvider
import proton.android.pass.commonrust.api.passwords.PasswordGenerator
import kotlinx.datetime.Clock
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import proton.android.pass.appconfig.api.AppConfig
import proton.android.pass.appconfig.api.BuildFlavor.Companion.supportPayment
import proton.android.pass.autofill.api.suggestions.PackageNameUrlSuggestionAdapter
import proton.android.pass.autofill.entities.AutofillAppState
import proton.android.pass.autofill.service.R
import proton.android.pass.autofill.ui.autofill.AutofillIntentExtras.ARG_EXTRAS_BUNDLE
import proton.android.pass.autofill.ui.autofill.AutofillUiState.NotValidAutofillUiState
import proton.android.pass.autofill.ui.autofill.AutofillUiState.UninitialisedAutofillUiState
import proton.android.pass.biometry.NeedsBiometricAuth
import proton.android.pass.common.api.combineN
import proton.android.pass.data.api.usecases.DisableAccount
import proton.android.pass.data.api.usecases.GetReadyAccounts
import proton.android.pass.data.api.usecases.ObserveUpgradeInfo
import proton.android.pass.autofill.ui.observeUpgradeAction
import proton.android.pass.data.api.usecases.UpgradeAction
import proton.android.pass.domain.UserId
import proton.android.pass.log.api.PassLogger
import proton.android.pass.notifications.api.ToastManager
import proton.android.pass.preferences.InternalSettingsRepository
import proton.android.pass.preferences.ThemePreference
import proton.android.pass.preferences.UserPreferencesRepository
import proton.android.pass.preferences.value
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AutofillActivityViewModel @Inject constructor(
    private val getReadyAccounts: GetReadyAccounts,
    private val disableAccount: DisableAccount,
    private val toastManager: ToastManager,
    private val internalSettingsRepository: InternalSettingsRepository,
    private val packageNameUrlSuggestionAdapter: PackageNameUrlSuggestionAdapter,
    savedStateHandle: SavedStateHandle,
    userPreferencesRepository: UserPreferencesRepository,
    needsBiometricAuth: NeedsBiometricAuth,
    appConfig: AppConfig,
    observeUpgradeInfo: ObserveUpgradeInfo,
    private val settingsRepository: InternalSettingsRepository,
    // TAVU: "Create new password"
    private val observePasswordConfig: ObservePasswordConfig,
    private val passwordGenerator: PasswordGenerator,
    private val addOnePasswordHistoryEntryToUser: AddOnePasswordHistoryEntryToUser,
    private val encryptionContextProvider: EncryptionContextProvider,
    private val clock: Clock
) : ViewModel() {

    private val closeScreenFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)

    private val copyTotpToClipboardPreferenceState = userPreferencesRepository
        .getCopyTotpToClipboardEnabled()
        .distinctUntilChanged()

    private val themePreferenceState: Flow<ThemePreference> = userPreferencesRepository
        .getThemePreference()
        .distinctUntilChanged()

    private val upgradeActionFlow: Flow<UpgradeAction> = observeUpgradeInfo.observeUpgradeAction()

    private val baseStateFlow: Flow<AutofillUiState> = combineN(
        themePreferenceState,
        needsBiometricAuth(),
        copyTotpToClipboardPreferenceState,
        closeScreenFlow,
        savedStateHandle.getStateFlow<Bundle?>(ARG_EXTRAS_BUNDLE, null),
        flowOf(appConfig.flavor.supportPayment()),
        settingsRepository.hasShownReloadAppWarning(),
        upgradeActionFlow
    ) { themePreference, needsAuth, copyTotpToClipboard, closeScreen, extrasBundle,
        supportPayment, hasShownReloadAppWarning, upgradeAction ->
        when {
            closeScreen -> AutofillUiState.CloseScreen
            extrasBundle == null -> UninitialisedAutofillUiState
            else -> {
                runCatching {
                    val extras = AutofillIntentExtras.fromExtras(extrasBundle)
                    val appState = AutofillAppState(
                        autofillData = extras.first,
                        packageNameUrlSuggestionAdapter = packageNameUrlSuggestionAdapter
                    )

                    if (!appState.isValid()) {
                        NotValidAutofillUiState
                    } else {
                        AutofillUiState.StartAutofillUiState(
                            themePreference = themePreference.value(),
                            needsAuth = needsAuth,
                            autofillAppState = appState,
                            copyTotpToClipboardPreference = copyTotpToClipboard.value(),
                            selectedAutofillItem = extras.second,
                            supportPayment = supportPayment,
                            canShowWarningReloadApp = !hasShownReloadAppWarning,
                            upgradeAction = upgradeAction
                        )
                    }
                }.fold(
                    onFailure = {
                        PassLogger.w(TAG, it)
                        PassLogger.w(TAG, "Failed to parse extras bundle")
                        NotValidAutofillUiState
                    },
                    onSuccess = { it }
                )
            }
        }
    }

    /**
     * TAVU: generated once per screen (Lazily, so a short trip to the background keeps it) and kept
     * in the password history at once, so it is not lost if the login is not saved.
     */
    private val tavuNewPasswordFlow: StateFlow<TavuNewPassword> = savedStateHandle
        .getStateFlow<Bundle?>(ARG_EXTRAS_BUNDLE, null)
        .map { bundle -> bundle?.let(AutofillIntentExtras::tavuWantsNewPassword) }
        .distinctUntilChanged()
        .mapLatest { wanted ->
            when (wanted) {
                null -> TavuNewPassword.Pending
                false -> TavuNewPassword.NotWanted
                true -> TavuNewPassword.Ready(tavuGeneratePassword())
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, TavuNewPassword.Pending)

    internal val stateFlow: StateFlow<AutofillUiState> = combine(
        baseStateFlow,
        tavuNewPasswordFlow
    ) { state, newPassword ->
        when {
            state !is AutofillUiState.StartAutofillUiState -> state
            newPassword is TavuNewPassword.Pending -> UninitialisedAutofillUiState
            newPassword is TavuNewPassword.Ready -> state.copy(
                autofillAppState = state.autofillAppState.copy(tavuNewPassword = newPassword.password)
            )
            else -> state
        }
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UninitialisedAutofillUiState
        )

    private suspend fun tavuGeneratePassword(): String {
        val password = passwordGenerator.generatePassword(observePasswordConfig().first())
        runCatching {
            val encrypted = encryptionContextProvider.withEncryptionContextSuspendable { encrypt(password) }
            addOnePasswordHistoryEntryToUser(
                PasswordHistoryEntry(
                    encrypted = encrypted,
                    createdTime = clock.now().epochSeconds,
                    passwordHistoryEntryId = PasswordHistoryEntryId(id = 0) // auto-generated
                )
            )
        }.onFailure { PassLogger.w(TAG, "TAVU: could not add the new password to the history") }
        return password
    }

    private sealed interface TavuNewPassword {
        data object Pending : TavuNewPassword
        data object NotWanted : TavuNewPassword
        data class Ready(val password: String) : TavuNewPassword
    }

    internal fun signOut(userId: UserId) {
        viewModelScope.launch {
            val accounts = getReadyAccounts()
            val hasAccountsLeft = accounts.filterNot { it.userId == userId }.isNotEmpty()
            internalSettingsRepository.setMasterPasswordAttemptsCount(userId, 0)

            disableAccount(userId)
            toastManager.showToast(R.string.autofill_user_logged_out)

            if (hasAccountsLeft.not()) {
                closeScreenFlow.update { true }
            }
        }
    }

    internal fun onContactAdmin() {
        toastManager.showToast(R.string.autofill_contact_admin_to_upgrade)
    }

    internal fun doNotDisplayReloadAppWarningDialog() {
        settingsRepository.setHasShownReloadAppWarning(true)
    }

    companion object {
        private const val TAG = "AutofillActivityViewModel"
    }
}
