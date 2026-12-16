package tn.villaflow.app.ui.login

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.AuthRepository
import tn.villaflow.app.domain.accountEmail
import tn.villaflow.app.ui.SubmitViewModel

@HiltViewModel
class LoginViewModel @Inject constructor(private val auth: AuthRepository) : SubmitViewModel() {
    fun signIn(typedLogin: String, password: String) {
        val email = accountEmail(typedLogin) ?: return reject(AppError.EMAIL_INVALID)
        if (password.isEmpty()) return reject(AppError.PASSWORD_REQUIRED)
        send { auth.signIn(email, password) }
    }
}
