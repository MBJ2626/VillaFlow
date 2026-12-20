package tn.villaflow.app.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.domain.ReceivedInvitation
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.SectionTitle
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.components.VillaOutlinedButton

@Composable
fun NameScreen(model: OnboardingViewModel = hiltViewModel()) {
    val submit by model.submit.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    val save = { model.saveName(name) }
    TitledScreen(stringResource(R.string.name_title), action = { SignOutAction(model::signOut) }) {
        Explanation(stringResource(R.string.name_explanation))
        FormField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.name_label),
            modifier = Modifier.semantics { contentType = ContentType.PersonFirstName },
            capitalization = KeyboardCapitalization.Words,
            onDone = save
        )
        ErrorMessage(submit.error)
        PrimaryButton(stringResource(R.string.name_continue), save, busy = submit.busy)
    }
}

/** No villa yet: accept an invitation, or create a villa. */
@Composable
fun VillaChoiceScreen(invitations: List<ReceivedInvitation>, model: OnboardingViewModel = hiltViewModel()) {
    val submit by model.submit.collectAsStateWithLifecycle()
    val invited = invitations.isNotEmpty()
    TitledScreen(
        stringResource(if (invited) R.string.join_title else R.string.create_title),
        action = { SignOutAction(model::signOut) }
    ) {
        ErrorMessage(submit.error)
        invitations.forEach { invitation ->
            SectionCard {
                SectionTitle(invitation.villaName)
                Explanation(stringResource(R.string.join_invited_by, invitation.inviterName))
                PrimaryButton(
                    stringResource(R.string.join_accept, invitation.villaName),
                    { model.accept(invitation.id) },
                    busy = submit.busy
                )
            }
        }
        if (!invited) {
            CreateVillaForm(submit.busy, model::createVilla)
            SectionCard {
                SectionTitle(stringResource(R.string.waiting_title))
                Explanation(stringResource(R.string.waiting_explanation))
                VillaOutlinedButton(
                    onClick = model::checkInvitations,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.waiting_check)) }
            }
        }
    }
}

@Composable
private fun CreateVillaForm(busy: Boolean, onCreate: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    val create = { onCreate(name, address) }
    Explanation(stringResource(R.string.create_explanation))
    FormField(
        value = name,
        onValueChange = { name = it },
        label = stringResource(R.string.villa_name_label),
        capitalization = KeyboardCapitalization.Words
    )
    FormField(
        value = address,
        onValueChange = { address = it },
        label = stringResource(R.string.villa_address_label),
        capitalization = KeyboardCapitalization.Words,
        onDone = create
    )
    PrimaryButton(stringResource(R.string.create_submit), create, busy = busy)
}

@Composable
private fun SignOutAction(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(R.string.sign_out)) }
}
