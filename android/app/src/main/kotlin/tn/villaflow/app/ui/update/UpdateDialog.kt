package tn.villaflow.app.ui.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.roundToInt
import tn.villaflow.app.R
import tn.villaflow.app.domain.Release
import tn.villaflow.app.domain.UpdateState
import tn.villaflow.app.domain.UpdateStep
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.VillaButton

private const val MEGABYTE = 1_000_000f

/** Above whatever is on screen, so that a form being filled in stays as it was. */
@Composable
fun UpdateDialog(connected: Boolean, model: UpdateViewModel = hiltViewModel()) {
    val shown by model.shown.collectAsStateWithLifecycle()
    LifecycleStartEffect(Unit) {
        model.check()
        onStopOrDispose {}
    }
    // Opened without network: what could not be read then is read now.
    LaunchedEffect(connected) { if (connected) model.check() }
    shown?.let { UpdateDialog(it, onStart = model::start, onLater = model::later) }
}

@Composable
fun UpdateDialog(state: UpdateState, onStart: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    val mandatory = state.update.mandatory
    val later: @Composable () -> Unit = {
        val label = if (state.step == UpdateStep.DOWNLOADING) R.string.cancel else R.string.update_later
        TextButton(onLater) { Text(stringResource(label)) }
    }
    AlertDialog(
        onDismissRequest = onLater,
        // A tap beside the window must not lose a download.
        properties = DialogProperties(dismissOnBackPress = !mandatory, dismissOnClickOutside = false),
        title = {
            Text(stringResource(if (mandatory) R.string.update_mandatory_title else R.string.update_title))
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) { Content(state) }
        },
        confirmButton = {
            when (state.step) {
                UpdateStep.OFFERED -> {
                    val label = if (state.error == null) R.string.update_start else R.string.retry
                    VillaButton(onStart) { Text(stringResource(label)) }
                }
                UpdateStep.NOT_ALLOWED ->
                    VillaButton({ context.openInstallSettings() }) {
                        Text(stringResource(R.string.update_open_settings))
                    }
                UpdateStep.DOWNLOADING -> Unit
                // The window of Android may have been left without an answer.
                UpdateStep.INSTALLING ->
                    TextButton(onStart) { Text(stringResource(R.string.update_again)) }
            }
        },
        dismissButton = later.takeIf { !mandatory }
    )
}

@Composable
private fun Content(state: UpdateState) {
    val release = state.update.release
    Text(
        stringResource(R.string.update_version, release.versionName, release.megabytes()),
        fontWeight = FontWeight.SemiBold
    )
    when (state.step) {
        UpdateStep.OFFERED -> {
            Text(release.notes)
            Explanation(stringResource(R.string.update_closes))
            ErrorMessage(state.error)
        }
        UpdateStep.NOT_ALLOWED -> Text(stringResource(R.string.update_permission))
        UpdateStep.DOWNLOADING -> {
            Text(stringResource(R.string.update_downloading, (state.progress * 100).roundToInt()))
            LinearProgressIndicator(progress = { state.progress }, Modifier.fillMaxWidth())
        }
        UpdateStep.INSTALLING -> Text(stringResource(R.string.update_confirm))
    }
}

private fun Release.megabytes() = "%.1f".format(Locale.FRANCE, size / MEGABYTE)

private fun Context.openInstallSettings() {
    try {
        val own = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri())
        startActivity(own)
    } catch (_: ActivityNotFoundException) {
        // Some phones only have the general screen.
        startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
    }
}
