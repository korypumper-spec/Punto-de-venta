package com.comerciopos.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.comerciopos.app.authentication.ActiveContextHolder
import com.comerciopos.app.authentication.AuthViewModel
import com.comerciopos.app.authentication.ForceChangePasswordScreen
import com.comerciopos.app.authentication.LoginScreen
import com.comerciopos.app.authentication.StartupSplashScreen
import com.comerciopos.app.backup.BackupScreen
import com.comerciopos.app.backup.BackupViewModel
import com.comerciopos.app.central.CentralAdminScreen
import com.comerciopos.app.central.CentralAdminViewModel
import com.comerciopos.app.customers.CustomersSuppliersScreen
import com.comerciopos.app.customers.CustomersSuppliersViewModel
import com.comerciopos.app.data.repository.OrganizationRepository
import com.comerciopos.app.data.settings.SettingsDataStore
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.StoreSettings
import com.comerciopos.app.inventory.InventoryScreen
import com.comerciopos.app.inventory.InventoryViewModel
import com.comerciopos.app.printer.PrinterScreen
import com.comerciopos.app.printer.PrinterViewModel
import com.comerciopos.app.products.ProductsScreen
import com.comerciopos.app.products.ProductsViewModel
import com.comerciopos.app.reports.CashCutAndReportsViewModel
import com.comerciopos.app.reports.CashRegisterScreen
import com.comerciopos.app.reports.ReportsScreen
import com.comerciopos.app.sales.SalesScreen
import com.comerciopos.app.sales.SalesViewModel
import com.comerciopos.app.settings.SettingsScreen
import com.comerciopos.app.settings.SettingsViewModel
import com.comerciopos.app.sync.SyncEngine
import com.comerciopos.app.sync.SyncUiState
import com.comerciopos.app.transfers.TransfersScreen
import com.comerciopos.app.transfers.TransfersViewModel
import com.comerciopos.app.ui.components.ContextHeaderBar
import com.comerciopos.app.ui.components.VerticalOnboardingScreen
import com.comerciopos.app.ui.dashboard.DashboardScreen
import com.comerciopos.app.ui.dashboard.DashboardViewModel
import com.comerciopos.app.users.UsersScreen
import com.comerciopos.app.users.UsersViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PosRoute(val route: String, val title: String, val requiredPermission: PosPermission? = null) {
    DASHBOARD("dashboard", "Panel principal"),
    SALES("sales", "Punto de venta", PosPermission.MAKE_SALES),
    PRODUCTS("products", "Productos"),
    INVENTORY("inventory", "Inventario"),
    TRANSFERS("transfers", "Traspasos entre sucursales", PosPermission.CREATE_TRANSFERS),
    CENTRAL_ADMIN("central_admin", "Administración Central", PosPermission.VIEW_CENTRAL_ADMIN),
    PRINTER("printer", "Impresora Bluetooth"),
    CASH_REGISTER("cash_register", "Corte de caja", PosPermission.PERFORM_CASH_CUT),
    REPORTS("reports", "Reportes", PosPermission.VIEW_REPORTS),
    CUSTOMERS_SUPPLIERS("customers_suppliers", "Clientes y proveedores"),
    USERS("users", "Usuarios y permisos", PosPermission.MANAGE_USERS),
    BACKUP("backup", "Respaldos"),
    SETTINGS("settings", "Configuración", PosPermission.MODIFY_SETTINGS)
}

