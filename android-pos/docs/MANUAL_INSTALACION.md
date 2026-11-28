# Manual de Instalación — Punto de Venta DRK Android

## 1. Requisitos del Dispositivo
- Sistema operativo: **Android 8.0 (API 26)** o superior (optimizado hasta Android 15 / API 35).
- Hardware recomendado: 2 GB RAM mínimo, Bluetooth Classic (SPP) para mini impresoras térmicas de 58 mm o 80 mm, cámara trasera opcional para escaneo de códigos de barras.
- No requiere conexión a internet para operar.

## 2. Instalación desde APK
1. Descarga el archivo `app-debug.apk` (o `app-release.apk` firmado) desde GitHub Actions o compílalo localmente.
2. Transfiere el APK al dispositivo Android o ábrelo desde el administrador de archivos.
3. Si Android solicita permiso para instalar desde orígenes desconocidos, habilita **"Permitir desde esta fuente"**.
4. Toca **Instalar** y luego **Abrir**.

## 3. Primer Arranque y Configuración Inicial
1. En la pantalla de acceso ingresa:
   - **Usuario:** `admin`
   - **Contraseña:** `123456`
2. El sistema detectará el primer inicio y solicitará obligatoriamente definir una nueva contraseña (mínimo 6 caracteres).
3. Una vez dentro, ve a **Configuración** para capturar:
   - Nombre comercial, dirección, teléfono y logotipo.
   - Moneda (`MXN` por defecto), tasa de IVA y formato de fecha.
   - Ancho de papel térmico (`58 mm` u `80 mm`) y mensajes de ticket.
4. Ve a **Impresora** para conceder permisos de Bluetooth, emparejar tu impresora térmica e imprimir un ticket de prueba.
