package com.comerciopos.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.PosPermission
import com.comerciopos.app.navigation.PosRoute
import com.comerciopos.app.printer.PrinterConnectionState
import com.comerciopos.app.ui.components.PosMetricCard
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime

private data class QuickAccessItem(
    val title: String,
    val icon: ImageVector,
    val route: PosRoute,
    val requiredPermission: PosPermission? = null
)

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onNavigate: (PosRoute) -> Unit
) {
    val sym = state.settings.currencySymbol
    val user = state.currentUser

    val quickActions = listOf(
        QuickAccessItem("NUEVA VENTA", Icons.Default.PointOfSale, PosRoute.SALES, PosPermission.MAKE_SALES),
        QuickAccessItem("PRODUCTOS", Icons.Default.ShoppingBag, PosRoute.PRODUCTS),
        QuickAccessItem("INVENTARIO", Icons.Default.Inventory2, PosRoute.INVENTORY),
        QuickAccessItem("TRASPASOS", Icons.Default.LocalShipping, PosRoute.TRANSFERS, PosPermission.CREATE_TRANSFERS),
        QuickAccessItem("ADMIN CENTRAL", Icons.Default.Apartment, PosRoute.CENTRAL_ADMIN, PosPermission.VIEW_CENTRAL_ADMIN),
        QuickAccessItem("REPORTES", Icons.Default.Assessment, PosRoute.REPORTS, PosPermission.VIEW_REPORTS),
        QuickAccessItem("CORTE DE CAJA", Icons.Default.ReceiptLong, PosRoute.CASH_REGISTER, PosPermission.PERFORM_CASH_CUT),
        QuickAccessItem("CLIENTES", Icons.Default.People, PosRoute.CUSTOMERS_SUPPLIERS),
        QuickAccessItem("IMPRESORA", Icons.Default.Print, PosRoute.PRINTER),
        QuickAccessItem("CONFIGURACIÓN", Icons.Default.Settings, PosRoute.SETTINGS, PosPermission.MODIFY_SETTINGS)
    ).filter { item ->
        item.requiredPermission == null || user?.hasPermission(item.requiredPermission, state.activeContext.branchId) == true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "${state.settings.businessName} · ${state.activeContext.branchName}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${state.activeContext.posTerminalName} · Giro: ${state.settings.vertical.displayName} · Operador: ${user?.fullName.orEmpty()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Estado operativo de caja e impresora
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val shiftOpen = state.openShift != null
                PosMetricCard(
                    title = "Estado de caja",
                    value = if (shiftOpen) "Caja abierta" else "Caja cerrada",
                    subtitle = if (shiftOpen) "Turno #${state.openShift?.id} · ${state.openShift?.openingUsername}" else "Abre ${state.activeContext.posTerminalName} para registrar cortes",
                    accentColor = if (shiftOpen) Color(0xFF16A34A) else Color(0xFFD97706),
                    modifier = Modifier.weight(1f)
                )
                val printerLabel = when (val ps = state.printerState) {
                    is PrinterConnectionState.Connected -> ps.deviceName
                    is PrinterConnectionState.Connecting -> "Conectando..."
                    is PrinterConnectionState.Error -> "Error de enlace"
                    PrinterConnectionState.Disconnected -> state.settings.printerName ?: "Sin conectar"
                }
                val printerColor = when (state.printerState) {
                    is PrinterConnectionState.Connected -> Color(0xFF16A34A)
                    is PrinterConnectionState.Error -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                PosMetricCard(
                    title = "Impresora Bluetooth",
                    value = if (state.printerState is PrinterConnectionState.Connected) "Conectada" else "Desconectada",
                    subtitle = printerLabel,
                    accentColor = printerColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // KPIs financieros del día y acumulados de la sucursal
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PosMetricCard(
                        title = "Ventas hoy (sucursal)",
                        value = formatCents(state.todaySalesCents, sym),
                        subtitle = "${state.todayOperationsCount} operaciones",
                        modifier = Modifier.weight(1f)
                    )
                    PosMetricCard(
                        title = "Ingresos acumulados",
                        value = formatCents(state.accumulatedRevenueCents, sym),
                        subtitle = state.activeContext.branchName,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PosMetricCard(
                        title = "Productos vendidos hoy",
                        value = "%.0f".format(state.todayProductsSold),
                        subtitle = "Unidades despachadas",
                        modifier = Modifier.weight(1f)
                    )
                    if (state.canViewProfits) {
                        PosMetricCard(
                            title = "Ganancia estimada hoy",
                            value = formatCents(state.todayEstimatedProfitCents, sym),
                            subtitle = "Neto sobre costo",
                            accentColor = Color(0xFF0F766E),
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PosMetricCard(
                            title = "Inventario bajo",
                            value = "${state.lowStockProducts.size}",
                            subtitle = "Productos por resurtir",
                            accentColor = if (state.lowStockProducts.isNotEmpty()) Color(0xFFD97706) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Accesos rápidos grandes y reconocibles
        item {
            Text(
                text = "Accesos rápidos",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            val rows = quickActions.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (rowItems in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (item in rowItems) {
                            ElevatedButton(
                                onClick = { onNavigate(item.route) },
                                modifier = Modifier.weight(1f).height(76.dp),
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Accesos administrativos adicionales
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (user?.hasPermission(PosPermission.MANAGE_USERS) == true) {
                    ElevatedButton(
                        onClick = { onNavigate(PosRoute.USERS) },
                        modifier = Modifier.weight(1f).height(56.dp)
                    ) {
                        Icon(Icons.Default.ManageAccounts, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Usuarios y permisos", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (user?.hasPermission(PosPermission.EXPORT_BACKUPS) == true ||
                    user?.hasPermission(PosPermission.IMPORT_BACKUPS) == true
                ) {
                    ElevatedButton(
                        onClick = { onNavigate(PosRoute.BACKUP) },
                        modifier = Modifier.weight(1f).height(56.dp)
                    ) {
                        Icon(Icons.Default.Backup, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Respaldos", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // Alertas de inventario bajo en sucursal
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Alertas de inventario bajo (${state.lowStockProducts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.lowStockProducts.isEmpty()) {
                        Text(
                            text = "Sin productos por debajo del mínimo configurado en ${state.activeContext.branchName}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.lowStockProducts.take(5).forEachIndexed { idx, p ->
                            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(p.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text(
                                    text = "${p.stock} / mín ${p.minStock} ${p.unitOfMeasure}",
                                    color = if (p.stock <= 0) MaterialTheme.colorScheme.error else Color(0xFFD97706),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Últimas operaciones de la sucursal
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Últimas operaciones (${state.activeContext.branchName})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (state.recentSales.isEmpty()) {
                        Text(
                            text = "Aún no se han registrado ventas en esta sucursal.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.recentSales.forEachIndexed { idx, s ->
                            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${s.sale.ticketNumber} (${s.sale.posTerminalName})", fontWeight = FontWeight.Medium)
                                    Text(
                                        text = "${formatDateTime(s.sale.createdAtEpochMillis, state.settings.dateFormatPattern)} · ${s.sale.paymentMethod.label} · ${s.sale.status.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = formatCents(s.sale.totalCents, sym),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
