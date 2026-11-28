# Instrucciones para Compilar, Probar y Conectar Servidor Central

## 1. Compilación Local (Android Studio o CLI)
Requisitos:
- JDK 17
- Android SDK Platform 35 y Build-Tools 35.0.0
- Gradle 8.9 (incluido vía Wrapper)

Comandos en la carpeta `android-pos/`:
```bash
# 1. Inicializar wrapper si aún no existe gradle-wrapper.jar
gradle wrapper --gradle-version 8.9
chmod +x gradlew

# 2. Ejecutar todas las suites JUnit4 (auth, ventas, caja, ESC/POS, traspasos, sync y códigos alternativos)
./gradlew clean testDebugUnitTest

# 3. Generar APK de depuración
./gradlew assembleDebug
# Salida: app/build/outputs/apk/debug/app-debug.apk
```

## 2. Suites de Pruebas Incluidas (`app/src/test/`)
- `AuthAndPermissionsTest.kt`: Arranque maestro PBKDF2, cambio obligatorio de clave, bloqueo por 5 intentos y permisos por sucursal.
- `ProductInventoryAndSalesTest.kt`: Totales con/sin IVA incluido, idempotencia de venta (`idempotencyKey`), cancelación y mermas en sucursal.
- `CashRegisterAndBackupTest.kt`: Turnos por caja, movimientos, diferencias de corte y cifrado AES-256-GCM de respaldos.
- `EscPosCommandBuilderTest.kt`: Formato de columnas 58mm/80mm incluyendo sucursal y caja en tickets y cortes.
- `TransfersAndMultiBranchTest.kt`: Aislamiento de inventario por sucursal, flujo completo de traspasos con discrepancias, reverso en cancelación `IN_TRANSIT` y traslado de efectivo entre cajas.
- `SyncAndBarcodeTest.kt`: Códigos de barras alternativos, cola `sync_outbox`, pull no destructivo y analítica consolidada multi-sucursal.

## 3. Servidor Central de Sincronización (Opcional para Multi-Sucursal)
El proyecto web adjunto incluye el servidor Express con los endpoints:
- `POST /api/sync/push`
- `GET /api/sync/pull`
- `GET /api/sync/status`

Para conectar los dispositivos Android en red local, inicia el servidor en el puerto `3000` y configura la URL `http://<IP_DE_TU_PC>:3000` en **Configuración -> Servidor Central de Sincronización**. En emulador Android usa `http://10.0.2.2:3000`.

## 4. Generar APK de Lanzamiento Firmado (Release)
Genera tu keystore privado fuera del repositorio:
```bash
keytool -genkeypair -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias comerciopos
```
Exporta las variables de entorno y compila:
```bash
export SIGNING_KEYSTORE_PATH=/ruta/segura/release.jks
export SIGNING_STORE_PASSWORD=tu_password_store
export SIGNING_KEY_ALIAS=comerciopos
export SIGNING_KEY_PASSWORD=tu_password_key
./gradlew assembleRelease
# Salida: app/build/outputs/apk/release/app-release.apk
```

## 5. Compilación Automática en GitHub Actions
El archivo `.github/workflows/android.yml` (**Punto de Venta DRK — Android CI/CD**) ejecuta automáticamente en cada `push`, `pull_request` hacia `main`/`master`, etiqueta `v*` o manualmente desde la pestaña **Actions -> Run workflow**:
1. Detecta automáticamente si el proyecto Gradle está en `android-pos/` o en la raíz del repositorio.
2. Configura JDK 17, Android SDK Platform 35 y Gradle 8.9 (generando `gradle-wrapper.jar` si falta).
3. Ejecuta `./gradlew testDebugUnitTest`, `./gradlew lintDebug` y `./gradlew assembleDebug`.
4. Si configuras los Secrets en GitHub (`SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`) o ejecutas con `build_release`, genera también `assembleRelease` y `bundleRelease` (`.aab`).
5. Publica los artefactos `punto-de-venta-drk-debug-apk`, `punto-de-venta-drk-release-apk`, `punto-de-venta-drk-release-aab` y `punto-de-venta-drk-qa-reports` en **Actions -> Artifacts** (y en **Releases** al crear una etiqueta `v*`).
