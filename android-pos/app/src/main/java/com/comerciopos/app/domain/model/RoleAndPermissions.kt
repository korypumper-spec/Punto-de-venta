package com.comerciopos.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class UserRole(val displayName: String) {
    MASTER_ADMIN("Administrador maestro"),
    ADMIN("Administrador"),
    MANAGER("Encargado"),
    CASHIER("Cajero"),
    CUSTOM("Usuario personalizado")
}

@Serializable
enum class PosPermission(val label: String, val description: String) {
    MAKE_SALES("Realizar ventas", "Cobrar y registrar tickets en el punto de venta"),
    CANCEL_SALES("Cancelar ventas", "Anular tickets y revertir existencias"),
    APPLY_DISCOUNTS("Aplicar descuentos", "Otorgar descuentos por línea o al total de la venta"),
    MODIFY_PRICES("Modificar precios", "Editar precios de venta de productos"),
    REGISTER_PRODUCTS("Registrar productos", "Crear, editar, duplicar o desactivar productos"),
    MODIFY_INVENTORY("Modificar inventario", "Registrar entradas, salidas, ajustes y mermas"),
    VIEW_COSTS("Consultar costos", "Visualizar precios de compra de productos"),
    VIEW_PROFITS("Consultar ganancias", "Visualizar márgenes y utilidades estimadas"),
    PERFORM_CASH_CUT("Realizar cortes de caja", "Abrir y cerrar caja, registrar ingresos y retiros"),
    VIEW_REPORTS("Consultar reportes", "Acceder a reportes y exportar CSV/PDF"),
    EXPORT_BACKUPS("Exportar respaldos", "Generar respaldos completos o por sucursal"),
    IMPORT_BACKUPS("Importar respaldos", "Restaurar información desde respaldos anteriores"),
    MANAGE_USERS("Administrar usuarios", "Crear, editar, bloquear y asignar accesos multisucursal"),
    MODIFY_SETTINGS("Modificar configuraciones", "Personalizar giro, impuestos, empresa e impresora"),
    MANAGE_BRANCHES("Administrar sucursales", "Crear, editar o desactivar sucursales y cajas"),
    CREATE_TRANSFERS("Solicitar traspasos", "Crear traspasos de inventario entre sucursales"),
    AUTHORIZE_TRANSFERS("Autorizar traspasos", "Aprobar, enviar y recibir traspasos de mercancía"),
    VIEW_CENTRAL_ADMIN("Administración central", "Consultar dashboard consolidado y comparativas"),
    SYNC_DATA("Sincronizar sucursal", "Ejecutar sincronización manual con servidor central");

    companion object {
        fun defaultsForRole(role: UserRole): Set<PosPermission> = when (role) {
            UserRole.MASTER_ADMIN -> entries.toSet()
            UserRole.ADMIN -> entries.toSet()
            UserRole.MANAGER -> setOf(
                MAKE_SALES, CANCEL_SALES, APPLY_DISCOUNTS, MODIFY_PRICES,
                REGISTER_PRODUCTS, MODIFY_INVENTORY, VIEW_COSTS,
                PERFORM_CASH_CUT, VIEW_REPORTS, CREATE_TRANSFERS,
                AUTHORIZE_TRANSFERS, SYNC_DATA
            )
            UserRole.CASHIER -> setOf(MAKE_SALES, PERFORM_CASH_CUT, SYNC_DATA)
            UserRole.CUSTOM -> setOf(MAKE_SALES)
        }
    }
}
