package tn.villaflow.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import tn.villaflow.app.domain.MovementType
import tn.villaflow.app.domain.OperationType
import tn.villaflow.app.domain.Role
import tn.villaflow.app.domain.SessionState
import tn.villaflow.app.domain.SessionStore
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
import tn.villaflow.app.ui.home.HomeScreen
import tn.villaflow.app.ui.home.UpcomingScreen
import tn.villaflow.app.ui.login.LoginScreen
import tn.villaflow.app.ui.onboarding.NameScreen
import tn.villaflow.app.ui.onboarding.VillaChoiceScreen
import tn.villaflow.app.ui.settings.EditVillaScreen
import tn.villaflow.app.ui.settings.InviteScreen
import tn.villaflow.app.ui.settings.OpeningBalanceScreen
import tn.villaflow.app.ui.settings.SettingsScreen

/** The session alone decides which part of the app is visible. */
@Composable
fun Root(session: SessionStore, onSignOut: () -> Unit) {
    val state by session.state.collectAsStateWithLifecycle()
    when (val current = state) {
        SessionState.Loading -> LoadingScreen()
        SessionState.SignedOut -> LoginScreen()
        SessionState.NeedsName -> NameScreen()
        is SessionState.NeedsVilla -> VillaChoiceScreen(current.invitations)
        is SessionState.Ready -> VillaNavigation(current)
        is SessionState.Failed -> FailedScreen(current.error, session::refresh, onSignOut)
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

@Serializable private data object History

@Serializable private data object Settings

@Serializable private data object EditVilla

@Serializable private data object OpeningBalance

@Serializable private data object Invite

@Serializable private data object Categories

@Serializable private data class ExpenseDetail(val expenseId: String)

/** A new expense without an id, an edit with one. */
@Serializable private data class ExpenseEdit(val expenseId: String? = null)

/** A new movement of this type without an id, an edit with one. */
@Serializable
private data class MovementEdit(val movementId: String? = null, val type: String = MovementType.TOP_UP.name)

@Serializable private data class MovementDetail(val movementId: String)

@Serializable private data class ReimbursementEdit(val reimbursementId: String? = null)

@Serializable private data class ReimbursementDetail(val reimbursementId: String)

private enum class Tab(val route: Any, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    HOME(Home, R.string.tab_home, R.drawable.ic_home),
    EXPENSES(Expenses, R.string.tab_expenses, R.drawable.ic_receipt),
    CASH(Cash, R.string.tab_cash, R.drawable.ic_wallet),
    ADVANCES(Advances, R.string.tab_advances, R.drawable.ic_person),
    HISTORY(History, R.string.tab_history, R.drawable.ic_history)
}

@Composable
private fun VillaNavigation(session: SessionState.Ready) {
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    val selected = Tab.entries.firstOrNull { entry?.destination?.hasRoute(it.route::class) == true }
    val messages = remember { SnackbarHostState() }
    Scaffold(
        // Above the add button, which stays usable.
        snackbarHost = { SnackbarHost(messages, Modifier.padding(bottom = 72.dp)) },
        bottomBar = { if (selected != null) TabBar(selected) { navigation.openTab(it) } },
        contentWindowInsets = WindowInsets(0)
    ) { insets ->
        VillaNavHost(navigation, session, insets, messages)
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            )
        }
    }
}

@Composable
private fun VillaNavHost(
    navigation: NavHostController,
    session: SessionState.Ready,
    insets: PaddingValues,
    messages: SnackbarHostState
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val close: () -> Unit = { navigation.popBackStack() }
    val saved: (Int?) -> Unit = { message ->
        close()
        if (message != null) scope.launch { messages.showSnackbar(resources.getString(message)) }
    }
    val isOwner = session.me.role == Role.OWNER
    NavHost(navigation, startDestination = Home, Modifier.padding(insets).consumeWindowInsets(insets)) {
        composable<Home> {
            HomeScreen(
                session,
                onSettings = dropUnlessResumed { navigation.navigate(Settings) },
                onOpenCashbox = dropUnlessResumed { navigation.navigate(OpeningBalance) },
                onInvite = dropUnlessResumed { navigation.navigate(Invite) },
                onAddExpense = dropUnlessResumed { navigation.navigate(ExpenseEdit()) }
            )
        }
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
                onEdit = dropUnlessResumed { navigation.navigate(ExpenseEdit(id)) }
            )
        }
        composable<ExpenseEdit> { entry ->
            val isNew = entry.toRoute<ExpenseEdit>().expenseId == null
            ExpenseFormScreen(onClose = close, onSaved = { saved(R.string.expense_added.takeIf { isNew }) })
        }
        composable<Categories> { CategoriesScreen(session, dropUnlessResumed(block = close)) }
        cashAndAdvances(navigation, close, saved)
        composable<History> { Upcoming(Tab.HISTORY, R.string.soon_history) }
        composable<Settings> {
            SettingsScreen(
                session,
                onBack = dropUnlessResumed(block = close),
                onEditVilla = dropUnlessResumed { navigation.navigate(EditVilla) },
                onInvite = dropUnlessResumed { navigation.navigate(Invite) },
                onCategories = dropUnlessResumed { navigation.navigate(Categories) }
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
    onSaved: (Int?) -> Unit
) {
    composable<Cash> {
        CashScreen(
            onAdd = { navigation.open(MovementEdit(type = it.name)) },
            onOpen = { movement ->
                val origin = movement.origin
                navigation.open(
                    when (origin?.type) {
                        OperationType.EXPENSE -> ExpenseDetail(origin.id)
                        OperationType.REIMBURSEMENT -> ReimbursementDetail(origin.id)
                        else -> MovementDetail(movement.id)
                    }
                )
            }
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
        CashFormScreen(onClose = close, onSaved = { onSaved(R.string.movement_added.takeIf { isNew }) })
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
            onSaved = { onSaved(R.string.reimbursement_added.takeIf { isNew }) }
        )
    }
}

/** A second tap on the same row does not open it twice. */
private fun NavHostController.open(route: Any) = navigate(route) { launchSingleTop = true }

@Composable
private fun Upcoming(tab: Tab, @StringRes text: Int) =
    UpcomingScreen(stringResource(tab.label), tab.icon, stringResource(text))

/** Keeps one copy of each tab; Back returns to the home tab, then leaves the app. */
private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
