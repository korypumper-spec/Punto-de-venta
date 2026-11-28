package com.comerciopos.app.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.comerciopos.app.domain.model.BusinessVertical

@Composable
fun VerticalOnboardingScreen(
    initialBusinessName: String,
    initialVertical: BusinessVertical,
    onApplyVertical: (vertical: BusinessVertical, businessName: String, customExtraFieldLabel: String) -> Unit,
    onSkip: () -> Unit
) {
    var selectedVertical by remember { mutableStateOf(initialVertical) }
    var businessName by remember { mutableStateOf(initialBusinessName) }
    var extraFieldLabel by remember { mutableStateOf(initialVertical.defaultExtraFieldLabel) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Configura el giro de tu negocio",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "El sistema adaptará categorías sugeridas, unidades de medida, modos de venta (unidad, peso, variantes o servicio) y campos adicionales. Podrás modificarlo cuando quieras.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = businessName,
                onValueChange = { businessName = it },
                label = { Text("Nombre del establecimiento / empresa") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = extraFieldLabel,
                onValueChange = { extraFieldLabel = it },
                label = { Text("Etiqueta de campo adicional en productos") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(BusinessVertical.entries) { vertical ->
                    val isSelected = selectedVertical == vertical
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedVertical = vertical
                                extraFieldLabel = vertical.defaultExtraFieldLabel
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    selectedVertical = vertical
                                    extraFieldLabel = vertical.defaultExtraFieldLabel
                                }
                            )
                            Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                                Text(vertical.displayName, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Modo: ${vertical.defaultSaleMode.label} · Unidades: ${vertical.defaultUnits.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Categorías: ${vertical.defaultCategories.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.weight(0.45f).height(50.dp)
                ) {
                    Text("Omitir por ahora")
                }
                Button(
                    onClick = {
                        onApplyVertical(
                            selectedVertical,
                            businessName.trim().ifBlank { "Mi Comercio" },
                            extraFieldLabel.trim().ifBlank { selectedVertical.defaultExtraFieldLabel }
                        )
                    },
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text("Aplicar giro comercial", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
