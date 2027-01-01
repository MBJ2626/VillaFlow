package tn.villaflow.app.domain

/** Everything the interface knows how to explain. The server codes are listed in docs/DATABASE.md. */
enum class AppError {
    NETWORK,
    SERVER_UNAVAILABLE,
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
    TITLE_REQUIRED,
    CATEGORY_REQUIRED,
    CATEGORY_INVALID,
    CATEGORIES_READ_ONLY,
    REASON_REQUIRED,
    INSUFFICIENT_CASH,
    NO_ACTIVE_MANAGER,
    ADVANCE_ALREADY_REIMBURSED,
    AMOUNT_BELOW_REIMBURSED,
    ADVANCE_INVALID,
    ALLOCATIONS_MISMATCH,
    ALLOCATION_EXCEEDS_REMAINING,
    AMOUNT_EXCEEDS_DUE,
    SAVED_DIFFERENTLY,
    VERSION_CONFLICT,
    ALREADY_VOIDED,
    QUANTITY_INVALID,
    UNIT_INVALID,
    UNIT_LOCKED,
    NAME_TAKEN,
    ALREADY_ARCHIVED,
    STOCK_INSUFFICIENT,

    /** Cancelling a purchase would take out of the stock products already used. */
    PURCHASE_STOCK_USED,
    LINES_REQUIRED,
    ITEM_REPEATED,
    ALREADY_LISTED,
    ALREADY_RECEIVED,
    STATE_INVALID,
    PRIORITY_INVALID,
    QUANTITY_UNCHANGED,
    MOVEMENT_NOT_REVERSIBLE,
    DATE_IN_FUTURE,
    NOT_FOUND,
    MANAGER_ONLY,
    CHECKIN_DATE_REQUIRED,
    CHECKIN_DATE_PAST,
    CHECKOUT_DATE_REQUIRED,
    CHECKOUT_BEFORE_CHECKIN,
    DATE_INVALID,
    TIME_INVALID,
    ZONE_REQUIRED,
    ZONE_EXISTS,
    PREPARATION_ALREADY_OPEN,
    PREPARATION_CLOSED,
    PREPARATION_NOT_CLOSED,
    REQUIRED_TASKS_LEFT,
    FLAG_REASON_INVALID,
    FILE_UNREADABLE,
    FILE_TOO_LARGE,
    NO_CAMERA,
    COMMENT_LOCKED,
    UPDATE_DAMAGED,
    UPDATE_NO_SPACE,
    UPDATE_REFUSED,
    UNKNOWN
}

/** Nobody said no: the same request may pass later. */
val AppError.isTemporary: Boolean
    get() =
        this == AppError.NETWORK || this == AppError.SERVER_UNAVAILABLE || this == AppError.NOT_AUTHENTICATED

class AppException(val error: AppError, cause: Throwable? = null) : Exception(error.name, cause)

/** For errors raised outside the repositories, which only throw [AppException]. */
fun Throwable.toAppError(): AppError = (this as? AppException)?.error ?: AppError.UNKNOWN
