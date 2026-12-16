package tn.villaflow.app.ui.expenses

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tn.villaflow.app.R
import tn.villaflow.app.domain.Category
import tn.villaflow.app.domain.FundingSource
import tn.villaflow.app.domain.PaymentMethod
import tn.villaflow.app.ui.theme.Tones

/** A source is always a colour, an icon and a label together. */
enum class SourceVisual(@param:StringRes val label: Int, @param:DrawableRes val icon: Int, val tone: Tones) {
    CASHBOX(R.string.source_cashbox, R.drawable.ic_wallet, Tones.GREEN),
    MANAGER_PERSONAL(R.string.source_manager, R.drawable.ic_person, Tones.ORANGE),
    OWNER_DIRECT(R.string.source_owner, R.drawable.ic_bank, Tones.VIOLET)
}

val FundingSource.visual: SourceVisual get() = SourceVisual.valueOf(name)

@get:StringRes
val PaymentMethod.label: Int
    get() =
        when (this) {
            PaymentMethod.CASH -> R.string.payment_cash
            PaymentMethod.CARD -> R.string.payment_card
            PaymentMethod.TRANSFER -> R.string.payment_transfer
            PaymentMethod.CHECK -> R.string.payment_check
            PaymentMethod.OTHER -> R.string.payment_other
        }

/** [key] is what the database stores. */
enum class CategoryIcon(
    val key: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val tone: Tones
) {
    DROP("drop", R.string.icon_drop, R.drawable.ic_drop, Tones.BLUE),
    BOLT("bolt", R.string.icon_bolt, R.drawable.ic_bolt, Tones.AMBER),
    WRENCH("wrench", R.string.icon_wrench, R.drawable.ic_wrench, Tones.TEAL),
    LEAF("leaf", R.string.icon_leaf, R.drawable.ic_leaf, Tones.GREEN),
    BROOM("broom", R.string.icon_broom, R.drawable.ic_broom, Tones.BLUE),
    CART("cart", R.string.icon_cart, R.drawable.ic_cart, Tones.AMBER),
    SOFA("sofa", R.string.icon_sofa, R.drawable.ic_sofa, Tones.TEAL),
    GROUP("group", R.string.icon_group, R.drawable.ic_group, Tones.BLUE),
    WIFI("wifi", R.string.icon_wifi, R.drawable.ic_wifi, Tones.TEAL),
    DOCUMENT("document", R.string.icon_document, R.drawable.ic_document, Tones.BLUE),
    LABEL("label", R.string.icon_label, R.drawable.ic_label, Tones.BLUE)
}

// The categories created with a villa have no icon in the database.
private val initialIcons =
    mapOf(
        "Eau et électricité" to CategoryIcon.BOLT,
        "Entretien et réparations" to CategoryIcon.WRENCH,
        "Piscine" to CategoryIcon.DROP,
        "Jardinage et extérieurs" to CategoryIcon.LEAF,
        "Nettoyage et ménage" to CategoryIcon.BROOM,
        "Produits et consommables" to CategoryIcon.CART,
        "Équipement et mobilier" to CategoryIcon.SOFA,
        "Personnel et services" to CategoryIcon.GROUP,
        "Internet et abonnements" to CategoryIcon.WIFI,
        "Taxes et frais administratifs" to CategoryIcon.DOCUMENT
    )

val Category?.visual: CategoryIcon
    get() =
        CategoryIcon.entries.firstOrNull { it.key == this?.icon } ?: initialIcons[this?.name]
            ?: CategoryIcon.LABEL

@Composable
fun CategoryTile(icon: CategoryIcon, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val tone = icon.tone.current
    Box(
        modifier.size(size).background(tone.container, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon.icon),
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun SourceBadge(source: FundingSource) {
    val tone = source.visual.tone.current
    Row(
        Modifier
            .background(tone.container, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painterResource(source.visual.icon),
            contentDescription = null,
            tint = tone.content,
            modifier = Modifier.size(14.dp)
        )
        Text(
            stringResource(source.visual.label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = tone.content
        )
    }
}
