package proton.android.pass.features.item.details.detailmenu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import proton.android.pass.composecomponents.impl.bottomsheet.BottomSheetItem
import proton.android.pass.composecomponents.impl.bottomsheet.BottomSheetItemIcon
import proton.android.pass.composecomponents.impl.bottomsheet.BottomSheetItemTitle
import proton.android.pass.features.item.details.R
import me.proton.core.presentation.R as CoreR

/** TAVU: menu entry "Mark as inactive" / "Mark as active". */
internal fun tavuInactiveItem(inactive: Boolean, onClick: () -> Unit): BottomSheetItem = object : BottomSheetItem {

    override val title: @Composable () -> Unit = {
        BottomSheetItemTitle(
            text = stringResource(if (inactive) R.string.tavu_mark_active else R.string.tavu_mark_inactive)
        )
    }

    override val subtitle: @Composable (() -> Unit)? = null

    override val leftIcon: @Composable (() -> Unit) = {
        BottomSheetItemIcon(iconId = if (inactive) CoreR.drawable.ic_proton_eye else CoreR.drawable.ic_proton_eye_slash)
    }

    override val endIcon: @Composable (() -> Unit)? = null

    override val onClick: (() -> Unit) = onClick

    override val isDivider: Boolean = false
}
