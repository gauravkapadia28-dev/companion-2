package com.companion2.app.share

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.companion2.app.Companion2Application
import com.companion2.app.privatechat.PrivateRuntime
import com.companion2.module.Acceptance
import com.companion2.module.IntakeMode

/**
 * The single exported entry point companion-app talks to. Explicit intents only.
 *
 * Order of checks: caller identity and pinned certificate first, then the mode and
 * payload extra, then strict validation inside [PrivateRuntime.receive]. Nothing is
 * parsed or stored until the caller is verified; failures always answer REJECTED with
 * a short reason. The activity shows no UI: it processes, sets the result and finishes.
 */
class ReceiveCompanionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (code, data) = try {
            handle()
        } catch (_: Exception) {
            rejected("internal error")
        }
        setResult(code, data)
        finish()
    }

    private fun runtime(): PrivateRuntime = (application as Companion2Application).runtime

    private fun handle(): Pair<Int, Intent> {
        val callerUid = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) launchedFromUid else null
        CallerVerifier.verify(applicationContext, callingPackage, callerUid)
            ?.let { return rejected(it) }

        val mode = when (intent.getStringExtra(ShareContract.EXTRA_MODE)) {
            ShareContract.MODE_SEND -> IntakeMode.SEND
            ShareContract.MODE_UPDATE -> IntakeMode.UPDATE
            else -> return rejected("unknown mode")
        }
        val payload = intent.getStringExtra(ShareContract.EXTRA_SNAPSHOT_JSON)
            ?: return rejected("missing snapshot")

        return when (val acceptance = runtime().receive(mode, payload)) {
            is Acceptance.Stored -> ok()
            is Acceptance.Duplicate -> Pair(
                ShareContract.RESULT_CODE_DUPLICATE,
                Intent()
                    .putExtra(ShareContract.EXTRA_RESULT, ShareContract.RESULT_DUPLICATE_STRING)
                    .putExtra(ShareContract.EXTRA_REASON, acceptance.message),
            )
            is Acceptance.Rejected -> rejected(acceptance.reason)
        }
    }

    private fun ok(): Pair<Int, Intent> = Pair(
        Activity.RESULT_OK,
        Intent().putExtra(ShareContract.EXTRA_RESULT, ShareContract.RESULT_OK_STRING),
    )

    private fun rejected(reason: String): Pair<Int, Intent> = Pair(
        ShareContract.RESULT_CODE_REJECTED,
        Intent()
            .putExtra(ShareContract.EXTRA_RESULT, ShareContract.RESULT_REJECTED_STRING)
            .putExtra(ShareContract.EXTRA_REASON, reason),
    )
}
