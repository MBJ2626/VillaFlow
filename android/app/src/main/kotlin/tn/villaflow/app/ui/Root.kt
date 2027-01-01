package tn.villaflow.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tn.villaflow.app.R
import tn.villaflow.app.domain.AppError
import tn.villaflow.app.domain.CashMovement
import tn.villaflow.app.domain.ListedOperation
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.NewOperation
import tn.villaflow.app.domain.NotificationSubject
import tn.villaflow.app.domain.OperationRef
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
import tn.villaflow.app.domain.StockMovementKind
import tn.villaflow.app.domain.SyncState
import tn.villaflow.app.domain.SyncStatus
import tn.villaflow.app.ui.advances.AdvancesScreen
import tn.villaflow.app.ui.advances.ReimbursementDetailScreen
import tn.villaflow.app.ui.advances.ReimbursementFormScreen
import tn.villaflow.app.ui.cash.CashFormScreen
import tn.villaflow.app.ui.cash.CashScreen
import tn.villaflow.app.ui.cash.MovementDetailScreen
import tn.villaflow.app.ui.categories.CategoriesScreen
import tn.villaflow.app.ui.components.ErrorMessage
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.PrimaryButton
import tn.villaflow.app.ui.components.TitledScreen
import tn.villaflow.app.ui.expenses.ExpenseDetailScreen
import tn.villaflow.app.ui.expenses.ExpenseFormScreen
import tn.villaflow.app.ui.expenses.ExpenseListScreen
import tn.villaflow.app.ui.history.HistoryScreen
import tn.villaflow.app.ui.home.HomeActions
import tn.villaflow.app.ui.home.HomeScreen
import tn.villaflow.app.ui.login.LoginScreen
import tn.villaflow.app.ui.notifications.NotificationSettingsScreen
import tn.villaflow.app.ui.notifications.NotificationsScreen
import tn.villaflow.app.ui.onboarding.NameScreen
import tn.villaflow.app.ui.onboarding.VillaChoiceScreen
import tn.villaflow.app.ui.preparation.PrepBoardScreen
import tn.villaflow.app.ui.preparation.PrepChecklistScreen
import tn.villaflow.app.ui.preparation.PrepFormScreen
import tn.villaflow.app.ui.preparation.PrepPastScreen
import tn.villaflow.app.ui.preparation.PrepZoneScreen
import tn.villaflow.app.ui.reports.ReportsScreen
import tn.villaflow.app.ui.settings.EditVillaScreen
import tn.villaflow.app.ui.settings.InviteScreen
import tn.villaflow.app.ui.settings.OpeningBalanceScreen
import tn.villaflow.app.ui.settings.SettingsScreen
import tn.villaflow.app.ui.stocks.ShoppingListScreen
import tn.villaflow.app.ui.stocks.StockBadgeViewModel
import tn.villaflow.app.ui.stocks.StockCatalogScreen
import tn.villaflow.app.ui.stocks.StockCountScreen
import tn.villaflow.app.ui.stocks.StockItemDetailScreen
import tn.villaflow.app.ui.stocks.StockItemFormScreen
import tn.villaflow.app.ui.stocks.StockMovementFormScreen
import tn.villaflow.app.ui.stocks.StockMovementsScreen
import tn.villaflow.app.ui.stocks.StockReceptionScreen
import tn.villaflow.app.ui.stocks.StocksScreen
import tn.villaflow.app.ui.sync.SyncScreen
import tn.villaflow.app.ui.sync.SyncStrip
import tn.villaflow.app.ui.sync.SyncViewModel
import tn.villaflow.app.ui.theme.OutlineWidth
import tn.villaflow.app.ui.theme.VillaTheme
import tn.villaflow.app.ui.update.UpdateDialog

/** The session alone decides which part of the app is visible. */
@Composable
fun Root(
    session: SessionStore,
    tapped: NotificationSubject?,
    onTappedOpened: () -> Unit,
    onSignOut: () -> Unit
) {
    val state by session.state.collectAsStateWithLifecycle()
    when (val current = state) {
        SessionState.Loading -> LoadingScreen()
        SessionState.SignedOut -> LoginScreen()
        SessionState.NeedsName -> NameScreen()
        is SessionState.NeedsVilla -> VillaChoiceScreen(current.invitations)
        is SessionState.Ready -> VillaNavigation(current, tapped, onTappedOpened)
        is SessionState.Failed -> FailedScreen(current.error, session::refresh, onSignOut)
    }
    // A new version may be what repairs a villa that no longer opens.
    if (state is SessionState.NeedsName || state is SessionState.NeedsVilla || state is SessionState.Failed) {
        UpdateDialog(connected = true)
    }
}

