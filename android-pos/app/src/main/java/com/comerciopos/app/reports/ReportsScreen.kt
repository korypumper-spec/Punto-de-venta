package com.comerciopos.app.reports

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comerciopos.app.ui.components.PosMetricCard
import com.comerciopos.app.ui.components.formatCents

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    state: ReportsUiState,
    viewModel: CashCutAndReportsViewModel
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val sym = state.settings.currencySymbol
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.exportedFileUri, state.exportedMimeType) {
        val uri = state.exportedFileUri
        val mime = state.exportedMimeType
        if (uri != null && mime != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Exportar reporte"))
            viewModel.clearExportedFile()
        }
    }

    LaunchedEffect(state.statusMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDateRangePickerState()
        ModalBottomSheet(onDismissRequest = { showDatePicker = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                DateRangePicker(state = pickerState, modifier = Modifier.height(420.dp))
                Button(
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        val end = pickerState.selectedEndDateMillis
                        if (start != null && end != null) {
                            viewModel.setCustomDateRange(start, end + 86_399_999L)
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Aplicar rango") }
            }
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        val report = state.report
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReportPeriodFilter.entries) { filter ->
                        FilterChip(
                            selected = state.periodFilter == filter,
                            onClick = {
                                if (filter == ReportPeriodFilter.CUSTOM) showDatePicker = true
                                else viewModel.selectPeriodFilter(filter)
                            },
                            label = { Text(filter.label) }
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::exportCsv, modifier = Modifier.weight(1f)) {
                        Text("Exportar CSV")
                    }
                    Button(onClick = viewModel::exportPdf, modifier = Modifier.weight(1f)) {
                        Text("Exportar PDF")
                    }
                }
            }

            if (report != null) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PosMetricCard(
                            title = "Ingresos",
                            value = formatCents(report.totalRevenueCents, sym),
                            subtitle = "${report.totalSalesCount} ventas · ${report.cancelledCount} cancel.",
                            modifier = Modifier.weight(1f)
                        )
                        if (state.canViewProfits) {
                            PosMetricCard(
                                title = "Ganancia estimada",
                                value = formatCents(report.estimatedProfitCents, sym),
                                subtitle = "Desc. costos, mermas y dev.",
                                accentColor = Color(0xFF0F766E),
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            PosMetricCard(
                                title = "Unidades vendidas",
                                value = "%.0f".format(report.totalUnitsSold),
                                subtitle = report.periodLabel,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Gráfico de barras nativo en Canvas
                if (report.dailySeries.isNotEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Tendencia de ventas por día", fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(12.dp))
                                val series = report.dailySeries
                                val maxVal = (series.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1L)
                                val barColor = MaterialTheme.colorScheme.primary
                                Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
                                    val barWidth = (size.width / series.size.coerceAtLeast(1)) * 0.6f
                                    val step = size.width / series.size.coerceAtLeast(1)
                                    series.forEachIndexed { idx, (_, amount) ->
                                        val h = (amount.toFloat() / maxVal.toFloat()) * size.height
                                        val left = idx * step + (step - barWidth) / 2f
                                        drawRect(
                                            color = barColor,
                                            topLeft = Offset(left, size.height - h),
                                            size = Size(barWidth, h)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    series.take(6).forEach { (day, _) ->
                                        Text(day, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // Ingresos por método de pago
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Ingresos por método de pago", fontWeight = FontWeight.Bold)
                            report.revenueByPaymentMethod.forEach { (method, amount) ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(method.label)
                                    Text(formatCents(amount, sym), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Productos más vendidos y menos vendidos
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Productos más vendidos", fontWeight = FontWeight.Bold)
                            if (report.topProducts.isEmpty()) {
                                Text("Sin ventas en el periodo seleccionado.")
                            } else {
                                report.topProducts.forEach { p ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${p.productName} (${p.unitsSold} u.)", modifier = Modifier.weight(1f))
                                        Text(formatCents(p.revenueCents, sym), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Text("Productos menos vendidos", fontWeight = FontWeight.Bold)
                            report.leastSoldProducts.forEach { p ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${p.productName} (${p.unitsSold} u.)", modifier = Modifier.weight(1f))
                                    Text(formatCents(p.revenueCents, sym))
                                }
                            }
                        }
                    }
                }

                // Rendimiento por cajero
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Rendimiento por cajero", fontWeight = FontWeight.Bold)
                            report.cashierStats.forEach { c ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${c.cashierName} (${c.salesCount} ventas)")
                                    Text(formatCents(c.totalRevenueCents, sym), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Inventario disponible y agotados
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Inventario disponible (${state.availableInventoryProducts.size}) y Agotados (${state.outOfStockProducts.size})", fontWeight = FontWeight.Bold)
                            if (state.outOfStockProducts.isNotEmpty()) {
                                Text("Productos agotados:", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                                state.outOfStockProducts.take(10).forEach { p ->
                                    Text("· ${p.name} (${p.internalCode})")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
