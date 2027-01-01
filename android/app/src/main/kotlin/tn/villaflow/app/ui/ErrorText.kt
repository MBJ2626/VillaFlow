package tn.villaflow.app.ui

import androidx.annotation.StringRes
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError

@get:StringRes
val AppError.message: Int
    get() =
        when (this) {
            AppError.NETWORK -> R.string.error_network
            AppError.SERVER_UNAVAILABLE -> R.string.error_server_unavailable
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
            AppError.TITLE_REQUIRED -> R.string.error_title_required
            AppError.CATEGORY_REQUIRED -> R.string.error_category_required
            AppError.CATEGORY_INVALID -> R.string.error_category_invalid
            AppError.CATEGORIES_READ_ONLY -> R.string.error_categories_read_only
            AppError.REASON_REQUIRED -> R.string.error_reason_required
            AppError.INSUFFICIENT_CASH -> R.string.error_insufficient_cash
            AppError.NO_ACTIVE_MANAGER -> R.string.error_no_active_manager
            AppError.ADVANCE_ALREADY_REIMBURSED -> R.string.error_advance_already_reimbursed
            AppError.AMOUNT_BELOW_REIMBURSED -> R.string.error_amount_below_reimbursed
            AppError.ADVANCE_INVALID -> R.string.error_advance_invalid
            AppError.ALLOCATIONS_MISMATCH -> R.string.error_allocations_mismatch
            AppError.ALLOCATION_EXCEEDS_REMAINING -> R.string.error_allocation_exceeds_remaining
            AppError.AMOUNT_EXCEEDS_DUE -> R.string.error_amount_exceeds_due
            AppError.SAVED_DIFFERENTLY -> R.string.error_saved_differently
            AppError.VERSION_CONFLICT -> R.string.error_version_conflict
            AppError.ALREADY_VOIDED -> R.string.error_already_voided
            AppError.QUANTITY_INVALID -> R.string.error_quantity_invalid
            AppError.UNIT_INVALID -> R.string.error_unit_invalid
            AppError.UNIT_LOCKED -> R.string.error_unit_locked
            AppError.NAME_TAKEN -> R.string.error_name_taken
            AppError.ALREADY_ARCHIVED -> R.string.error_already_archived
            AppError.STOCK_INSUFFICIENT -> R.string.error_stock_insufficient
            AppError.PURCHASE_STOCK_USED -> R.string.error_purchase_stock_used
            AppError.LINES_REQUIRED -> R.string.error_lines_required
            AppError.ITEM_REPEATED -> R.string.error_item_repeated
            AppError.ALREADY_LISTED -> R.string.error_already_listed
            AppError.ALREADY_RECEIVED -> R.string.error_already_received
            AppError.STATE_INVALID -> R.string.error_state_invalid
            AppError.PRIORITY_INVALID -> R.string.error_priority_invalid
            AppError.QUANTITY_UNCHANGED -> R.string.error_quantity_unchanged
            AppError.MOVEMENT_NOT_REVERSIBLE -> R.string.error_movement_not_reversible
            AppError.DATE_IN_FUTURE -> R.string.error_date_in_future
            AppError.NOT_FOUND -> R.string.error_not_found
            AppError.MANAGER_ONLY -> R.string.error_manager_only
            AppError.CHECKIN_DATE_REQUIRED -> R.string.error_checkin_date_required
            AppError.CHECKIN_DATE_PAST -> R.string.error_checkin_date_past
            AppError.CHECKOUT_DATE_REQUIRED -> R.string.error_checkout_date_required
            AppError.CHECKOUT_BEFORE_CHECKIN -> R.string.error_checkout_before_checkin
            AppError.DATE_INVALID -> R.string.error_date_invalid
            AppError.TIME_INVALID -> R.string.error_time_invalid
            AppError.ZONE_REQUIRED -> R.string.error_zone_required
            AppError.ZONE_EXISTS -> R.string.error_zone_exists
            AppError.PREPARATION_ALREADY_OPEN -> R.string.error_preparation_already_open
            AppError.PREPARATION_CLOSED -> R.string.error_preparation_closed
            AppError.PREPARATION_NOT_CLOSED -> R.string.error_preparation_not_closed
            AppError.REQUIRED_TASKS_LEFT -> R.string.error_required_tasks_left
            AppError.FLAG_REASON_INVALID -> R.string.error_flag_reason_invalid
            AppError.FILE_UNREADABLE -> R.string.error_file_unreadable
            AppError.FILE_TOO_LARGE -> R.string.error_file_too_large
            AppError.NO_CAMERA -> R.string.error_no_camera
            AppError.COMMENT_LOCKED -> R.string.error_comment_locked
            AppError.UPDATE_DAMAGED -> R.string.error_update_damaged
            AppError.UPDATE_NO_SPACE -> R.string.error_update_no_space
            AppError.UPDATE_REFUSED -> R.string.error_update_refused
            AppError.UNKNOWN -> R.string.error_unknown
        }
