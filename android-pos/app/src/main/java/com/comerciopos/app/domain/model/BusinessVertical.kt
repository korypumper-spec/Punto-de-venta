package com.comerciopos.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SaleMode(val label: String) {
    UNIT("Por unidad"),
    WEIGHT("Por peso"),
    VOLUME("Por volumen"),
    VARIANT("Con variantes (talla/color)"),
    FIXED_SERVICE("Servicio precio fijo"),
    VARIABLE_SERVICE("Servicio precio variable")
}

@Serializable
enum class BusinessVertical(
    val displayName: String,
    val defaultCategories: List<String>,
    val defaultUnits: List<String>,
    val defaultSaleMode: SaleMode,
    val defaultTrackInventory: Boolean,
    val supportsVariants: Boolean,
    val defaultExtraFieldLabel: String
) {
    ABARROTES(
        displayName = "Abarrotes",
        defaultCategories = listOf("Despensa", "Bebidas", "Lácteos", "Botanas", "Limpieza"),
        defaultUnits = listOf("PZA", "KG", "GR", "LT", "CAJA"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Marca / Presentación"
    ),
    MINISUPER(
        displayName = "Minisúper",
        defaultCategories = listOf("Abarrotes", "Refrigerados", "Bebidas", "Cuidado personal", "Panadería"),
        defaultUnits = listOf("PZA", "KG", "LT", "PAQ"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Pasillo / Anaquel"
    ),
    PAPELERIA(
        displayName = "Papelería",
        defaultCategories = listOf("Escolar", "Oficina", "Arte y manualidades", "Copias e impresiones"),
        defaultUnits = listOf("PZA", "PAQ", "CAJA", "HOJA", "SERV"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Color / Gramaje"
    ),
    FERRETERIA(
        displayName = "Ferretería",
        defaultCategories = listOf("Herramientas", "Tornillería", "Plomería", "Eléctrico", "Pinturas"),
        defaultUnits = listOf("PZA", "MT", "KG", "LT", "CAJA"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Medida / Calibre"
    ),
    FARMACIA(
        displayName = "Farmacia",
        defaultCategories = listOf("Medicamentos", "Genéricos", "Cuidado personal", "Bebés", "Material de curación"),
        defaultUnits = listOf("CAJA", "PZA", "ML", "SOBRE"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Sustancia activa / Lote"
    ),
    ROPA_CALZADO(
        displayName = "Ropa y calzado",
        defaultCategories = listOf("Dama", "Caballero", "Infantil", "Calzado", "Accesorios"),
        defaultUnits = listOf("PZA", "PAR"),
        defaultSaleMode = SaleMode.VARIANT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Temporada / Material"
    ),
    REFACCIONARIA(
        displayName = "Refaccionaria",
        defaultCategories = listOf("Motor", "Frenos", "Suspensión", "Eléctrico", "Lubricantes"),
        defaultUnits = listOf("PZA", "JGO", "LT", "PAR"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Modelo / Año compatible"
    ),
    ELECTRONICA(
        displayName = "Electrónica",
        defaultCategories = listOf("Audio", "Cómputo", "Telefonía", "Cables y adaptadores", "Reparaciones"),
        defaultUnits = listOf("PZA", "MT", "SERV"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Número de serie / Garantía"
    ),
    RESTAURANTE(
        displayName = "Restaurante",
        defaultCategories = listOf("Entradas", "Platos fuertes", "Bebidas", "Postres", "Para llevar"),
        defaultUnits = listOf("PLATILLO", "ORDEN", "PZA", "LT"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = false,
        supportsVariants = true,
        defaultExtraFieldLabel = "Área de preparación / Notas"
    ),
    CAFETERIA(
        displayName = "Cafetería",
        defaultCategories = listOf("Café caliente", "Bebidas frías", "Panadería", "Snacks"),
        defaultUnits = listOf("PZA", "ML", "VASO", "GR"),
        defaultSaleMode = SaleMode.VARIANT,
        defaultTrackInventory = false,
        supportsVariants = true,
        defaultExtraFieldLabel = "Tamaño / Tipo de leche"
    ),
    REPOSTERIA(
        displayName = "Repostería",
        defaultCategories = listOf("Pasteles", "Cupcakes", "Galletas", "Pedidos especiales"),
        defaultUnits = listOf("PZA", "KG", "PORCION", "CAJA"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Sabor / Relleno"
    ),
    CARNICERIA(
        displayName = "Carnicería",
        defaultCategories = listOf("Res", "Cerdo", "Pollo", "Embutidos", "Carbón y condimentos"),
        defaultUnits = listOf("KG", "GR", "PZA", "PAQ"),
        defaultSaleMode = SaleMode.WEIGHT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Corte / Temperatura"
    ),
    FRUTERIA(
        displayName = "Frutería",
        defaultCategories = listOf("Frutas", "Verduras", "Chiles y especias", "Semillas"),
        defaultUnits = listOf("KG", "GR", "PZA", "MANOJO"),
        defaultSaleMode = SaleMode.WEIGHT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Calidad / Origen"
    ),
    TIENDA_CONVENIENCIA(
        displayName = "Tienda de conveniencia",
        defaultCategories = listOf("Bebidas frías", "Snacks", "Comida rápida", "Abarrotes", "Recargas"),
        defaultUnits = listOf("PZA", "LT", "PAQ"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Código proveedor"
    ),
    SERVICIOS(
        displayName = "Negocio de servicios",
        defaultCategories = listOf("Servicios generales", "Consultoría", "Mantenimiento", "Insumos"),
        defaultUnits = listOf("SERV", "HORA", "PZA"),
        defaultSaleMode = SaleMode.VARIABLE_SERVICE,
        defaultTrackInventory = false,
        supportsVariants = false,
        defaultExtraFieldLabel = "Tiempo estimado / Alcance"
    ),
    COMERCIO_GENERAL(
        displayName = "Comercio general",
        defaultCategories = listOf("General", "Destacados", "Servicios"),
        defaultUnits = listOf("PZA", "KG", "LT", "SERV"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = false,
        defaultExtraFieldLabel = "Referencia adicional"
    ),
    PERSONALIZADO(
        displayName = "Otro giro personalizado",
        defaultCategories = listOf("General"),
        defaultUnits = listOf("PZA", "KG", "LT", "SERV"),
        defaultSaleMode = SaleMode.UNIT,
        defaultTrackInventory = true,
        supportsVariants = true,
        defaultExtraFieldLabel = "Campo personalizado"
    )
}