@Composable
private fun LoadingScreen() {
    Surface(Modifier.fillMaxSize()) { Box(contentAlignment = Alignment.Center) { LoadingRow() } }
}

@Composable
private fun FailedScreen(error: AppError, onRetry: () -> Unit, onSignOut: () -> Unit) {
    TitledScreen(
        stringResource(R.string.app_name),
        action = { TextButton(onClick = onSignOut) { Text(stringResource(R.string.sign_out)) } }
    ) {
        ErrorMessage(error)
        PrimaryButton(stringResource(R.string.retry), onRetry)
    }
}

@Serializable private data object Home

@Serializable private data object Expenses

@Serializable private data object Cash

@Serializable private data object Advances

@Serializable private data object Stocks

@Serializable private data object History

@Serializable private data class StockItemDetail(val itemId: String)

/** A new product without an id, an edit with one. */
@Serializable private data class StockItemEdit(val itemId: String? = null, val preset: String? = null)

@Serializable private data object StockCatalog

@Serializable private data class ShoppingList(val lineId: String? = null)

/** A new movement for [itemId], or the correction of a refused one. */
@Serializable private data class StockMovementEdit(
    val itemId: String? = null,
    val kind: String? = null,
    val queuedId: String? = null
)

@Serializable private data class StockMovements(val itemId: String)

/** A new quick inventory, or the correction of a refused one. */
@Serializable private data class StockCount(val queuedId: String? = null)

/** The products of an expense already entered, or the correction of a refused reception. */
@Serializable
private data class StockReceptionEdit(val expenseId: String? = null, val queuedId: String? = null)

/** One preparation, by its id or by the id of one of its tasks; with neither, the one in progress. */
@Serializable private data class PrepBoard(val sessionId: String? = null, val taskId: String? = null)

@Serializable private data class PrepZone(val sessionId: String, val zone: String)

/** A new preparation without an id, a change of its arrival with one. */
@Serializable private data class PrepEdit(val sessionId: String? = null)

@Serializable private data object PrepPast

@Serializable private data object PrepChecklist

@Serializable private data object Settings

@Serializable private data object EditVilla

@Serializable private data object OpeningBalance

@Serializable private data object Invite

@Serializable private data object Categories

@Serializable private data object Sync

@Serializable private data object Notifications

@Serializable private data object NotificationSettings

/** Of this month without [month], written as 2026-11. */
@Serializable private data class Reports(val month: String? = null)

@Serializable private data class ExpenseDetail(val expenseId: String)

/** A new expense without an id, an edit with one. [queuedId] is one the server refused. */
@Serializable
private data class ExpenseEdit(
    val expenseId: String? = null,
    val queuedId: String? = null,
    /** A purchase that starts with this product. */
    val stockItemId: String? = null,
    /** A purchase of the lines ticked on the shopping list. */
    val fromShopping: Boolean = false
)

/** A new movement of this type without an id, an edit with one. */
@Serializable
private data class MovementEdit(
    val movementId: String? = null,
    val type: String = MovementType.TOP_UP.name,
    val queuedId: String? = null
)

@Serializable private data class MovementDetail(val movementId: String)

@Serializable
private data class ReimbursementEdit(val reimbursementId: String? = null, val queuedId: String? = null)

@Serializable private data class ReimbursementDetail(val reimbursementId: String)

private enum class Tab(val route: Any, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    HOME(Home, R.string.tab_home, R.drawable.ic_home),
    EXPENSES(Expenses, R.string.tab_expenses, R.drawable.ic_receipt),
    CASH(Cash, R.string.tab_cash, R.drawable.ic_wallet),
    ADVANCES(Advances, R.string.tab_advances, R.drawable.ic_person),
    STOCKS(Stocks, R.string.tab_stocks, R.drawable.ic_inventory)
}

