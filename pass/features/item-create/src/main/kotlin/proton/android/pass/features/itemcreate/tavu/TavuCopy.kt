package proton.android.pass.features.itemcreate.tavu

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import proton.android.pass.clipboard.api.ClipboardManager
import proton.android.pass.features.itemcreate.R

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TavuClipboardEntryPoint {
    fun clipboardManager(): ClipboardManager
}

/**
 * TAVU: copies from the create / edit screens (the new password, the alias to be created) through
 * Pass's clipboard manager, so the "clear clipboard" setting applies, and shows "Copied".
 */
@Composable
internal fun rememberTavuCopy(): (text: String, isSecure: Boolean) -> Unit {
    val context = LocalContext.current
    return remember(context) { { text, isSecure -> tavuCopy(context, text, isSecure) } }
}

private fun tavuCopy(context: Context, text: String, isSecure: Boolean) {
    if (text.isEmpty()) return
    EntryPointAccessors.fromApplication(context.applicationContext, TavuClipboardEntryPoint::class.java)
        .clipboardManager()
        .copyToClipboard(text, isSecure)
    Toast.makeText(context, R.string.tavu_copied, Toast.LENGTH_SHORT).show()
}
