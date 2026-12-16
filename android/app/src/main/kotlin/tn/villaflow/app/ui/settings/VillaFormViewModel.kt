package tn.villaflow.app.ui.settings

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.Villa
import tn.villaflow.app.domain.VillaRepository
import tn.villaflow.app.domain.accountEmail
import tn.villaflow.app.domain.parseAmount
import tn.villaflow.app.ui.SubmitViewModel

/** The owner's forms: opening balance, invitation, villa settings. */
@HiltViewModel
class VillaFormViewModel @Inject constructor(
    private val villas: VillaRepository,
    private val session: SessionStore,
    private val sync: Synchronizer,
    private val clock: Clock,
    private val saved: SavedStateHandle
) : SubmitViewModel() {
    fun openCashbox(typedAmount: String) {
        val villa = villa() ?: return
        val amount =
            parseAmount(typedAmount)?.takeIf { it.signum() > 0 } ?: return reject(AppError.AMOUNT_INVALID)
        // Same amount, same id: a resend is harmless. A new amount gets a new id, so that the server
        // refuses it if the first one did arrive, instead of silently keeping the first.
        val key = "openCashbox ${amount.stripTrailingZeros().toPlainString()}"
        val operationId = saved[key] ?: UUID.randomUUID().toString().also { saved[key] = it }
        send {
            villas.openCashbox(villa.id, amount, LocalDate.now(clock), operationId)
            sync.refresh()
        }
    }

    fun invite(typedLogin: String) {
        val villa = villa() ?: return
        val email = accountEmail(typedLogin) ?: return reject(AppError.EMAIL_INVALID)
        send {
            villas.invite(villa.id, email)
            sync.refresh()
        }
    }

    fun updateVilla(name: String, address: String, typedThreshold: String) {
        val villa = villa() ?: return
        if (name.isBlank()) return reject(AppError.NAME_REQUIRED)
        val threshold = parseAmount(typedThreshold) ?: return reject(AppError.AMOUNT_INVALID)
        send {
            villas.updateVilla(
                villa.copy(
                    name = name.trim(),
                    address = address.trim().ifEmpty { null },
                    lowCashThreshold = threshold
                )
            )
            session.refresh()
        }
    }

    private fun villa(): Villa? = (session.state.value as? SessionState.Ready)?.villa
}