@Composable
private fun VillaNavigation(
    session: SessionState.Ready,
    tapped: NotificationSubject?,
    onTappedOpened: () -> Unit,
    model: SyncViewModel = hiltViewModel(),
    moneyModel: MoneyViewModel = hiltViewModel()
) {
    val sync by model.state.collectAsStateWithLifecycle()
    val shown by moneyModel.state.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val money = remember(resources, shown) { MoneyText(resources, shown.currency, shown.rate) }
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    val selected = Tab.entries.firstOrNull { entry?.destination?.hasRoute(it.route::class) == true }
    val messages = remember { SnackbarHostState() }
    Scaffold(
        // Above the add button, which stays usable.
        snackbarHost = { SnackbarHost(messages, Modifier.padding(bottom = 72.dp)) },
        bottomBar = {
            if (selected != null) {
                Column {
                    // The home screen says it next to its title.
                    if (selected != Tab.HOME) SyncStrip(sync.sync) { navigation.open(Sync) }
                    TabBar(selected, onSelect = { navigation.openTab(it) })
                }
            }
        },
        contentWindowInsets = WindowInsets(0)
    ) { insets ->
        CompositionLocalProvider(LocalMoney provides money) {
            VillaNavHost(navigation, session, sync.sync, insets, messages)
        }
    }
    UpdateDialog(connected = sync.sync.status == SyncStatus.UP_TO_DATE)
    // Once the graph exists.
    LaunchedEffect(tapped) {
        if (tapped != null) {
            navigation.open(tapped)
            onTappedOpened()
        }
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit, badge: StockBadgeViewModel = hiltViewModel()) {
    val alerts by badge.count.collectAsStateWithLifecycle()
    val villa = VillaTheme.colors
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column {
            HorizontalDivider(thickness = OutlineWidth, color = villa.ink)
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .selectableGroup()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Tab.entries.forEach { tab ->
                    TabItem(tab, tab == selected, if (tab == Tab.STOCKS) alerts else 0, Modifier.weight(1f)) {
                        onSelect(tab)
                    }
                }
            }
        }
    }
}

