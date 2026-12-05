package proton.android.pass.autofill.tavu

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.autofill.AutofillManager
import android.widget.RemoteViews
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import proton.android.pass.autofill.DatasetBuilderOptions
import proton.android.pass.autofill.DatasetUtils
import proton.android.pass.autofill.entities.AutofillAppState
import proton.android.pass.autofill.entities.AutofillData
import proton.android.pass.autofill.entities.AutofillItem
import proton.android.pass.autofill.entities.AutofillMappings
import proton.android.pass.autofill.extensions.isTrustedAutofillPackage
import proton.android.pass.autofill.heuristics.ItemFieldMapper
import proton.android.pass.autofill.ui.autofill.AutofillActivity
import proton.android.pass.autofill.ui.autofill.AutofillIntentExtras
import proton.android.pass.autofill.api.suggestions.PackageNameUrlSuggestionAdapter
import proton.android.pass.common.api.some
import proton.android.pass.common.api.toOption
import proton.android.pass.crypto.api.context.EncryptionContextProvider
import proton.android.pass.log.api.PassLogger
import proton.android.pass.preferences.InternalSettingsRepository
import proton.android.pass.preferences.LastItemAutofillPreference
import javax.inject.Inject

/**
 * TAVU: "Hide my email" / "Create new password" while the vault is unlocked: creates the item and
 * fills it in without showing anything. Whatever needs a screen (a warning, an error) goes on to
 * [AutofillActivity], which answers the autofill request in its place.
 */
@AndroidEntryPoint
class TavuQuickCreateNoUiActivity : FragmentActivity() {

    private val viewModel: TavuQuickCreateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collectLatest(::onStateReceived)
            }
        }
    }

    private fun onStateReceived(state: TavuQuickCreateState) {
        when (state) {
            TavuQuickCreateState.Working -> Unit
            TavuQuickCreateState.Close -> {
                setResult(RESULT_CANCELED)
                finish()
            }
            is TavuQuickCreateState.Done -> {
                setResult(RESULT_OK, successIntent(state.mappings))
                finish()
            }
            TavuQuickCreateState.NeedsScreen -> {
                // the autofill result of AutofillActivity goes straight to the autofill framework
                startActivity(
                    Intent(intent).setClass(this, AutofillActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
                )
                finish()
            }
        }
    }

    private fun successIntent(mappings: AutofillMappings): Intent = Intent().apply {
        // a remote view presentation is required, even if it is not shown
        val notUsed = RemoteViews(packageName, android.R.layout.simple_list_item_1)
        val dataset = DatasetUtils.buildDataset(
            options = DatasetBuilderOptions(
                id = "TavuQuickCreateNoUiActivity".some(),
                remoteViewPresentation = notUsed.some()
            ),
            autofillMappings = mappings.toOption()
        )
        putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset)
    }

    companion object {
        fun newIntent(
            context: Context,
            data: AutofillData,
            tavuNewPassword: Boolean,
            tavuNewAlias: String?
        ): Intent = Intent(context, TavuQuickCreateNoUiActivity::class.java).apply {
            val extras = AutofillIntentExtras.toExtras(data, tavuNewPassword = tavuNewPassword, tavuNewAlias = tavuNewAlias)
            putExtras(extras)
            setPackage(context.packageName)
        }
    }
}

internal sealed interface TavuQuickCreateState {
    data object Working : TavuQuickCreateState
    data object Close : TavuQuickCreateState
    data object NeedsScreen : TavuQuickCreateState
    data class Done(val mappings: AutofillMappings) : TavuQuickCreateState
}

@HiltViewModel
internal class TavuQuickCreateViewModel @Inject constructor(
    private val tavuQuickCreator: TavuQuickCreator,
    private val encryptionContextProvider: EncryptionContextProvider,
    private val internalSettingsRepository: InternalSettingsRepository,
    private val clock: Clock,
    packageNameUrlSuggestionAdapter: PackageNameUrlSuggestionAdapter,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val bundle: Bundle? = savedStateHandle[AutofillIntentExtras.ARG_EXTRAS_BUNDLE]

    private val mutableState = MutableStateFlow<TavuQuickCreateState>(TavuQuickCreateState.Working)
    val state: StateFlow<TavuQuickCreateState> = mutableState

    init {
        viewModelScope.launch {
            mutableState.value = run(packageNameUrlSuggestionAdapter)
        }
    }

    private suspend fun run(adapter: PackageNameUrlSuggestionAdapter): TavuQuickCreateState {
        val extras = bundle ?: return TavuQuickCreateState.Close
        val newPassword = AutofillIntentExtras.tavuWantsNewPassword(extras)
        val newAlias = AutofillIntentExtras.tavuNewAlias(extras)
        val appState = try {
            AutofillAppState(
                autofillData = AutofillIntentExtras.fromExtras(extras).first,
                packageNameUrlSuggestionAdapter = adapter
            )
        } catch (e: IllegalStateException) {
            PassLogger.w(TAG, e)
            return TavuQuickCreateState.Close
        }
        val data = appState.autofillData
        // the warnings for apps and unknown browsers are on AutofillActivity
        if (data.isDangerousAutofill && !internalSettingsRepository.isTrustedAutofillPackage(data.packageInfo)) {
            return TavuQuickCreateState.NeedsScreen
        }
        return try {
            val item = if (newPassword) {
                tavuQuickCreator.createLogin(data, appState.tavuTypedLogin, tavuQuickCreator.generatePassword())
            } else {
                tavuQuickCreator.createAlias(data, newAlias?.takeIf { it.isNotEmpty() })
            }
            internalSettingsRepository.setLastItemAutofill(
                LastItemAutofillPreference(
                    itemId = item.itemId().id,
                    shareId = item.shareId().id,
                    lastAutofillTimestamp = clock.now().epochSeconds
                )
            )
            val mappings = encryptionContextProvider.withEncryptionContext {
                if (newPassword && item is AutofillItem.Login) {
                    TavuRecentLogins.remember(
                        url = data.assistInfo.url.value(),
                        packageName = data.packageInfo.packageName.value,
                        password = item.password?.let { decrypt(it) }.orEmpty()
                    )
                }
                ItemFieldMapper.mapFields(
                    encryptionContext = this,
                    autofillItem = item,
                    cluster = data.assistInfo.cluster,
                    tavuFillNewPasswords = newPassword
                )
            }
            if (mappings.mappings.isEmpty()) TavuQuickCreateState.Close else TavuQuickCreateState.Done(mappings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PassLogger.w(TAG, "TAVU: could not create the item right away")
            PassLogger.w(TAG, e)
            // AutofillActivity tries once more and otherwise shows the form or the item list
            TavuQuickCreateState.NeedsScreen
        }
    }

    private companion object {
        const val TAG = "TavuQuickCreate"
    }
}
