package proton.android.pass.domain

/**
 * TAVU: "inactive" items are never suggested when filling in (logins, credit cards, identities), but
 * stay normal items in the app. The mark is a text custom field [LABEL] = [VALUE] in the item: it is
 * part of the encrypted contents, so it syncs to every device. Other apps show it as a normal field.
 * Identities keep it in their personal details (they have no item-level custom fields).
 */
object TavuInactive {

    const val LABEL = "TAVU-Inaktiv"
    const val VALUE = "ja"

    fun isMarker(field: CustomFieldContent): Boolean = field is CustomFieldContent.Text && field.label == LABEL

    fun isMarker(field: CustomField): Boolean = field is CustomField.Text && field.label == LABEL

    /** Items that can be suggested when filling in. */
    fun canBeInactive(type: ItemType): Boolean =
        type is ItemType.Login || type is ItemType.CreditCard || type is ItemType.Identity

    fun isInactive(type: ItemType): Boolean = when (type) {
        is ItemType.Login -> type.customFields
        is ItemType.CreditCard -> type.customFields
        is ItemType.Identity -> type.personalDetails.customFields + type.addressDetails.customFields +
            type.contactDetails.customFields + type.workDetails.customFields +
            type.extraSections.flatMap { it.customFields }
        else -> emptyList()
    }.any(::isMarker)

    fun isInactive(contents: ItemContents): Boolean = when (contents) {
        is ItemContents.Login -> contents.customFields
        is ItemContents.CreditCard -> contents.customFields
        is ItemContents.Identity -> contents.personalDetailsContent.customFields +
            contents.addressDetailsContent.customFields + contents.contactDetailsContent.customFields +
            contents.workDetailsContent.customFields
        else -> emptyList()
    }.any(::isMarker)

    /** @return the contents with or without the mark; null for items that cannot be inactive. */
    fun withInactive(contents: ItemContents, inactive: Boolean): ItemContents? = when (contents) {
        is ItemContents.Login -> contents.copy(customFields = toggle(contents.customFields, inactive))
        is ItemContents.CreditCard -> contents.copy(customFields = toggle(contents.customFields, inactive))
        is ItemContents.Identity -> contents.copy(
            personalDetailsContent = contents.personalDetailsContent.copy(
                customFields = toggle(contents.personalDetailsContent.customFields, inactive)
            ),
            // a mark in another section (added by hand) goes too when the item becomes active
            addressDetailsContent = contents.addressDetailsContent.copy(
                customFields = toggle(contents.addressDetailsContent.customFields, false)
            ),
            contactDetailsContent = contents.contactDetailsContent.copy(
                customFields = toggle(contents.contactDetailsContent.customFields, false)
            ),
            workDetailsContent = contents.workDetailsContent.copy(
                customFields = toggle(contents.workDetailsContent.customFields, false)
            )
        )
        else -> null
    }

    private fun toggle(fields: List<CustomFieldContent>, inactive: Boolean): List<CustomFieldContent> {
        val others = fields.filterNot(::isMarker)
        return if (inactive) others + CustomFieldContent.Text(LABEL, VALUE) else others
    }
}