/** The tab shown sits in the sun yellow, framed in ink, as on the boards. */
@Composable
private fun TabItem(tab: Tab, selected: Boolean, alerts: Int, modifier: Modifier, onClick: () -> Unit) {
    val villa = VillaTheme.colors
    val shape = MaterialTheme.shapes.medium
    val content = if (selected) villa.onSun else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.background(
                        villa.sun
                    ).border(OutlineWidth, villa.ink, shape)
                } else {
                    Modifier
                }
            )
            .selectable(selected, role = SemanticsRole.Tab, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        if (alerts > 0) {
            val described = pluralStringResource(R.plurals.stocks_badge, alerts, alerts)
            BadgedBox(
                badge = {
                    Badge(Modifier.semantics { contentDescription = described }) { Text(alerts.toString()) }
                }
            ) { Icon(painterResource(tab.icon), contentDescription = null, tint = content) }
        } else {
            Icon(painterResource(tab.icon), contentDescription = null, tint = content)
        }
        Text(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun VillaNavHost(
    navigation: NavHostController,
    session: SessionState.Ready,
    sync: SyncState,
    insets: PaddingValues,
    messages: SnackbarHostState
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val close: () -> Unit = { navigation.popBackStack() }
    val saved: (Int?, Boolean) -> Unit = { added, sent ->
        close()
        val message = if (sent) added else R.string.saved_offline
        if (message != null) scope.launch { messages.showSnackbar(resources.getString(message)) }
    }
    val isOwner = session.me.role == Role.OWNER
    NavHost(navigation, startDestination = Home, Modifier.padding(insets).consumeWindowInsets(insets)) {
        composable<Home> {
            HomeScreen(
                session,
                sync,
                HomeActions(
                    onNotifications = dropUnlessResumed { navigation.navigate(Notifications) },
                    onReports = dropUnlessResumed { navigation.navigate(Reports()) },
                    onSettings = dropUnlessResumed { navigation.navigate(Settings) },
                    onSync = dropUnlessResumed { navigation.navigate(Sync) },
                    onOpenCashbox = dropUnlessResumed { navigation.navigate(OpeningBalance) },
                    onInvite = dropUnlessResumed { navigation.navigate(Invite) },
                    onAddExpense = dropUnlessResumed { navigation.navigate(ExpenseEdit()) },
                    onCash = { navigation.openTab(Tab.CASH) },
                    onAdvances = { navigation.openTab(Tab.ADVANCES) },
                    onHistory = dropUnlessResumed { navigation.navigate(History) },
                    onOpen = { navigation.open(it.detail()) },
                    onPreparation = { navigation.open(PrepBoard(it)) },
                    onNewPreparation = dropUnlessResumed { navigation.navigate(PrepEdit()) },
                    onPastPreparations = dropUnlessResumed { navigation.navigate(PrepPast) },
                    onStocks = { navigation.openTab(Tab.STOCKS) },
                    onShopping = dropUnlessResumed { navigation.navigate(ShoppingList()) },
                    onReimburse = dropUnlessResumed { navigation.navigate(ReimbursementEdit()) },
                    onTopUp = dropUnlessResumed { navigation.navigate(MovementEdit()) }
                )
            )
        }
        preparation(navigation, close)
        composable<Expenses> {
            ExpenseListScreen(
                onAdd = dropUnlessResumed { navigation.navigate(ExpenseEdit()) },
                onOpen = { navigation.open(ExpenseDetail(it)) }
            )
        }
        composable<ExpenseDetail> { entry ->
            val id = entry.toRoute<ExpenseDetail>().expenseId
            ExpenseDetailScreen(
                onBack = dropUnlessResumed(block = close),
                onEdit = dropUnlessResumed { navigation.navigate(ExpenseEdit(id)) },
                onReceive = dropUnlessResumed { navigation.navigate(StockReceptionEdit(expenseId = id)) }
            )
        }
        composable<StockReceptionEdit> {
            StockReceptionScreen(onClose = close, onSaved = { sent -> saved(R.string.reception_saved, sent) })
        }
        composable<ExpenseEdit> { entry ->
            val isNew = entry.toRoute<ExpenseEdit>().expenseId == null
            ExpenseFormScreen(onClose = close, onSaved = {
                saved(R.string.expense_added.takeIf { isNew }, it)
            })
        }
        composable<Categories> { CategoriesScreen(session, dropUnlessResumed(block = close)) }
        cashAndAdvances(navigation, close, saved)
        notificationsAndReports(navigation, close)
        composable<Stocks> {
            StocksScreen(
                onAdd = dropUnlessResumed { navigation.navigate(StockCatalog) },
                onOpen = { navigation.open(StockItemDetail(it)) },
                onPurchase = dropUnlessResumed { navigation.navigate(ExpenseEdit()) },
                onShopping = dropUnlessResumed { navigation.navigate(ShoppingList()) },
                onCount = dropUnlessResumed { navigation.navigate(StockCount()) }
            )
        }
        composable<StockCount> {
            StockCountScreen(onClose = close, onSaved = { sent -> saved(R.string.stock_count_saved, sent) })
        }
        composable<ShoppingList> { entry ->
            ShoppingListScreen(
                onBack = dropUnlessResumed(block = close),
                onRecord = dropUnlessResumed { navigation.navigate(ExpenseEdit(fromShopping = true)) },
                openLine = entry.toRoute<ShoppingList>().lineId
            )
        }
        composable<StockItemDetail> { entry ->
            val id = entry.toRoute<StockItemDetail>().itemId
            StockItemDetailScreen(
                onBack = dropUnlessResumed(block = close),
                onEdit = dropUnlessResumed { navigation.navigate(StockItemEdit(id)) },
                onMove = { kind: StockMovementKind -> navigation.navigate(StockMovementEdit(id, kind.name)) },
                onAllMovements = dropUnlessResumed { navigation.navigate(StockMovements(id)) }
            )
        }
        composable<StockMovementEdit> {
            StockMovementFormScreen(
                onClose = close,
                onSaved = { sent -> saved(R.string.stock_movement_saved, sent) },
                onPurchase = { itemId ->
                    navigation.popBackStack()
                    navigation.navigate(ExpenseEdit(stockItemId = itemId))
                }
            )
        }
        composable<StockMovements> {
            StockMovementsScreen(onBack = dropUnlessResumed(block = close), onReversed = {
                scope.launch { messages.showSnackbar(resources.getString(R.string.stock_reversed_done)) }
            })
        }
        composable<StockCatalog> {
            StockCatalogScreen(
                onBack = dropUnlessResumed(block = close),
                onPick = { navigation.navigate(StockItemEdit(preset = it)) },
                onManual = dropUnlessResumed { navigation.navigate(StockItemEdit()) }
            )
        }
        composable<StockItemEdit> {
            StockItemFormScreen(onClose = close, onSaved = { isNew ->
                close()
                if (isNew) scope.launch { messages.showSnackbar(resources.getString(R.string.stocks_added)) }
            })
        }
        composable<History> {
            HistoryScreen(
                onBack = dropUnlessResumed(block = close),
                onOpen = { navigation.open(it.detail()) },
                onOpenProduct = { navigation.open(StockItemDetail(it)) },
                onOpenExpense = { navigation.open(ExpenseDetail(it)) },
                onOpenShopping = { navigation.open(ShoppingList()) },
                onOpenPreparation = { navigation.open(PrepBoard(it)) }
            )
        }
        composable<Sync> {
            SyncScreen(
                onBack = dropUnlessResumed(block = close),
                onEdit = { navigation.open(it.correction()) }
            )
        }
        composable<Settings> {
            SettingsScreen(
                session,
                onBack = dropUnlessResumed(block = close),
                onEditVilla = dropUnlessResumed { navigation.navigate(EditVilla) },
                onInvite = dropUnlessResumed { navigation.navigate(Invite) },
                onCategories = dropUnlessResumed { navigation.navigate(Categories) },
                onNotifications = dropUnlessResumed { navigation.navigate(NotificationSettings) },
                onHistory = dropUnlessResumed { navigation.navigate(History) },
                onPrepChecklist = dropUnlessResumed { navigation.navigate(PrepChecklist) }
            )
        }
        if (isOwner) {
            composable<EditVilla> { EditVillaScreen(session.villa, dropUnlessResumed(block = close)) }
            composable<OpeningBalance> { OpeningBalanceScreen(dropUnlessResumed(block = close)) }
            composable<Invite> { InviteScreen(dropUnlessResumed(block = close)) }
        }
    }
}

/** [onSaved] closes the form and shows a message, if any. */
private fun NavGraphBuilder.cashAndAdvances(
    navigation: NavHostController,
    close: () -> Unit,
    onSaved: (Int?, Boolean) -> Unit
) {
    composable<Cash> {
        CashScreen(
            onAdd = { navigation.open(MovementEdit(type = it.name)) },
            onOpen = { navigation.open(it.detail()) }
        )
    }
    composable<MovementDetail> { entry ->
        val id = entry.toRoute<MovementDetail>().movementId
        MovementDetailScreen(
            onBack = dropUnlessResumed(block = close),
            onEdit = dropUnlessResumed { navigation.navigate(MovementEdit(id)) }
        )
    }
    composable<MovementEdit> { entry ->
        val isNew = entry.toRoute<MovementEdit>().movementId == null
        CashFormScreen(onClose = close, onSaved = { onSaved(R.string.movement_added.takeIf { isNew }, it) })
    }
    composable<Advances> {
        AdvancesScreen(
            onReimburse = dropUnlessResumed { navigation.navigate(ReimbursementEdit()) },
            onOpenExpense = { navigation.open(ExpenseDetail(it)) },
            onOpenReimbursement = { navigation.open(ReimbursementDetail(it)) }
        )
    }
    composable<ReimbursementDetail> { entry ->
        val id = entry.toRoute<ReimbursementDetail>().reimbursementId
        ReimbursementDetailScreen(
            onBack = dropUnlessResumed(block = close),
            onEdit = dropUnlessResumed { navigation.navigate(ReimbursementEdit(id)) },
            onOpenExpense = { navigation.open(ExpenseDetail(it)) }
        )
    }
    composable<ReimbursementEdit> { entry ->
        val isNew = entry.toRoute<ReimbursementEdit>().reimbursementId == null
        ReimbursementFormScreen(
            onClose = close,
            onSaved = { onSaved(R.string.reimbursement_added.takeIf { isNew }, it) }
        )
    }
}

private fun NavGraphBuilder.preparation(navigation: NavHostController, close: () -> Unit) {
    composable<PrepBoard> {
        PrepBoardScreen(
            onBack = dropUnlessResumed(block = close),
            onZone = { session, zone -> navigation.open(PrepZone(session, zone)) },
            onEdit = { navigation.open(PrepEdit(it)) }
        )
    }
    composable<PrepZone> {
        PrepZoneScreen(
            onBack = dropUnlessResumed(block = close),
            onProduct = { navigation.open(StockItemDetail(it)) },
            onShoppingLine = { navigation.open(ShoppingList(it)) },
            // The next room takes the place of this one: Back returns to the board.
            onZone = { session, zone ->
                navigation.navigate(PrepZone(session, zone)) {
                    popUpTo<PrepZone> { inclusive = true }
                }
            }
        )
    }
    composable<PrepEdit> {
        PrepFormScreen(onClose = close, onSaved = { started ->
            close()
            if (started != null) navigation.open(PrepBoard(started))
        })
    }
    composable<PrepChecklist> {
        PrepChecklistScreen(onBack = dropUnlessResumed(block = close), onProduct = {
            navigation.open(StockItemDetail(it))
        })
    }
    composable<PrepPast> {
        PrepPastScreen(onBack = dropUnlessResumed(block = close), onOpen = { navigation.open(PrepBoard(it)) })
    }
}

private fun NavGraphBuilder.notificationsAndReports(navigation: NavHostController, close: () -> Unit) {
    composable<Notifications> {
        NotificationsScreen(
            onBack = dropUnlessResumed(block = close),
            onSettings = dropUnlessResumed { navigation.navigate(NotificationSettings) },
            onOpen = { navigation.open(it) }
        )
    }
    composable<NotificationSettings> { NotificationSettingsScreen(dropUnlessResumed(block = close)) }
    composable<Reports> {
        ReportsScreen(
            onBack = dropUnlessResumed(block = close),
            onOpen = { navigation.open(it.detail()) },
            onOpenMovement = { navigation.open(it.detail()) }
        )
    }
}

private fun NavHostController.open(subject: NotificationSubject) = when (subject) {
    NotificationSubject.OfCashbox -> openTab(Tab.CASH)
    NotificationSubject.OfRestock -> openTab(Tab.STOCKS)
    is NotificationSubject.OfProduct -> open(StockItemDetail(subject.itemId))
    is NotificationSubject.OfMonth -> open(Reports(subject.month.toString()))
    is NotificationSubject.OfOperation -> open(subject.operation.detail())
    is NotificationSubject.OfPreparation -> open(PrepBoard(subject.prep.sessionId, subject.prep.taskId))
}

/** A second tap on the same row does not open it twice. */
private fun NavHostController.open(route: Any) = navigate(route) { launchSingleTop = true }

private fun ListedOperation.detail(): Any = when (this) {
    is ListedOperation.OfExpense -> ExpenseDetail(id)
    is ListedOperation.OfMovement -> MovementDetail(id)
    is ListedOperation.OfReimbursement -> ReimbursementDetail(id)
}

private fun OperationRef.detail(): Any = when (type) {
    OperationType.EXPENSE -> ExpenseDetail(id)
    OperationType.CASHBOX_TRANSACTION -> MovementDetail(id)
    OperationType.REIMBURSEMENT -> ReimbursementDetail(id)
}

/** A movement made by another operation opens that operation. */
private fun CashMovement.detail(): Any =
    (origin ?: OperationRef(OperationType.CASHBOX_TRANSACTION, id)).detail()

/** The form of a refused operation, as it was filled in. */
private fun NewOperation.correction(): Any = when (this) {
    is NewOperation.OfExpense -> ExpenseEdit(queuedId = operationId)
    is NewOperation.OfStockReception -> StockReceptionEdit(queuedId = operationId)
    is NewOperation.OfMovement -> MovementEdit(queuedId = operationId)
    is NewOperation.OfReimbursement -> ReimbursementEdit(queuedId = operationId)
    is NewOperation.OfStockMovement -> StockMovementEdit(queuedId = operationId)
    is NewOperation.OfStockCount -> StockCount(queuedId = operationId)
    // Nothing to correct in a line: the list shows why it is missing.
    is NewOperation.OfShoppingItem -> ShoppingList()
}

/** Keeps one copy of each tab; Back returns to the home tab, then leaves the app. */
private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
