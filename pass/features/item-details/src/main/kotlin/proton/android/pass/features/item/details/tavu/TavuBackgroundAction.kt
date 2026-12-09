package proton.android.pass.features.item.details.tavu

import android.content.Context
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import proton.android.pass.log.api.PassLogger

/**
 * TAVU: runs a slow action (a server round trip) without making the user wait: the caller closes its
 * menu, a toast says right away that it is done, and the work goes on in the background, also after
 * the screen closed. Only if it fails, a dialog that must be confirmed says so ([TavuErrorDialogActivity]).
 */
object TavuBackgroundAction {

    private const val TAG = "TavuBackgroundAction"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * @param doneText toast shown at once
     * @param actionName name of the action for the error dialog ("Mark as inactive")
     */
    fun run(
        context: Context,
        doneText: String,
        actionName: String,
        block: suspend () -> Unit
    ) {
        val appContext = context.applicationContext
        Toast.makeText(appContext, doneText, Toast.LENGTH_SHORT).show()
        scope.launch {
            runCatching { block() }.onFailure { error ->
                PassLogger.w(TAG, "Background action failed: $actionName")
                PassLogger.w(TAG, error)
                TavuErrorDialogActivity.show(appContext, actionName, error.message ?: error.javaClass.simpleName)
            }
        }
    }
}
