# Procedimiento de Prueba con Impresora Térmica Bluetooth Física (ESC/POS)

## 1. Pruebas Unitarias del Protocolo (Sin Hardware)
La clase `EscPosCommandBuilderTest` verifica de forma determinística:
- Secuencia de inicialización `ESC @ (0x1B 0x40)` y control de densidad `ESC 7`.
- Formato de columnas exacto para papel **58 mm (32 caracteres)** y **80 mm (48 caracteres)**.
- Normalización ASCII de acentos y caracteres latinos.
- Corte parcial `GS V B 0` y formato de tickets de venta, reimpresión y corte de caja.

## 2. Prueba con Impresora Física Compatible (58 mm / 80 mm)
1. **Preparación del hardware:** Enciende la mini impresora térmica (p. ej. Xprinter, Bixolon, Epson TM, Goojprt o genérica Bluetooth SPP) y verifica que tenga rollo térmico cargado.
2. **Permisos en Android:**
   - Abre Punto de Venta DRK e ingresa al módulo **Impresora**.
   - Concede los permisos **Dispositivos cercanos** (`BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` en Android 12+) o **Ubicación / Bluetooth** (Android 8–11).
3. **Emparejamiento y conexión:**
   - Pulsa **Buscar impresoras** y selecciona tu impresora por nombre y dirección MAC.
   - Si solicita PIN de emparejamiento Bluetooth, ingresa el PIN del fabricante (usualmente `0000` o `1234`).
   - Verifica que el estado cambie a **Conectada** y quede guardada como impresora predeterminada.
4. **Calibración y ticket de prueba:**
   - Selecciona el ancho de papel (`58 mm` u `80 mm`), ajusta la densidad (1–5) y pulsa **Ticket de prueba**.
   - Confirma que los bordes izquierdo/derecho alineen correctamente sin desbordar líneas.
5. **Prueba de venta real, logotipo y reconexión:**
   - Configura un logotipo en **Configuración**, realiza una venta de prueba en **Nueva Venta** con la casilla **Imprimir ticket** activa.
   - Apaga y vuelve a encender la impresora, luego pulsa **Reconectar** o imprime otro ticket para verificar la recuperación automática de enlace RFCOMM.
