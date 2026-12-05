package proton.android.pass.autofill.tavu

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import proton.android.pass.navigation.api.NavItem
import proton.android.pass.navigation.api.composable

/** TAVU: shown while "Hide my email" or "Create new password" creates its item (after unlocking). */
internal object TavuQuickCreateNavItem : NavItem(baseRoute = "tavu/quickcreate")

internal fun NavGraphBuilder.tavuQuickCreateGraph(onShown: () -> Unit) {
    composable(TavuQuickCreateNavItem) {
        LaunchedEffect(Unit) { onShown() }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}
