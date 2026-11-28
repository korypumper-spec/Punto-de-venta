package com.comerciopos.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.BranchEntity
import com.comerciopos.app.database.entity.PosTerminalEntity
import com.comerciopos.app.domain.model.ActivePosContext
import com.comerciopos.app.domain.model.UserAccount
import com.comerciopos.app.sync.SyncUiState

@Composable
fun ContextHeaderBar(
    context: ActivePosContext,
    user: UserAccount,
    pendingSyncCount: Int,
    syncState: SyncUiState,
    branches: List<BranchEntity>,
    terminals: List<PosTerminalEntity>,
    onSwitchContext: (branchId: Long, terminalId: Long?) -> Unit,
    onManualSync: () -> Unit
) {
    var showSwitchDialog by remember { mutableStateOf(false) }

    if (showSwitchDialog) {
        ContextSwitcherDialog(
            currentContext = context,
            user = user,
            branches = branches,
            terminals = terminals,
            onSelect = { bId, tId ->
                showSwitchDialog = false
                onSwitchContext(bId, tId)
            },
            onDismiss = { showSwitchDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { showSwitchDialog = true },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Store,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "${context.branchName} · ${context.posTerminalName}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${context.companyName} (${context.vertical.displayName}) · ${user.fullName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = "Cambiar sucursal o caja",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val syncIcon = when {
                    syncState.isSyncing -> Icons.Default.CloudSync
                    !syncState.hasServerConfigured -> Icons.Default.CloudOff
                    pendingSyncCount > 0 -> Icons.Default.CloudSync
                    else -> Icons.Default.CloudDone
                }
                val syncTint = when {
                    syncState.isSyncing -> MaterialTheme.colorScheme.primary
                    pendingSyncCount > 0 -> Color(0xFFD97706)
                    syncState.hasServerConfigured -> Color(0xFF16A34A)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = if (pendingSyncCount > 0) "$pendingSyncCount pend." else if (syncState.hasServerConfigured) "Sync" else "Local",
                    style = MaterialTheme.typography.labelSmall,
                    color = syncTint,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = onManualSync, enabled = !syncState.isSyncing) {
                    Icon(syncIcon, contentDescription = "Sincronizar ahora", tint = syncTint, modifier = Modifier.size(20.dp))
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ContextSwitcherDialog(
    currentContext: ActivePosContext,
    user: UserAccount,
    branches: List<BranchEntity>,
    terminals: List<PosTerminalEntity>,
    onSelect: (branchId: Long, terminalId: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val allowedBranches = branches.filter { it.isActive && user.canAccessBranch(it.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cambiar sucursal y punto de venta", fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (allowedBranches.isEmpty()) {
                    item {
                        Text("No hay sucursales activas asignadas a tu usuario.")
                    }
                } else {
                    items(allowedBranches, key = { it.id }) { branch ->
                        val branchTerminals = terminals.filter {
                            it.branchId == branch.id && it.isActive && user.canAccessTerminal(branch.id, it.id)
                        }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (branch.id == currentContext.branchId) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${branch.commercialName} (${branch.code})",
                                    fontWeight = FontWeight.Bold
                                )
                                if (branch.address.isNotBlank()) {
                                    Text(
                                        text = branch.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                branchTerminals.forEach { terminal ->
                                    val isCurrent = branch.id == currentContext.branchId && terminal.id == currentContext.posTerminalId
                                    OutlinedButton(
                                        onClick = { onSelect(branch.id, terminal.id) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (isCurrent) "${terminal.name} (${terminal.terminalCode}) · ACTIVA" else "${terminal.name} (${terminal.terminalCode})",
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cerrar") }
        }
    )
}
