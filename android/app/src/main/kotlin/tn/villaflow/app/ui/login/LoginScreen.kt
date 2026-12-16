package tn.villaflow.app.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tn.villaflow.app.R
import tn.villaflow.app.ui.components.CenteredColumn
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.FormField
import tn.villaflow.app.ui.components.PrimaryButton

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(model: LoginViewModel = hiltViewModel()) {
    val submit by model.submit.collectAsStateWithLifecycle()
    var login by rememberSaveable { mutableStateOf("") }
    // Not saved: a password must not be written to disk with the screen state.
    val password = remember { TextFieldState() }
    val signIn = { model.signIn(login, password.text.toString()) }

    Surface(Modifier.fillMaxSize()) {
        val sky =
            Brush.verticalGradient(
                0f to MaterialTheme.colorScheme.primaryContainer,
                0.5f to MaterialTheme.colorScheme.background
            )
        CenteredColumn(Modifier.background(sky).systemBarsPadding()) {
            Brand()
            // Leaves room for the fields and the error above the keyboard.
            if (!WindowInsets.isImeVisible) {
                Image(
                    painterResource(R.drawable.villa),
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
                )
            }
            FormField(
                value = login,
                onValueChange = { login = it },
                label = stringResource(R.string.login_label),
                modifier = Modifier.semantics { contentType = ContentType.Username },
                keyboardType = KeyboardType.Email
            )
            PasswordField(password, signIn)
            ErrorMessage(submit.error)
            PrimaryButton(stringResource(R.string.sign_in), signIn, busy = submit.busy)
            Explanation(stringResource(R.string.login_help))
        }
    }
}

@Composable
private fun Brand() {
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(painterResource(R.drawable.logo), contentDescription = null, Modifier.size(120.dp, 80.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = colorResource(R.color.logo_house))) { append("Villa") }
                withStyle(SpanStyle(color = colorResource(R.color.logo_wave))) { append("Flow") }
            },
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            stringResource(R.string.tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PasswordField(password: TextFieldState, onDone: () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = password,
        label = { Text(stringResource(R.string.password_label)) },
        shape = MaterialTheme.shapes.medium,
        textObfuscationMode =
        if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(stringResource(if (visible) R.string.password_hide else R.string.password_show))
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() },
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password }
    )
}
