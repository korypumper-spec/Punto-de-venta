package com.comerciopos.app.customers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import com.comerciopos.app.database.entity.CustomerEntity
import com.comerciopos.app.database.entity.SupplierEntity
import com.comerciopos.app.ui.components.formatCents
import com.comerciopos.app.ui.components.formatDateTime

@Composable
fun CustomersSuppliersScreen(
    state: CustomersSuppliersUiState,
    viewModel: CustomersSuppliersViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var editingSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var historyCustomer by remember { mutableStateOf<CustomerEntity?>(null) }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    editingCustomer?.let { target ->
        var name by remember { mutableStateOf(target.name) }
        var phone by remember { mutableStateOf(target.phone) }
        var email by remember { mutableStateOf(target.email) }
        var address by remember { mutableStateOf(target.address) }
        AlertDialog(
            onDismissRequest = { editingCustomer = null },
            title = { Text(if (target.id == 0L) "Nuevo cliente" else "Editar cliente") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre *") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Correo") }, singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Dirección") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCustomer(target.copy(name = name, phone = phone, email = email, address = address))
                        editingCustomer = null
                    },
                    enabled = name.trim().isNotBlank()
                ) { Text("Guardar") }
            },
            dismissButton = { OutlinedButton(onClick = { editingCustomer = null }) { Text("Cancelar") } }
        )
    }

    editingSupplier?.let { target ->
        var businessName by remember { mutableStateOf(target.businessName) }
        var contactName by remember { mutableStateOf(target.contactName) }
        var phone by remember { mutableStateOf(target.phone) }
        var productsSummary by remember { mutableStateOf(target.suppliedProductsSummary) }
        AlertDialog(
            onDismissRequest = { editingSupplier = null },
            title = { Text(if (target.id == 0L) "Nuevo proveedor" else "Editar proveedor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = businessName, onValueChange = { businessName = it }, label = { Text("Nombre comercial *") }, singleLine = true)
                    OutlinedTextField(value = contactName, onValueChange = { contactName = it }, label = { Text("Contacto") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono") }, singleLine = true)
                    OutlinedTextField(value = productsSummary, onValueChange = { productsSummary = it }, label = { Text("Productos suministrados") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveSupplier(
                            target.copy(
                                businessName = businessName,
                                contactName = contactName,
                                phone = phone,
                                suppliedProductsSummary = productsSummary
                            )
                        )
                        editingSupplier = null
                    },
                    enabled = businessName.trim().isNotBlank()
                ) { Text("Guardar") }
            },
            dismissButton = { OutlinedButton(onClick = { editingSupplier = null }) { Text("Cancelar") } }
        )
    }

    historyCustomer?.let { customer ->
        val sales by viewModel.observeCustomerPurchases(customer.id).collectAsState(initial = emptyList())
        AlertDialog(
            onDismissRequest = { historyCustomer = null },
            title = { Text("Compras de ${customer.name}") },
            text = {
                if (sales.isEmpty()) {
                    Text("Este cliente aún no tiene compras vinculadas.")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(sales, key = { it.sale.id }) { s ->
                            Column {
                                Text("${s.sale.ticketNumber} · ${formatCents(s.sale.totalCents)}", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${formatDateTime(s.sale.createdAtEpochMillis)} · ${s.sale.paymentMethod.label}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { historyCustomer = null }) { Text("Cerrar") } }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 0) editingCustomer = CustomerEntity(name = "")
                    else editingSupplier = SupplierEntity(businessName = "")
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "Agregar")
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Clientes (${state.customers.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Proveedores (${state.suppliers.size})") })
            }

            if (selectedTab == 0) {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.customers.isEmpty()) {
                        item { Text("No hay clientes registrados.") }
                    } else {
                        items(state.customers, key = { it.id }) { c ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = listOf(c.phone, c.email, c.address).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { historyCustomer = c }) {
                                        Icon(Icons.Default.History, contentDescription = "Historial")
                                    }
                                    IconButton(onClick = { editingCustomer = c }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Editar")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.suppliers.isEmpty()) {
                        item { Text("No hay proveedores registrados.") }
                    } else {
                        items(state.suppliers, key = { it.id }) { s ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(s.businessName, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Contacto: ${s.contactName} · ${s.phone}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        if (s.suppliedProductsSummary.isNotBlank()) {
                                            Text(
                                                text = "Suministra: ${s.suppliedProductsSummary}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(onClick = { editingSupplier = s }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Editar")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
