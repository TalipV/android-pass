package proton.android.pass.features.item.details.tavu

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import proton.android.pass.features.item.details.R

/**
 * TAVU: a dialog over the app that must be confirmed: a background action ([TavuBackgroundAction])
 * failed after its toast had already said it was done.
 */
class TavuErrorDialogActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent.getStringExtra(EXTRA_ACTION).orEmpty()
        val reason = intent.getStringExtra(EXTRA_REASON).orEmpty()
        AlertDialog.Builder(this)
            .setTitle(R.string.tavu_action_failed_title)
            .setMessage(getString(R.string.tavu_action_failed_message, action, reason))
            .setPositiveButton(android.R.string.ok, null)
            .setOnDismissListener { finish() }
            .show()
    }

    companion object {

        private const val EXTRA_ACTION = "tavu_action"
        private const val EXTRA_REASON = "tavu_reason"

        fun show(context: Context, action: String, reason: String) {
            context.startActivity(
                Intent(context, TavuErrorDialogActivity::class.java)
                    .putExtra(EXTRA_ACTION, action)
                    .putExtra(EXTRA_REASON, reason)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
