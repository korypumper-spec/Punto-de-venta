package com.comerciopos.app.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.BusinessVertical
import com.comerciopos.app.domain.model.PaperWidth
import com.comerciopos.app.domain.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val s = state.settings

    var businessName by remember(s.businessName) { mutableStateOf(s.businessName) }
    var selectedVertical by remember(s.vertical) { mutableStateOf(s.vertical) }
    var verticalExpanded by remember { mutableStateOf(false) }
    var extraFieldLabel by remember(s.customVerticalExtraFieldLabel) { mutableStateOf(s.customVerticalExtraFieldLabel) }
    var seedVerticalCategories by remember { mutableStateOf(true) }
    var syncServerUrl by remember(s.syncServerUrl) { mutableStateOf(s.syncServerUrl) }
    var autoSyncEnabled by remember(s.autoSyncEnabled) { mutableStateOf(s.autoSyncEnabled) }
    var logoUri by remember(s.logoUri) { mutableStateOf(s.logoUri) }
    var address by remember(s.address) { mutableStateOf(s.address) }
    var phone by remember(s.phone) { mutableStateOf(s.phone) }
    var currencyCode by remember(s.currencyCode) { mutableStateOf(s.currencyCode) }
    var currencySymbol by remember(s.currencySymbol) { mutableStateOf(s.currencySymbol) }
    var dateFormat by remember(s.dateFormatPattern) { mutableStateOf(s.dateFormatPattern) }
    var taxRate by remember(s.taxRatePercent) { mutableStateOf(s.taxRatePercent.toString()) }
    var taxIncluded by remember(s.taxIncludedInPrice) { mutableStateOf(s.taxIncludedInPrice) }
    var paperWidth by remember(s.paperWidth) { mutableStateOf(s.paperWidth) }
    var ticketHeader by remember(s.ticketHeader) { mutableStateOf(s.ticketHeader) }
    var ticketFooter by remember(s.ticketFooter) { mutableStateOf(s.ticketFooter) }
    var customPayment by remember(s.customPaymentMethodLabel) { mutableStateOf(s.customPaymentMethodLabel) }
    var enableSounds by remember(s.enableSounds) { mutableStateOf(s.enableSounds) }
    var themeMode by remember(s.themeMode) { mutableStateOf(s.themeMode) }
    var fontScale by remember(s.uiFontScale) { mutableFloatStateOf(s.uiFontScale) }
    var lowStockDefault by remember(s.lowStockAlertThresholdDefault) {
        mutableStateOf(s.lowStockAlertThresholdDefault.toString())
    }
    var encryptBackups by remember(s.encryptBackupsByDefault) { mutableStateOf(s.encryptBackupsByDefault) }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            logoUri = uri.toString()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Giro comercial adaptable", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        ExposedDropdownMenuBox(
                            expanded = verticalExpanded,
                            onExpandedChange = { verticalExpanded = !verticalExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedVertical.displayName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Giro del negocio (17 giros)") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = verticalExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = verticalExpanded,
                                onDismissRequest = { verticalExpanded = false }
                            ) {
                                BusinessVertical.entries.forEach { v ->
                                    DropdownMenuItem(
                                        text = { Text("${v.displayName} (${v.defaultSaleMode.label})") },
                                        onClick = {
                                            selectedVertical = v
                                            extraFieldLabel = v.defaultExtraFieldLabel
                                            verticalExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = extraFieldLabel,
                            onValueChange = { extraFieldLabel = it },
                            label = { Text("Etiqueta de campo adicional en productos") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = seedVerticalCategories, onCheckedChange = { seedVerticalCategories = it })
                            Text("Agregar categorías sugeridas de este giro")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.applyVertical(selectedVertical, businessName, extraFieldLabel, seedVerticalCategories)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Aplicar giro comercial ahora")
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sincronización central (Offline-First)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = state.syncState.lastMessage ?: "Funciona 100% sin internet. Opcionalmente conecta a un servidor central para sincronizar sucursales.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = syncServerUrl,
                            onValueChange = { syncServerUrl = it },
                            label = { Text("URL servidor central (ej. http://192.168.1.100:3000)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Sincronización automática al recuperar red")
                            Switch(checked = autoSyncEnabled, onCheckedChange = { autoSyncEnabled = it })
                        }
                        OutlinedButton(
                            onClick = viewModel::syncNow,
                            enabled = !state.syncState.isSyncing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (state.syncState.isSyncing) "Sincronizando..." else "Probar / sincronizar ahora")
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Datos del establecimiento", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = businessName, onValueChange = { businessName = it }, label = { Text("Nombre comercial") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Dirección") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Teléfono") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { logoPicker.launch(arrayOf("image/*")) }) {
                                Text(if (logoUri.isNullOrBlank()) "Seleccionar logotipo" else "Cambiar logotipo")
                            }
                            if (!logoUri.isNullOrBlank()) {
                                OutlinedButton(onClick = { logoUri = null }) { Text("Quitar") }
                            }
                        }
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Moneda, impuestos y formato", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = currencyCode, onValueChange = { currencyCode = it }, label = { Text("Moneda (MXN)") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = currencySymbol, onValueChange = { currencySymbol = it }, label = { Text("Símbolo ($)") }, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = dateFormat, onValueChange = { dateFormat = it }, label = { Text("Formato de fecha") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            value = taxRate,
                            onValueChange = { taxRate = it },
                            label = { Text("Tasa de impuesto (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Impuestos incluidos en precio")
                            Switch(checked = taxIncluded, onCheckedChange = { taxIncluded = it })
                        }
                        OutlinedTextField(value = customPayment, onValueChange = { customPayment = it }, label = { Text("Nombre de método de pago adicional") }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ticket e impresora", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaperWidth.entries.forEach { pw ->
                                FilterChip(selected = paperWidth == pw, onClick = { paperWidth = pw }, label = { Text(pw.label) })
                            }
                        }
                        OutlinedTextField(value = ticketHeader, onValueChange = { ticketHeader = it }, label = { Text("Encabezado del ticket") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = ticketFooter, onValueChange = { ticketFooter = it }, label = { Text("Pie del ticket") }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Apariencia, inventario y respaldos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { tm ->
                                FilterChip(
                                    selected = themeMode == tm,
                                    onClick = {
                                        themeMode = tm
                                        viewModel.updateTheme(tm)
                                    },
                                    label = { Text(tm.label) }
                                )
                            }
                        }
                        Text("Escala de letra: ${"%.2f".format(fontScale)}x")
                        Slider(value = fontScale, onValueChange = { fontScale = it }, valueRange = 0.85f..1.25f)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Sonidos al escanear / agregar")
                            Switch(checked = enableSounds, onCheckedChange = { enableSounds = it })
                        }
                        OutlinedTextField(
                            value = lowStockDefault,
                            onValueChange = { lowStockDefault = it },
                            label = { Text("Stock mínimo predeterminado") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Cifrar respaldos ZIP por defecto")
                            Switch(checked = encryptBackups, onCheckedChange = { encryptBackups = it })
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        viewModel.saveSettings(
                            s.copy(
                                businessName = businessName.trim().ifBlank { "Mi Comercio" },
                                vertical = selectedVertical,
                                customVerticalExtraFieldLabel = extraFieldLabel.trim().ifBlank { selectedVertical.defaultExtraFieldLabel },
                                syncServerUrl = syncServerUrl.trim(),
                                autoSyncEnabled = autoSyncEnabled,
                                logoUri = logoUri,
                                address = address.trim(),
                                phone = phone.trim(),
                                currencyCode = currencyCode.trim().ifBlank { "MXN" },
                                currencySymbol = currencySymbol.trim().ifBlank { "$" },
                                dateFormatPattern = dateFormat.trim().ifBlank { "dd/MM/yyyy HH:mm" },
                                taxRatePercent = taxRate.toDoubleOrNull() ?: 16.0,
                                taxIncludedInPrice = taxIncluded,
                                paperWidth = paperWidth,
                                ticketHeader = ticketHeader.trim(),
                                ticketFooter = ticketFooter.trim(),
                                customPaymentMethodLabel = customPayment.trim().ifBlank { "Otro" },
                                enableSounds = enableSounds,
                                themeMode = themeMode,
                                uiFontScale = fontScale,
                                lowStockAlertThresholdDefault = lowStockDefault.toDoubleOrNull() ?: 5.0,
                                encryptBackupsByDefault = encryptBackups
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Guardar configuración")
                }
            }
        }
    }
}
