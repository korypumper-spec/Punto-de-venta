# Manual de Usuario — Punto de Venta DRK

## 1. Primer Arranque y Giro Comercial
1. Inicia sesión con el usuario maestro (`admin` / `123456`) y realiza el cambio obligatorio de contraseña.
2. En el asistente inicial selecciona tu **Giro comercial** (Abarrotes, Ferretería, Farmacia, Ropa y calzado, Restaurante, etc.).
3. Puedes activar la carga de categorías recomendadas y personalizar el nombre del campo adicional (por ejemplo, *Lote / Caducidad*, *Marca / Modelo* o *Garantía*). Este ajuste puede modificarse después en **Configuración**.

## 2. Barra de Contexto y Panel Principal
- La barra superior (`ContextHeaderBar`) muestra en todo momento la **Empresa**, **Sucursal**, **Caja**, **Usuario** y estado de **Sincronización**.
- Si cuentas con acceso a más de una sucursal o caja, toca el botón **Cambiar** en la barra de contexto para operar en otra sucursal/terminal autorizada.
- El **Panel principal** resume ventas del día, operaciones, ingresos, ganancia estimada, caja activa, impresora de la terminal, alertas de stock bajo y accesos rápidos incluyendo **Traspasos** y **Admin Central**.

## 3. Punto de Venta y Lector de Códigos de Barras (ML Kit)
1. En **Nueva venta**, busca productos por nombre, SKU, código o atributo del giro, o pulsa el ícono de **Cámara** para abrir el escáner offline.
2. El escáner reconoce EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, QR y otros formatos sin internet:
   - Activa/desactiva **Escaneo continuo** para pasar múltiples artículos seguidos (con bloqueo anti-duplicado de 1.5 s).
   - Cambia entre cámara trasera y frontal con el selector superior.
   - También puedes capturar el código manualmente desde la parte inferior del lector.
3. Si escaneas un código no registrado, aparece una alerta con acceso directo para **Registrar producto nuevo** con ese código prellenado.
4. Selecciona el método de pago (**Efectivo**, **Tarjeta**, **Transferencia**, **Pago mixto** u **Otro**) y confirma el cobro. Los tickets incluyen sucursal y caja.

## 4. Productos, Códigos Alternativos e Inventario por Sucursal
- **Productos:** Configura modo de venta (**Por unidad**, **Por peso**, **Por volumen**, **Con variantes/talla/color**, **Servicio fijo** o **Servicio variable**), además de agregar o escanear **múltiples códigos alternativos** en el mismo artículo.
- **Inventario:** Consulta y ajusta existencias filtrando por las sucursales a las que tienes acceso (Entradas, Salidas, Devoluciones, Mermas y Ajustes).

## 5. Traspasos entre Sucursales
1. Entra a **Traspasos** y pulsa **Nuevo traspaso** indicando sucursal origen, sucursal destino y cantidades solicitadas.
2. Flujo de control: **Pendiente de autorización** → **Autorizado** → **En tránsito** (descuenta inventario de la sucursal origen) → **Recibido** (suma inventario en la sucursal destino y permite registrar cantidades reales y notas de discrepancia).
3. Si se cancela un traspaso **En tránsito**, el sistema devuelve automáticamente el stock a la sucursal origen.

## 6. Corte de Caja y Traslado de Efectivo entre Cajas
1. Abre turno por caja en **Corte de caja** indicando el fondo inicial.
2. Registra ingresos, retiros o **Traslados de efectivo hacia otra caja abierta** de la misma sucursal.
3. Al cerrar turno, captura el efectivo físico contado e imprime el corte en la impresora Bluetooth asignada a esa terminal.

## 7. Administración Central y Sincronización
- Desde **Admin Central** el administrador consulta KPIs consolidados, filtra por periodo, sucursal, caja, cajero o categoría, compara sucursales, revisa valuación de inventario y administra sucursales/cajas.
- En **Configuración -> Servidor Central de Sincronización** indica la URL del servidor Express (ej. `http://192.168.1.50:3000`). Cuando no hay internet, las operaciones se guardan en `sync_outbox` y se sincronizan automáticamente o al pulsar **Sync**.

## 8. Usuarios, Permisos y Respaldos Multi-Sucursal
- En **Usuarios** asigna acceso a **Todas las sucursales** o selecciona sucursales y cajas específicas para cada colaborador.
- En **Respaldos** elige el alcance (**Empresa completa**, **Sucursal individual** o **Punto de venta individual**) para exportar/importar en **ZIP** (con cifrado AES-256 opcional), **JSON** o **CSV**.
