# Punto de Venta DRK — Sistema Profesional Multi-Sucursal Offline-First para Android

Aplicación Android nativa construida en **Kotlin**, **Jetpack Compose (Material Design 3)**, **Room (SQLite)**, **Hilt**, **DataStore**, **CameraX + ML Kit Barcode Scanning** y protocolo térmico **Bluetooth Classic ESC/POS (58mm / 80mm)**.

## Capacidades Principales (v2)

1. **Lector de Códigos de Barras Offline (CameraX + ML Kit):** Escaneo en tiempo real (EAN-13/8, UPC-A/E, Code 128/39/93, ITF, Codabar, QR, DataMatrix, PDF417, Aztec), modo continuo con anti-rebote de 1.5 s, cambio de cámara trasera/frontal, alta rápida de códigos no registrados y múltiples códigos alternativos por producto (`product_barcodes`).
2. **17 Giros Comerciales Adaptables (`BusinessVertical`):** Onboarding inicial y selector en Ajustes para Abarrotes, Minisúper, Papelería, Ferretería, Farmacia, Ropa y calzado, Refaccionaria, Electrónica, Restaurante, Cafetería, Repostería, Carnicería, Frutería, Tienda de conveniencia, Servicios, Comercio general y Personalizado. Configura categorías, unidades, modos de venta (`UNIT`, `WEIGHT`, `VOLUME`, `VARIANT`, `FIXED_SERVICE`, `VARIABLE_SERVICE`), tallas/colores y campo adicional dinámico.
3. **Sistema Multi-Sucursal y Multi-Caja:** Gestión de múltiples sucursales (`branches`), stock independiente (`branch_inventories`), múltiples cajas por sucursal (`pos_terminals`) con impresora Bluetooth dedicada, traslados de efectivo entre cajas y `ContextHeaderBar` persistente para cambiar de contexto según permisos.
4. **Administración Centralizada (`central`):** KPIs consolidados, filtros multidimensionales (periodo, sucursal, caja, cajero, categoría, producto), comparativa entre sucursales y contra periodo anterior, valuación de inventario, diferencias de caja y monitor de cola de sincronización.
5. **Traspasos de Inventario Inter-Sucursal (`transfers`):** Flujo completo (`DRAFT` → `PENDING_AUTH` → `AUTHORIZED` → `IN_TRANSIT` → `RECEIVED` / `CANCELLED`) con folio único, descuento en origen al despachar, recepción con ajuste de cantidades y registro de discrepancias, y reversión atómica si se cancela un traspaso en tránsito.
6. **Offline-First + Sincronización Central (`sync`):** Cola transaccional local (`sync_outbox`), estado por empresa (`sync_state`) y motor HTTP (`SyncEngine`) compatible con el servidor Express (`/api/sync/push`, `/api/sync/pull`, `/api/sync/status`) con resolución de conflictos no destructiva (nunca sobrescribe ventas ni movimientos históricos).

## Arquitectura (MVVM + Clean Architecture)

- `core/security`: Hash PBKDF2-HMAC-SHA256 (`PasswordHasher`), Android Keystore (`KeystoreCryptoManager`) y cifrado AES-256-GCM para respaldos (`BackupCrypto`).
- `database`: 22 entidades Room v2 con `globalId`, `companyId`, `branchId`, `posTerminalId`, `version` y `syncStatus`; 17 DAOs y `TransactionRunner`.
- `data/repository` & `data/settings`: Repositorios ACID (`OrganizationRepository`, `AuthAndUserRepository`, `ProductAndInventoryRepository`, `SalesRepository`, `CashRegisterRepository`, `TransferRepository`, `CustomerSupplierRepository`, `ReportRepository`) y `SettingsDataStore`.
- `sync`: `SyncEngine` con encolado local y empuje/descarga incremental.
- `authentication`, `navigation`, `ui/dashboard`, `sales`, `products`, `inventory`, `transfers`, `central`, `printer`, `reports`, `customers`, `users`, `backup`, `settings`: Módulos Compose adaptativos para teléfono y tablet.

## Primer Inicio de Sesión

- **Usuario maestro inicial:** `admin`
- **Contraseña inicial:** `123456`
- Al ingresar por primera vez, el sistema obliga a cambiar la contraseña inmediatamente y permite configurar el giro comercial del negocio.

## Documentación Incluida

- `docs/MANUAL_INSTALACION.md`
- `docs/MANUAL_USUARIO.md`
- `docs/COMPILACION_APK.md`
- `docs/PRUEBAS_IMPRESORA_BLUETOOTH.md`