data class ContextShellUiState(
    val activeContext: ActivePosContext = ActivePosContext(),
    val settings: StoreSettings = StoreSettings(),
    val branches: List<BranchEntity> = emptyList(),
    val terminals: List<PosTerminalEntity> = emptyList(),
    val pendingSyncCount: Int = 0,
    val syncUiState: SyncUiState = SyncUiState(),
    val feedbackMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ContextShellViewModel @Inject constructor(
    private val activeContextHolder: ActiveContextHolder,
    private val organizationRepository: OrganizationRepository,
    private val settingsDataStore: SettingsDataStore,
    private val syncEngine: SyncEngine
) : ViewModel() {

    private val _feedbackMessage = MutableStateFlow<String?>(null)

    private val branchesFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeBranches(ctx.companyId)
    }
    private val terminalsFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        organizationRepository.observeTerminals(ctx.companyId)
    }
    private val pendingSyncFlow = activeContextHolder.activeContext.flatMapLatest { ctx ->
        syncEngine.observePendingCount(ctx.companyId)
    }

    val uiState: StateFlow<ContextShellUiState> = combine(
        activeContextHolder.activeContext,
        settingsDataStore.settingsFlow,
        branchesFlow,
        terminalsFlow,
        pendingSyncFlow,
        syncEngine.syncUiState,
        _feedbackMessage
    ) { arr ->
        val ctx = arr[0] as ActivePosContext
        val settings = arr[1] as StoreSettings
        @Suppress("UNCHECKED_CAST")
        val branches = arr[2] as List<BranchEntity>
        @Suppress("UNCHECKED_CAST")
        val terminals = arr[3] as List<PosTerminalEntity>
        val pendingCount = arr[4] as Int
        val syncState = arr[5] as SyncUiState
        val feedback = arr[6] as String?

        ContextShellUiState(
            activeContext = ctx,
            settings = settings,
            branches = branches,
            terminals = terminals,
            pendingSyncCount = pendingCount,
            syncUiState = syncState,
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ContextShellUiState()
    )

    fun switchContext(branchId: Long, terminalId: Long?) {
        viewModelScope.launch {
            activeContextHolder.switchContext(branchId, terminalId).fold(
                onSuccess = { ctx -> _feedbackMessage.value = "Operando en ${ctx.branchName} · ${ctx.posTerminalName}" },
                onFailure = { _feedbackMessage.value = it.message ?: "No se pudo cambiar contexto" }
            )
        }
    }

    fun triggerManualSync() {
        viewModelScope.launch {
            syncEngine.syncNow(manual = true).fold(
                onSuccess = { _feedbackMessage.value = it },
                onFailure = { _feedbackMessage.value = it.message ?: "Sincronización pendiente (modo offline)" }
            )
        }
    }

    fun applyVerticalOnboarding(vertical: BusinessVertical, businessName: String, customExtraLabel: String) {
        viewModelScope.launch {
            organizationRepository.applyBusinessVertical(
                vertical = vertical,
                businessName = businessName,
                customExtraFieldLabel = customExtraLabel,
                seedDefaultCategories = true
            ).fold(
                onSuccess = { _feedbackMessage.value = "Giro '${vertical.displayName}' configurado" },
                onFailure = { _feedbackMessage.value = it.message ?: "Error al configurar giro" }
            )
        }
    }

    fun skipVerticalOnboarding() {
        viewModelScope.launch {
            settingsDataStore.updateSettings { it.copy(verticalConfigured = true) }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosAppRoot(
    authViewModel: AuthViewModel = hiltViewModel(),
    shellViewModel: ContextShellViewModel = hiltViewModel()
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val shellState by shellViewModel.uiState.collectAsStateWithLifecycle()
    var showStartupSplash by rememberSaveable { mutableStateOf(true) }

    if (showStartupSplash) {
        StartupSplashScreen(onFinish = { showStartupSplash = false })
        return
    }

    val currentUser = authState.authenticatedUser

    if (currentUser == null) {
        LoginScreen(
            uiState = authState,
            onLogin = authViewModel::login
        )
        return
    }

    if (authState.requiresPasswordChange) {
        ForceChangePasswordScreen(
            username = currentUser.username,
            uiState = authState,
            onSubmitChange = authViewModel::completeMandatoryPasswordChange,
            onCancelLogout = authViewModel::logout
        )
        return
    }

    if (!shellState.settings.verticalConfigured && currentUser.hasPermission(PosPermission.MODIFY_SETTINGS)) {
        VerticalOnboardingScreen(
            initialBusinessName = shellState.settings.businessName,
            initialVertical = shellState.settings.vertical,
            onApplyVertical = shellViewModel::applyVerticalOnboarding,
            onSkip = shellViewModel::skipVerticalOnboarding
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRouteName = backStackEntry?.destination?.route ?: PosRoute.DASHBOARD.route
    val currentRoute = PosRoute.entries.firstOrNull { it.route == currentRouteName } ?: PosRoute.DASHBOARD
    var overflowExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(shellState.feedbackMessage) {
        val msg = shellState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            shellViewModel.clearFeedback()
        }
    }

    val navigateTo: (PosRoute) -> Unit = { target ->
        val allowed = target.requiredPermission == null ||
            currentUser.hasPermission(target.requiredPermission, shellState.activeContext.branchId)
        if (allowed) {
            navController.navigate(target.route) {
                launchSingleTop = true
            }
        }
    }

    val primaryTabs = listOfNotNull(
        PosRoute.DASHBOARD,
        if (currentUser.hasPermission(PosPermission.MAKE_SALES, shellState.activeContext.branchId)) PosRoute.SALES else null,
        PosRoute.PRODUCTS,
        PosRoute.INVENTORY
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTablet = maxWidth >= 720.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text(currentRoute.title, fontWeight = FontWeight.SemiBold) },
                        actions = {
                            IconButton(onClick = { overflowExpanded = true }) {
                                Icon(Icons.Default.Menu, contentDescription = "Módulos")
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false }
                            ) {
                                PosRoute.entries.filter { route ->
                                    route.requiredPermission == null ||
                                        currentUser.hasPermission(route.requiredPermission, shellState.activeContext.branchId)
                                }.forEach { route ->
                                    DropdownMenuItem(
                                        text = { Text(route.title) },
                                        onClick = {
                                            overflowExpanded = false
                                            navigateTo(route)
                                        }
                                    )
                                }
                            }
                            IconButton(onClick = authViewModel::logout) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Cerrar sesión")
                            }
                        }
                    )
                    ContextHeaderBar(
                        context = shellState.activeContext,
                        user = currentUser,
                        pendingSyncCount = shellState.pendingSyncCount,
                        syncState = shellState.syncUiState,
                        branches = shellState.branches,
                        terminals = shellState.terminals,
                        onSwitchContext = shellViewModel::switchContext,
                        onManualSync = shellViewModel::triggerManualSync
                    )
                }
            },
            bottomBar = {
                if (!isTablet) {
                    NavigationBar {
                        primaryTabs.forEach { tab ->
                            val icon = when (tab) {
                                PosRoute.DASHBOARD -> Icons.Default.Dashboard
                                PosRoute.SALES -> Icons.Default.PointOfSale
                                PosRoute.PRODUCTS -> Icons.Default.ShoppingBag
                                else -> Icons.Default.Inventory2
                            }
                            NavigationBarItem(
                                selected = currentRoute == tab,
                                onClick = { navigateTo(tab) },
                                icon = { Icon(icon, contentDescription = tab.title) },
                                label = { Text(tab.title.substringBefore(" ")) }
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (isTablet) {
                    NavigationRail {
                        primaryTabs.forEach { tab ->
                            val icon = when (tab) {
                                PosRoute.DASHBOARD -> Icons.Default.Dashboard
                                PosRoute.SALES -> Icons.Default.PointOfSale
                                PosRoute.PRODUCTS -> Icons.Default.ShoppingBag
                                else -> Icons.Default.Inventory2
                            }
                            NavigationRailItem(
                                selected = currentRoute == tab,
                                onClick = { navigateTo(tab) },
                                icon = { Icon(icon, contentDescription = tab.title) },
                                label = { Text(tab.title.substringBefore(" ")) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = PosRoute.DASHBOARD.route
                    ) {
                        composable(PosRoute.DASHBOARD.route) {
                            val vm: DashboardViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            DashboardScreen(state = state, onNavigate = navigateTo)
                        }
                        composable(PosRoute.SALES.route) {
                            val vm: SalesViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            SalesScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.PRODUCTS.route) {
                            val vm: ProductsViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            ProductsScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.INVENTORY.route) {
                            val vm: InventoryViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            InventoryScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.TRANSFERS.route) {
                            val vm: TransfersViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            TransfersScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.CENTRAL_ADMIN.route) {
                            val vm: CentralAdminViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            CentralAdminScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.PRINTER.route) {
                            val vm: PrinterViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            PrinterScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.CASH_REGISTER.route) {
                            val vm: CashCutAndReportsViewModel = hiltViewModel()
                            val state by vm.cashUiState.collectAsStateWithLifecycle()
                            CashRegisterScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.REPORTS.route) {
                            val vm: CashCutAndReportsViewModel = hiltViewModel()
                            val state by vm.reportsUiState.collectAsStateWithLifecycle()
                            ReportsScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.CUSTOMERS_SUPPLIERS.route) {
                            val vm: CustomersSuppliersViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            CustomersSuppliersScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.USERS.route) {
                            val vm: UsersViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            UsersScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.BACKUP.route) {
                            val vm: BackupViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            BackupScreen(state = state, viewModel = vm)
                        }
                        composable(PosRoute.SETTINGS.route) {
                            val vm: SettingsViewModel = hiltViewModel()
                            val state by vm.uiState.collectAsStateWithLifecycle()
                            SettingsScreen(state = state, viewModel = vm)
                        }
                    }
                }
            }
        }
    }
}
