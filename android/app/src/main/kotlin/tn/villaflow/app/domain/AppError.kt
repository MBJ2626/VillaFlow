package tn.villaflow.app.domain

/** Everything the interface knows how to explain. The server codes are listed in docs/DATABASE.md. */
enum class AppError {
    NETWORK,
    CREDENTIALS_INVALID,
    PASSWORD_REQUIRED,
    TOO_MANY_ATTEMPTS,
    EMAIL_INVALID,
    NOT_AUTHENTICATED,
    NOT_A_MEMBER,
    OWNER_ONLY,
    NAME_REQUIRED,
    AMOUNT_INVALID,
    OPENING_BALANCE_EXISTS,
    ALREADY_A_MEMBER,
    MANAGER_ALREADY_ACTIVE,
    MEMBER_NOT_FOUND,
    INVITATION_NOT_FOUND,
    INVITATION_NOT_PENDING,
    INVITATION_EXPIRED,
    UNKNOWN
}

class AppException(val error: AppError, cause: Throwable? = null) : Exception(error.name, cause)

/** For errors raised outside the repositories, which only throw [AppException]. */
fun Throwable.toAppError(): AppError = (this as? AppException)?.error ?: AppError.UNKNOWN
