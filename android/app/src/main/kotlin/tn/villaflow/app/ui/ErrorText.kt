package tn.villaflow.app.ui

import androidx.annotation.StringRes
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError

@get:StringRes
val AppError.message: Int
    get() =
        when (this) {
            AppError.NETWORK -> R.string.error_network
            AppError.CREDENTIALS_INVALID -> R.string.error_credentials_invalid
            AppError.PASSWORD_REQUIRED -> R.string.error_password_required
            AppError.TOO_MANY_ATTEMPTS -> R.string.error_too_many_attempts
            AppError.EMAIL_INVALID -> R.string.error_login_invalid
            AppError.NOT_AUTHENTICATED -> R.string.error_not_authenticated
            AppError.NOT_A_MEMBER -> R.string.error_not_a_member
            AppError.OWNER_ONLY -> R.string.error_owner_only
            AppError.NAME_REQUIRED -> R.string.error_name_required
            AppError.AMOUNT_INVALID -> R.string.error_amount_invalid
            AppError.OPENING_BALANCE_EXISTS -> R.string.error_opening_balance_exists
            AppError.ALREADY_A_MEMBER -> R.string.error_already_a_member
            AppError.MANAGER_ALREADY_ACTIVE -> R.string.error_manager_already_active
            AppError.MEMBER_NOT_FOUND -> R.string.error_member_not_found
            AppError.INVITATION_NOT_FOUND, AppError.INVITATION_NOT_PENDING -> R.string.error_invitation_gone
            AppError.INVITATION_EXPIRED -> R.string.error_invitation_expired
            AppError.UNKNOWN -> R.string.error_unknown
        }
