package com.comerciopos.app.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.domain.model.UserBranchAssignment
import com.comerciopos.app.domain.model.UserRole
import com.comerciopos.app.ui.components.PosConfirmDialog
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun UsersScreen(
    state: UsersUiState,
    viewModel: UsersViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<UserAccount?>(null) }
    var resetPwdTarget by remember { mutableStateOf<UserAccount?>(null) }
    var activityTarget by remember { mutableStateOf<UserAccount?>(null) }
    var deleteTarget by remember { mutableStateOf<UserAccount?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (showCreateDialog) {
        UserFormDialog(
            existingUser = null,
            branches = state.branches,
            terminals = state.terminals,
            onSaveNew = { username, fullName, password, role, perms, allBranches, assignments ->
                viewModel.createUser(username, fullName, password, role, perms, allBranches, assignments)
                showCreateDialog = false
            },
            onSaveExisting = { _, _, _, _, _, _ -> },
            onDismiss = { showCreateDialog = false }
        )
    }

    editTarget?.let { target ->
        UserFormDialog(
            existingUser = target,
            branches = state.branches,
            terminals = state.terminals,
            onSaveNew = { _, _, _, _, _, _, _ -> },
            onSaveExisting = { fullName, role, perms, active, allBranches, assignments ->
                viewModel.updateUser(target.id, fullName, role, perms, active, allBranches, assignments)
                editTarget = null
            },
            onDismiss = { editTarget = null }
        )
    }

    resetPwdTarget?.let { target ->
        var tempPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resetPwdTarget = null },
            title = { Text("Recuperar acceso: ${target.username}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Asigna una contraseña temporal. Se pedirá cambiarla al iniciar sesión.")
                    OutlinedTextField(
                        value = tempPwd,
                        onValueChange = { tempPwd = it },
                        label = { Text("Contraseña temporal (mínimo 6)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetPassword(target.id, tempPwd)
                        resetPwdTarget = null
                    },
                    enabled = tempPwd.length >= 6
                ) { Text("Restablecer") }
            },
            dismissButton = {
                OutlinedButton(onClick = { resetPwdTarget = null }) { Text("Cancelar") }
            }
        )
    }

    activityTarget?.let { target ->
        val logs by viewModel.observeActivityForUser(target.id).collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { activityTarget = null },
            title = { Text("Actividad de ${target.username}") },
            text = {
                if (logs.isEmpty()) {
                    Text("Sin actividad registrada.")
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(logs, key = { it.id }) { log ->
                            Column {
                                Text("${log.action} · ${log.module}", fontWeight = FontWeight.SemiBold)
                                Text(log.details, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    formatDateTime(log.createdAtEpochMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { activityTarget = null }) { Text("Cerrar") }
            }
        )
    }

    deleteTarget?.let { target ->
        PosConfirmDialog(
            title = "Eliminar usuario",
            message = "¿Confirmas eliminar al usuario '${target.username}'?",
            confirmLabel = "Eliminar",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteUser(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo usuario")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Usuarios (${state.users.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Bitácora general") })
            }

            if (selectedTab == 0) {
                val branchNames = state.branches.associate { it.id to it.commercialName }
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.users, key = { it.id }) { u ->
                        val isMaster = u.role == UserRole.MASTER_ADMIN
                        val branchSummary = if (isMaster || u.allBranchesAccess) {
                            "Todas las sucursales"
                        } else if (u.branchAssignments.isEmpty()) {
                            "Sin sucursal asignada"
                        } else {
                            u.branchAssignments.joinToString(", ") { a ->
                                val bName = branchNames[a.branchId] ?: "Suc#${a.branchId}"
                                if (a.posTerminalId != null) "$bName (Caja#${a.posTerminalId})" else bName
                            }
                        }
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${u.fullName} (@${u.username})", fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${u.role.displayName} · ${if (u.isActive) "Activo" else "Inactivo"}${if (u.isLocked()) " · BLOQUEADO" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (u.isLocked()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Acceso: $branchSummary",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Último acceso: ${u.lastLoginAtEpochMillis?.let { formatDateTime(it) } ?: "Sin registro"} · ${u.permissions.size} permisos",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        if (u.isLocked()) {
                                            IconButton(onClick = { viewModel.unlockUser(u.id) }) {
                                                Icon(Icons.Default.LockOpen, contentDescription = "Desbloquear")
                                            }
                                        }
                                        IconButton(onClick = { activityTarget = u }) {
                                            Icon(Icons.Default.History, contentDescription = "Actividad")
                                        }
                                        IconButton(onClick = { resetPwdTarget = u }) {
                                            Icon(Icons.Default.Password, contentDescription = "Restablecer contraseña")
                                        }
                                        IconButton(onClick = { editTarget = u }) {
                                            Icon(Icons.Default.Edit, contentDescription = "Editar")
                                        }
                                        if (!isMaster && u.id != state.currentUser?.id) {
                                            IconButton(onClick = { deleteTarget = u }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.auditLogs, key = { it.id }) { log ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${log.action} · ${log.module}", fontWeight = FontWeight.SemiBold)
                                Text(log.details, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "${formatDateTime(log.createdAtEpochMillis)} · Usuario: ${log.username}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UserFormDialog(
    existingUser: UserAccount?,
    branches: List<BranchEntity>,
    terminals: List<PosTerminalEntity>,
    onSaveNew: (
        username: String,
        fullName: String,
        password: String,
        role: UserRole,
        perms: Set<PosPermission>,
        allBranches: Boolean,
        assignments: List<UserBranchAssignment>
    ) -> Unit,
    onSaveExisting: (
        fullName: String,
        role: UserRole,
        perms: Set<PosPermission>,
        active: Boolean,
        allBranches: Boolean,
        assignments: List<UserBranchAssignment>
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val isNew = existingUser == null
    val isMaster = existingUser?.role == UserRole.MASTER_ADMIN

    var username by remember { mutableStateOf(existingUser?.username.orEmpty()) }
    var fullName by remember { mutableStateOf(existingUser?.fullName.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(existingUser?.role ?: UserRole.CASHIER) }
    var selectedPermissions by remember {
        mutableStateOf(existingUser?.permissions ?: PosPermission.defaultsForRole(UserRole.CASHIER))
    }
    var isActive by remember { mutableStateOf(existingUser?.isActive ?: true) }
    var allBranchesAccess by remember { mutableStateOf(existingUser?.allBranchesAccess ?: false) }
    var selectedBranchTerminals by remember {
        mutableStateOf<Map<Long, Long?>>(
            existingUser?.branchAssignments?.associate { it.branchId to it.posTerminalId }
                ?: branches.firstOrNull()?.let { mapOf(it.id to null) }.orEmpty()
        )
    }
    var roleExpanded by remember { mutableStateOf(false) }

    val availableRoles = if (isMaster) listOf(UserRole.MASTER_ADMIN)
    else UserRole.entries.filter { it != UserRole.MASTER_ADMIN }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Nuevo usuario" else "Editar ${existingUser?.username}") },
        text = {
            Column(
                modifier = Modifier.height(440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isNew) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Usuario *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Nombre completo *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isNew) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña (mínimo 6) *") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                ExposedDropdownMenuBox(
                    expanded = roleExpanded && !isMaster,
                    onExpandedChange = { if (!isMaster) roleExpanded = !roleExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedRole.displayName,
                        onValueChange = {},
                        readOnly = true,
                        enabled = !isMaster,
                        label = { Text("Rol") },
                        trailingIcon = { if (!isMaster) ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = roleExpanded && !isMaster,
                        onDismissRequest = { roleExpanded = false }
                    ) {
                        availableRoles.forEach { role ->
                            DropdownMenuItem(
                                text = { Text(role.displayName) },
                                onClick = {
                                    selectedRole = role
                                    selectedPermissions = PosPermission.defaultsForRole(role)
                                    roleExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!isNew && !isMaster) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Usuario activo")
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                    }
                }

                HorizontalDivider()
                Text("Acceso por sucursales y cajas", fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Acceso a todas las sucursales")
                    Switch(
                        checked = isMaster || allBranchesAccess,
                        enabled = !isMaster,
                        onCheckedChange = { allBranchesAccess = it }
                    )
                }

                if (!isMaster && !allBranchesAccess) {
                    branches.forEach { branch ->
                        val assigned = selectedBranchTerminals.containsKey(branch.id)
                        val restrictedTerminalId = selectedBranchTerminals[branch.id]
                        val branchTerminals = terminals.filter { it.branchId == branch.id && it.isActive }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = assigned,
                                    onCheckedChange = { checked ->
                                        selectedBranchTerminals = if (checked) {
                                            selectedBranchTerminals + (branch.id to null)
                                        } else {
                                            selectedBranchTerminals - branch.id
                                        }
                                    }
                                )
                                Text("${branch.commercialName} (${branch.code})", fontWeight = FontWeight.Medium)
                            }
                            if (assigned && branchTerminals.isNotEmpty()) {
                                LazyRow(
                                    modifier = Modifier.padding(start = 36.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    item {
                                        FilterChip(
                                            selected = restrictedTerminalId == null,
                                            onClick = { selectedBranchTerminals = selectedBranchTerminals + (branch.id to null) },
                                            label = { Text("Todas las cajas") }
                                        )
                                    }
                                    items(branchTerminals, key = { it.id }) { t ->
                                        FilterChip(
                                            selected = restrictedTerminalId == t.id,
                                            onClick = { selectedBranchTerminals = selectedBranchTerminals + (branch.id to t.id) },
                                            label = { Text(t.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Permisos individuales", fontWeight = FontWeight.SemiBold)
                PosPermission.entries.forEach { perm ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = isMaster || selectedPermissions.contains(perm),
                            enabled = !isMaster,
                            onCheckedChange = { checked ->
                                selectedPermissions = if (checked) selectedPermissions + perm
                                else selectedPermissions - perm
                                if (selectedRole != UserRole.CUSTOM && !isMaster) {
                                    selectedRole = UserRole.CUSTOM
                                }
                            }
                        )
                        Column {
                            Text(perm.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                perm.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val assignments = selectedBranchTerminals.entries.map { (bId, tId) ->
                UserBranchAssignment(branchId = bId, posTerminalId = tId)
            }
            Button(
                onClick = {
                    if (isNew) {
                        onSaveNew(username, fullName, password, selectedRole, selectedPermissions, allBranchesAccess, assignments)
                    } else {
                        onSaveExisting(fullName, selectedRole, selectedPermissions, isActive, allBranchesAccess, assignments)
                    }
                },
                enabled = fullName.trim().isNotBlank() && (!isNew || (username.trim().length >= 3 && password.length >= 6))
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
