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

package proton.android.pass.autofill

import proton.android.pass.autofill.entities.FieldType
import android.app.PendingIntent
import android.service.autofill.InlinePresentation
import android.content.Context
import android.graphics.BlendMode
import android.graphics.drawable.Icon
import android.os.Build
import android.service.autofill.Dataset
import android.view.View
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import proton.android.pass.autofill.api.suggestions.PackageNameUrlSuggestionAdapter
import proton.android.pass.autofill.entities.AutofillData
import proton.android.pass.autofill.entities.AutofillMappings
import proton.android.pass.autofill.entities.DatasetMapping
import proton.android.pass.autofill.tavu.TavuAliasPreview
import proton.android.pass.autofill.tavu.TavuQuickCreator
import proton.android.pass.autofill.tavu.TavuSiteName
import proton.android.pass.autofill.extensions.toAutoFillItem
import proton.android.pass.autofill.heuristics.NodeCluster
import proton.android.pass.autofill.service.R
import proton.android.pass.biometry.NeedsBiometricAuth
import proton.android.pass.common.api.None
import proton.android.pass.common.api.some
import proton.android.pass.common.api.toOption
import proton.android.pass.commonui.api.toUiModel
import proton.android.pass.crypto.api.context.EncryptionContext
import proton.android.pass.crypto.api.context.EncryptionContextProvider
import proton.android.pass.data.api.usecases.GetSuggestedAutofillItems
import proton.android.pass.data.api.usecases.ItemData
import proton.android.pass.data.api.usecases.ItemTypeFilter
import proton.android.pass.data.api.usecases.SuggestedAutofillItemsResult
import javax.inject.Inject

class AutofillServiceManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val getSuggestedAutofillItems: GetSuggestedAutofillItems,
    private val encryptionContextProvider: EncryptionContextProvider,
    private val needsBiometricAuth: NeedsBiometricAuth,
    @AppIcon private val appIcon: Int,
    private val packageNameUrlSuggestionAdapter: PackageNameUrlSuggestionAdapter,
    private val tavuQuickCreator: TavuQuickCreator // TAVU
) {

    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun createSuggestedItemsDatasetList(
        autofillData: AutofillData,
        inlineSuggestionsRequest: InlineSuggestionsRequest,
        onOfferedItemsCount: (Int) -> Unit = {}
    ): List<Dataset> {
        val earlyReturnCount = inlineEarlyReturnOfferedCount(
            maxSuggestionCount = inlineSuggestionsRequest.maxSuggestionCount,
            cluster = autofillData.assistInfo.cluster
        )
        if (earlyReturnCount != null) {
            onOfferedItemsCount(earlyReturnCount)
            return emptyList()
        }
        return when (autofillData.assistInfo.cluster) {
            NodeCluster.Empty -> emptyList()
            is NodeCluster.Login,
            is NodeCluster.SignUp -> handleSuggestions(
                request = inlineSuggestionsRequest,
                autofillData = autofillData,
                suggestionType = SuggestionType.Login,
                onOfferedItemsCount = onOfferedItemsCount
            )

            is NodeCluster.CreditCard -> handleSuggestions(
                request = inlineSuggestionsRequest,
                autofillData = autofillData,
                suggestionType = SuggestionType.CreditCard,
                onOfferedItemsCount = onOfferedItemsCount
            )

            is NodeCluster.Identity -> handleSuggestions(
                request = inlineSuggestionsRequest,
                autofillData = autofillData,
                suggestionType = SuggestionType.Identity,
                onOfferedItemsCount = onOfferedItemsCount
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun handleSuggestions(
        request: InlineSuggestionsRequest,
        autofillData: AutofillData,
        suggestionType: SuggestionType,
        onOfferedItemsCount: (Int) -> Unit
    ): List<Dataset> {
        val suggestedItems = getSuggestedItems(suggestionType, autofillData)
        onOfferedItemsCount(
            if (request.inlinePresentationSpecs.isEmpty()) {
                0
            } else {
                offeredInlineItemsCount(request.maxSuggestionCount, suggestedItems.size)
            }
        )
        return itemsSuggestions(
            request = request,
            autofillData = autofillData,
            suggestedItems = suggestedItems,
            tavuAliasOffer = tavuAliasOffer(autofillData, suggestedItems) // TAVU
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun itemsSuggestions(
        request: InlineSuggestionsRequest,
        autofillData: AutofillData,
        suggestedItems: List<ItemData.SuggestedItem>,
        tavuAliasOffer: TavuAliasOffer?
    ): List<Dataset> {
        val specs = request.inlinePresentationSpecs
        if (specs.isEmpty()) return emptyList()

        val pinnedIcon = { spec: InlinePresentationSpec ->
            createPinnedIcon(
                autofillData = autofillData,
                inlinePresentationSpec = spec
            )
        }
        val openApp = { spec: InlinePresentationSpec ->
            createOpenAppDataset(
                autofillData = autofillData,
                inlinePresentationSpec = spec
            )
        }

        val getPresentationSpec: (Int) -> InlinePresentationSpec = { idx: Int ->
            specs.getOrElse(idx) { specs.last() }
        }

        return when (request.maxSuggestionCount) {
            0 -> emptyList()
            1 -> listOf(pinnedIcon(getPresentationSpec(0)))
            2 -> listOf(openApp(getPresentationSpec(0)), pinnedIcon(getPresentationSpec(1)))
            else -> buildList {
                // TAVU: "Use my email", "Hide my email" and "Create new password" first
                val tavuDatasets = tavuDatasets(autofillData, tavuAliasOffer) { getPresentationSpec(it) }
                addAll(tavuDatasets)
                val offset = tavuDatasets.size
                val itemSuggestions = createItemSuggestions(
                    autofillData = autofillData,
                    maxSuggestionCount = maxOf(0, request.maxSuggestionCount - offset),
                    suggestedItems = suggestedItems,
                    getPresentationSpec = { getPresentationSpec(it + offset) }
                )
                addAll(itemSuggestions)

                add(openApp(getPresentationSpec(itemSuggestions.lastIndex + 1 + offset)))
                add(pinnedIcon(getPresentationSpec(itemSuggestions.lastIndex + 2 + offset)))
            }.take(request.maxSuggestionCount)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun createItemSuggestions(
        autofillData: AutofillData,
        maxSuggestionCount: Int,
        suggestedItems: List<ItemData.SuggestedItem>,
        getPresentationSpec: (Int) -> InlinePresentationSpec
    ): List<Dataset> {
        val itemsToOffer = offeredInlineItemsCount(maxSuggestionCount, suggestedItems.size)
        if (itemsToOffer == 0) return emptyList()
        val itemsToSuggest = suggestedItems.take(itemsToOffer)

        val shouldAuthenticate = runBlocking { needsBiometricAuth().first() }
        return encryptionContextProvider.withEncryptionContext {
            itemsToSuggest.mapIndexed { idx, item ->
                createItemDataset(
                    autofillData = autofillData,
                    spec = getPresentationSpec(idx),
                    suggestedItem = item,
                    index = idx,
                    shouldAuthenticate = shouldAuthenticate
                )
            }
        }
    }

    private suspend fun getSuggestedItems(
        suggestionType: SuggestionType,
        autofillData: AutofillData
    ): List<ItemData.SuggestedItem> {
        val suggestionSource = packageNameUrlSuggestionAdapter.adapt(
            packageName = autofillData.packageInfo.packageName,
            url = autofillData.assistInfo.url.value().orEmpty(),
            hashes = autofillData.packageInfo.hashes
        )
        val itemTypeFilter = when (suggestionType) {
            SuggestionType.CreditCard -> ItemTypeFilter.CreditCards
            SuggestionType.Identity -> ItemTypeFilter.Identity
            SuggestionType.Login -> ItemTypeFilter.Logins
        }
        val result = getSuggestedAutofillItems(
            itemTypeFilter = itemTypeFilter,
            suggestion = suggestionSource.toSuggestion()
        ).firstOrNull()
        return when (result) {
            is SuggestedAutofillItemsResult.Items -> result.suggestedItems
            null -> emptyList()
        }
    }

    suspend fun createMenuPresentationDataset(
        autofillData: AutofillData,
        onOfferedItemsCount: (Int) -> Unit = {}
    ): List<Dataset> {
        val suggestedItems = when (autofillData.assistInfo.cluster) {
            NodeCluster.Empty -> emptyList()
            is NodeCluster.Login,
            is NodeCluster.SignUp -> getSuggestedItems(SuggestionType.Login, autofillData)

            is NodeCluster.CreditCard -> getSuggestedItems(SuggestionType.CreditCard, autofillData)
            is NodeCluster.Identity -> getSuggestedItems(SuggestionType.Identity, autofillData)
        }
        onOfferedItemsCount(offeredMenuItemsCount(suggestedItems.size))

        return createMenuPresentationDatasetWithItems(
            autofillData = autofillData,
            suggestedItems = suggestedItems,
            tavuAliasOffer = tavuAliasOffer(autofillData, suggestedItems) // TAVU
        )
    }

    @Suppress("LongMethod")
    private fun createMenuPresentationDatasetWithItems(
        autofillData: AutofillData,
        suggestedItems: List<ItemData.SuggestedItem>,
        tavuAliasOffer: TavuAliasOffer?
    ): List<Dataset> {
        val openAppPendingIntent = PendingIntentUtils.getOpenAppPendingIntent(
            context = context,
            autofillData = autofillData
        )
        val openAppRemoteView = RemoteViews(context.packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.title, context.getText(R.string.autofill_authenticate_prompt))
            setViewVisibility(R.id.subtitle, View.GONE)
        }
        val openAppDatasetOptions = DatasetBuilderOptions(
            id = "RemoteView-OpenApp".some(),
            remoteViewPresentation = openAppRemoteView.some(),
            pendingIntent = openAppPendingIntent.some()
        )
        val openAppDataSet = DatasetUtils.buildDataset(
            options = openAppDatasetOptions,
            cluster = autofillData.assistInfo.cluster
        )
        val shouldAuthenticate = runBlocking { needsBiometricAuth().first() }

        return suggestedItems.take(MENU_SUGGESTED_ITEMS)
            .mapIndexed { index, suggestedItem ->
                val (view, autofillItem) = encryptionContextProvider.withEncryptionContext {
                    val view = RemoteViews(context.packageName, R.layout.autofill_item)
                        .apply {
                            setTextViewText(
                                R.id.title,
                                ItemDisplayBuilder.createTitle(
                                    suggestedItem.item,
                                    this@withEncryptionContext
                                )
                            )
                            setTextViewText(
                                R.id.subtitle,
                                ItemDisplayBuilder.createSubtitle(
                                    suggestedItem.item,
                                    this@withEncryptionContext
                                )
                            )
                        }
                    val autofillItem = suggestedItem.item.toUiModel(this)
                        .toAutoFillItem(suggestedItem.isDALSuggestion)
                    view to autofillItem
                }
                val pendingIntent = PendingIntentUtils.getSuggestionPendingIntent(
                    context = context,
                    autofillData = autofillData,
                    autofillItem = autofillItem,
                    shouldAuthenticate = shouldAuthenticate
                )
                val options = DatasetBuilderOptions(
                    remoteViewPresentation = view.some(),
                    pendingIntent = pendingIntent.some()
                )
                DatasetUtils.buildDataset(
                    options = options,
                    cluster = autofillData.assistInfo.cluster
                )
            }
            .let { tavuDatasets(autofillData, tavuAliasOffer) { null } + it } // TAVU
            .plus(openAppDataSet)
    }

    /** TAVU: a login or sign-up form with a field for a new password (autocomplete="new-password"). */
    private fun tavuWantsNewPassword(autofillData: AutofillData): Boolean =
        when (val cluster = autofillData.assistInfo.cluster) {
            // not on change-password forms (a current password next to it): there the login exists already
            is NodeCluster.Login -> cluster.fields().any { it.isNewPassword } &&
                cluster.fields().none { it.type == FieldType.Password && !it.isNewPassword }
            // the second password field is the repetition, which sites often leave unmarked (REWE);
            // on a change-password form the first one is the current password, which is not new
            is NodeCluster.SignUp -> cluster.password.isNewPassword
            else -> false
        }

    /** TAVU: "Hide my email" (with its preview, if it could be loaded). */
    private class TavuAliasOffer(val preview: TavuAliasPreview?)

    /** TAVU: offered in an email field of a login or sign-up form that has no saved login yet. */
    private suspend fun tavuAliasOffer(
        autofillData: AutofillData,
        suggestedItems: List<ItemData.SuggestedItem>
    ): TavuAliasOffer? {
        val cluster = autofillData.assistInfo.cluster
        val isEmailField = (cluster is NodeCluster.Login || cluster is NodeCluster.SignUp) &&
            cluster.fields().any { it.isFocused && it.type == FieldType.Email }
        if (!isEmailField || suggestedItems.isNotEmpty()) return null
        return TavuAliasOffer(tavuQuickCreator.aliasPreview(autofillData))
    }

    /**
     * TAVU: the fork's own entries, in front of the suggested items: "Use my email" and "Hide my
     * email" (like Proton's browser extension), "Create new password". [spec] is null in the menu.
     */
    private fun tavuDatasets(
        autofillData: AutofillData,
        aliasOffer: TavuAliasOffer?,
        spec: (Int) -> InlinePresentationSpec?
    ): List<Dataset> {
        val wantsNewPassword = tavuWantsNewPassword(autofillData)
        if (aliasOffer == null && !wantsNewPassword) return emptyList()
        val shouldAuthenticate = runBlocking { needsBiometricAuth().first() }
        val cluster = autofillData.assistInfo.cluster
        return buildList {
            val mailboxEmail = aliasOffer?.preview?.mailboxEmail
            if (mailboxEmail != null) {
                val mappings = cluster.fields()
                    .filter { it.type == FieldType.Email }
                    .map { field ->
                        DatasetMapping(autofillFieldId = field.id, contents = mailboxEmail, displayValue = mailboxEmail)
                    }
                add(
                    tavuDataset(
                        id = "TavuUseMyEmail",
                        title = context.getString(R.string.tavu_autofill_use_my_email),
                        subtitle = mailboxEmail,
                        spec = spec(size),
                        autofillData = autofillData,
                        mappings = AutofillMappings(mappings)
                    )
                )
            }
            if (aliasOffer != null) {
                val preview = aliasOffer.preview
                val subtitle = preview?.email ?: TavuSiteName.aliasPrefix(
                    autofillData.assistInfo.url.value(),
                    autofillData.packageInfo.appName.value
                ) + ".…"
                add(
                    tavuDataset(
                        id = "TavuHideMyEmail",
                        title = context.getString(R.string.tavu_autofill_hide_my_email),
                        subtitle = subtitle,
                        spec = spec(size),
                        autofillData = autofillData,
                        pendingIntent = PendingIntentUtils.getTavuQuickCreatePendingIntent(
                            context = context,
                            autofillData = autofillData,
                            tavuNewAlias = preview?.suffix.orEmpty(),
                            shouldAuthenticate = shouldAuthenticate
                        )
                    )
                )
            }
            if (wantsNewPassword) {
                add(
                    tavuDataset(
                        id = "TavuNewPassword",
                        title = context.getString(R.string.tavu_autofill_new_password),
                        subtitle = null,
                        spec = spec(size),
                        autofillData = autofillData,
                        pendingIntent = PendingIntentUtils.getTavuQuickCreatePendingIntent(
                            context = context,
                            autofillData = autofillData,
                            tavuNewAlias = null,
                            shouldAuthenticate = shouldAuthenticate
                        )
                    )
                )
                add(
                    tavuDataset(
                        id = "TavuPasswordOptions",
                        title = context.getString(R.string.tavu_autofill_password_options),
                        subtitle = null,
                        spec = spec(size),
                        autofillData = autofillData,
                        pendingIntent = PendingIntentUtils.getTavuPasswordOptionsPendingIntent(context, autofillData)
                    )
                )
            }
        }
    }

    /** TAVU: one entry; it either fills [mappings] directly or runs [pendingIntent] first. */
    @Suppress("LongParameterList")
    private fun tavuDataset(
        id: String,
        title: String,
        subtitle: String?,
        spec: InlinePresentationSpec?,
        autofillData: AutofillData,
        pendingIntent: PendingIntent? = null,
        mappings: AutofillMappings? = null
    ): Dataset {
        val inlinePresentation = if (spec != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            InlinePresentationUtils.create(
                title = title,
                subtitle = subtitle.toOption(),
                inlinePresentationSpec = spec,
                pendingIntent = PendingIntentUtils.getLongPressInlinePendingIntent(context),
                icon = getIcon().some()
            ).toOption()
        } else {
            None
        }
        val options = DatasetBuilderOptions(
            id = id.some(),
            remoteViewPresentation = RemoteViews(context.packageName, R.layout.autofill_item).apply {
                setTextViewText(R.id.title, title)
                if (subtitle == null) {
                    setViewVisibility(R.id.subtitle, View.GONE)
                } else {
                    setTextViewText(R.id.subtitle, subtitle)
                }
            }.some(),
            inlinePresentation = inlinePresentation,
            pendingIntent = pendingIntent.toOption()
        )
        return DatasetUtils.buildDataset(
            options = options,
            autofillMappings = mappings.toOption(),
            cluster = autofillData.assistInfo.cluster
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun EncryptionContext.createItemDataset(
        autofillData: AutofillData,
        spec: InlinePresentationSpec,
        suggestedItem: ItemData.SuggestedItem,
        index: Int,
        shouldAuthenticate: Boolean
    ): Dataset {
        val title = ItemDisplayBuilder.createTitle(suggestedItem.item, this)
        val subtitle = ItemDisplayBuilder.createSubtitle(suggestedItem.item, this)
        val autofillItem = suggestedItem.item.toUiModel(this)
            .toAutoFillItem(suggestedItem.isDALSuggestion)
        val pendingIntent = PendingIntentUtils.getSuggestionPendingIntent(
            context = context,
            autofillData = autofillData,
            autofillItem = autofillItem,
            shouldAuthenticate = shouldAuthenticate
        )
        val inlinePresentation = InlinePresentationUtils.create(
            title = title,
            subtitle = subtitle.some(),
            inlinePresentationSpec = spec,
            pendingIntent = PendingIntentUtils
                .getLongPressInlinePendingIntent(context)
        )
        val remoteViewPresentation = createRemoteViewPresentation(
            title = title,
            subtitle = subtitle
        )

        val datasetBuilderOptions = DatasetBuilderOptions(
            id = "InlineSuggestion-$index".some(),
            remoteViewPresentation = remoteViewPresentation.some(),
            inlinePresentation = inlinePresentation.toOption(),
            pendingIntent = pendingIntent.toOption()
        )
        return DatasetUtils.buildDataset(
            options = datasetBuilderOptions,
            cluster = autofillData.assistInfo.cluster
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun createOpenAppDataset(
        autofillData: AutofillData,
        inlinePresentationSpec: InlinePresentationSpec
    ): Dataset {
        val title = context.getString(R.string.inline_suggestions_open_app)
        val inlinePresentation = InlinePresentationUtils.create(
            title = title,
            subtitle = None,
            inlinePresentationSpec = inlinePresentationSpec,
            pendingIntent = PendingIntentUtils.getLongPressInlinePendingIntent(context),
            icon = getIcon().some()
        )
        val pendingIntent = PendingIntentUtils.getOpenAppPendingIntent(
            context = context,
            autofillData = autofillData
        )
        val builderOptions = DatasetBuilderOptions(
            id = "InlineSuggestion-OpenApp".some(),
            remoteViewPresentation = createRemoteViewPresentation(
                title = title,
                subtitle = null
            ).some(),
            inlinePresentation = inlinePresentation.toOption(),
            pendingIntent = pendingIntent.toOption()
        )
        return DatasetUtils.buildDataset(
            options = builderOptions,
            cluster = autofillData.assistInfo.cluster
        )
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun createPinnedIcon(autofillData: AutofillData, inlinePresentationSpec: InlinePresentationSpec): Dataset {
        val title = context.getString(R.string.inline_suggestions_open_app)
        val inlinePresentation = InlinePresentationUtils.createPinned(
            contentDescription = title,
            icon = getIcon(),
            inlinePresentationSpec = inlinePresentationSpec,
            pendingIntent = PendingIntentUtils.getLongPressInlinePendingIntent(context)
        )
        val pendingIntent = PendingIntentUtils.getOpenAppPendingIntent(
            context = context,
            autofillData = autofillData
        )
        val builderOptions = DatasetBuilderOptions(
            id = "InlineSuggestion-PinnedIcon".some(),
            remoteViewPresentation = createRemoteViewPresentation(
                title = title,
                subtitle = null
            ).some(),
            inlinePresentation = inlinePresentation.toOption(),
            pendingIntent = pendingIntent.toOption()
        )
        return DatasetUtils.buildDataset(
            options = builderOptions,
            cluster = autofillData.assistInfo.cluster
        )
    }

    private fun createRemoteViewPresentation(title: String, subtitle: String?): RemoteViews =
        RemoteViews(context.packageName, R.layout.autofill_item).apply {
            setTextViewText(R.id.title, title)
            if (subtitle == null) {
                setViewVisibility(R.id.subtitle, View.GONE)
            } else {
                setViewVisibility(R.id.subtitle, View.VISIBLE)
                setTextViewText(R.id.subtitle, subtitle)
            }
        }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun getIcon(): Icon {
        val icon = Icon.createWithResource(context, appIcon)
        icon.setTintBlendMode(BlendMode.DST)
        return icon
    }

    companion object {
        private const val INLINE_SUGGESTIONS_OFFSET = 2
        private const val MENU_SUGGESTED_ITEMS = 2

        internal fun offeredInlineItemsCount(maxSuggestionCount: Int, itemsSize: Int): Int = when {
            maxSuggestionCount <= INLINE_SUGGESTIONS_OFFSET -> 0
            maxSuggestionCount > itemsSize -> itemsSize
            else -> maxSuggestionCount - INLINE_SUGGESTIONS_OFFSET
        }

        internal fun inlineEarlyReturnOfferedCount(maxSuggestionCount: Int, cluster: NodeCluster): Int? = when {
            maxSuggestionCount == 0 -> 0
            cluster == NodeCluster.Empty -> 0
            else -> null
        }

        internal fun offeredMenuItemsCount(itemsSize: Int): Int = minOf(itemsSize, MENU_SUGGESTED_ITEMS)
    }
}

sealed interface SuggestionType {
    data object Login : SuggestionType
    data object CreditCard : SuggestionType
    data object Identity : SuggestionType
}
