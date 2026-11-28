import { useCallback, useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { ActiveSection, ProjectTreeResponse, SyncStatusResponse } from '../types/project';

interface ArchitectureViewProps {
  tree: ProjectTreeResponse | null;
  onNavigate: (section: ActiveSection) => void;
}

const ARCHITECTURE_LAYERS = [
  {
    title: '01. Capa de Presentación y Contexto (Jetpack Compose M3)',
    packages: 'authentication, navigation, ui/dashboard, sales, products, inventory, transfers, central, printer, reports, users, backup, settings',
    detail: 'Interfaz adaptativa para teléfono y tablet con ContextHeaderBar persistente (Empresa · Sucursal · Caja · Usuario · Sync), lector CameraX + ML Kit en tiempo real y onboarding de 17 giros.'
  },
  {
    title: '02. Seguridad Multiempresa y Control RBAC',
    packages: 'domain/model, core/security',
    detail: '5 roles, permisos granulares con validación por sucursal y caja (UserBranchAccessEntity), PBKDF2WithHmacSHA256, Android Keystore y cifrado AES-256-GCM para respaldos.'
  },
  {
    title: '03. Datos Offline-First y Motor de Sincronización',
    packages: 'database, data/repository, data/settings, sync, backup',
    detail: '22 entidades Room v2 con globalId/version/syncStatus, stock aislado por sucursal, traspasos atómicos entre sucursales, cola sync_outbox y sincronización incremental no destructiva.'
  },
  {
    title: '04. Impresión ESC/POS, Pruebas y CI/CD',
    packages: 'printer, test, .github/workflows/android.yml',
    detail: 'Impresión térmica Bluetooth de 58 mm y 80 mm vinculada por caja, pruebas JUnit4 de traspasos, códigos alternativos y sync, y pipeline Gradle en GitHub Actions.'
  }
];

const ROOM_TABLES = [
  { name: 'companies', role: 'Empresa propietaria, datos fiscales y giro comercial activo' },
  { name: 'branches', role: 'Sucursales con código único, dirección, encargado, horario y estado' },
  { name: 'pos_terminals', role: 'Cajas/terminales POS por sucursal con impresora Bluetooth asignada' },
  { name: 'users', role: 'Credenciales PBKDF2, rol, permisos base y acceso global o restringido' },
  { name: 'user_branch_access', role: 'Asignación de sucursales, cajas permitidas y override de permisos' },
  { name: 'audit_logs', role: 'Bitácora inmutable por empresa, sucursal, caja y usuario' },
  { name: 'categories', role: 'Categorías configurables y sembradas según el giro comercial' },
  { name: 'products', role: 'Catálogo maestro con modo de venta, variantes, tallas/colores y campo extra' },
  { name: 'product_barcodes', role: 'Múltiples códigos alternativos por producto (EAN/UPC/Code128/QR)' },
  { name: 'branch_inventories', role: 'Existencias y stock mínimo independientes por sucursal y producto' },
  { name: 'inventory_movements', role: 'Kardex por sucursal: entradas, mermas, ventas y traspasos' },
  { name: 'customers', role: 'Directorio de clientes asociado al historial de compras' },
  { name: 'suppliers', role: 'Proveedores y catálogo suministrado' },
  { name: 'cash_shifts', role: 'Turnos de caja por sucursal y terminal POS con cortes y diferencias' },
  { name: 'cash_movements', role: 'Ingresos, retiros, devoluciones y traslados de efectivo entre cajas' },
  { name: 'sales', role: 'Tickets con idempotencyKey, sucursal, caja y estado de sincronización' },
  { name: 'sale_items', role: 'Partidas vendidas con precio, costo unitario y descuento histórico' },
  { name: 'payments', role: 'Desglose por método de pago (efectivo, tarjeta, transferencia, mixto)' },
  { name: 'inventory_transfers', role: 'Traspasos inter-sucursal (Borrador, Pendiente, Autorizado, En tránsito, Recibido)' },
  { name: 'inventory_transfer_items', role: 'Cantidades solicitadas, despachadas y recibidas con discrepancias' },
  { name: 'sync_outbox', role: 'Cola local offline-first de mutaciones pendientes por sincronizar' },
  { name: 'sync_state', role: 'Última versión confirmada por el servidor central y estado de enlace' }
];

const DEPENDENCIES = [
  { lib: 'Kotlin & Compose Compiler', version: '2.0.21', purpose: 'Lenguaje principal y UI declarativa Material 3' },
  { lib: 'Android Gradle Plugin / Gradle', version: '8.7.2 / 8.9', purpose: 'Compilación modular con Version Catalog' },
  { lib: 'Room + KSP', version: '2.6.1', purpose: 'Base SQLite local con 22 tablas y transacciones ACID' },
  { lib: 'Dagger Hilt', version: '2.52', purpose: 'Inyección de dependencias para repositorios y ViewModels' },
  { lib: 'Preferences DataStore', version: '1.1.1', purpose: 'Contexto activo, URL central, impresora y giro comercial' },
  { lib: 'CameraX + ML Kit Barcode', version: '1.4.0 / 17.3.0', purpose: 'Lector multi-formato 100% offline desde cámara' },
  { lib: 'Kotlinx Serialization', version: '1.7.3', purpose: 'Payloads de sincronización y respaldos ZIP/JSON' }
];

export function ArchitectureView({ tree, onNavigate }: ArchitectureViewProps) {
  const fileCount = tree?.fileCount ?? 0;
  const totalLines = tree?.totalLines ?? 0;
  const testFiles = tree?.files.filter((f) => f.moduleGroup === 'Pruebas').length ?? 0;

  const [syncStatus, setSyncStatus] = useState<SyncStatusResponse | null>(null);
  const [syncLoading, setSyncLoading] = useState(true);
  const [syncError, setSyncError] = useState<string | null>(null);

  const loadSyncStatus = useCallback(async () => {
    setSyncLoading(true);
    setSyncError(null);
    try {
      const res = await fetch('/api/sync/status');
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = (await res.json()) as SyncStatusResponse;
      setSyncStatus(data);
    } catch {
      setSyncError('No se pudo consultar el estado del servidor central.');
    } finally {
      setSyncLoading(false);
    }
  }, []);

  useEffect(() => {
    loadSyncStatus();
  }, [loadSyncStatus]);

  return (
    <div className="mx-auto max-w-[1440px] px-6 py-8 space-y-10">
      <section className="flex flex-col lg:flex-row lg:items-end lg:justify-between gap-6 border-b border-slate-200 pb-8">
        <div className="flex flex-col sm:flex-row sm:items-center gap-6 max-w-4xl">
          <div className="shrink-0 rounded-2xl border border-slate-200 bg-white p-2.5 w-24 h-24 sm:w-28 sm:h-28 flex items-center justify-center">
            <img
              src="/assets/aistudio/Proyecto_DRK_icono_1024_0b1ddbfe.png"
              alt="Icono de Punto de Venta DRK"
              referrerPolicy="no-referrer"
              className="h-full w-full object-contain"
            />
          </div>
          <div className="space-y-2.5">
            <p className="text-xs font-medium text-teal-700">
              Android Nativo · Multi-Sucursal · Multi-Caja · Offline-First + Sync Central
            </p>
            <h1 className="text-3xl sm:text-4xl font-bold tracking-tight text-slate-900 text-balance">
              Punto de Venta DRK
            </h1>
            <p className="text-base text-slate-600 leading-relaxed">
              Arquitectura empresarial para Android en Kotlin y Jetpack Compose con operación 100% local sin internet, lector de códigos de barras ML Kit, 17 giros comerciales configurables, múltiples sucursales y cajas, traspasos de inventario y sincronización incremental con este servidor central.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-3 shrink-0">
          <button
            type="button"
            onClick={() => onNavigate('code')}
            className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-semibold text-slate-800 hover:bg-slate-50 transition-colors cursor-pointer whitespace-nowrap"
          >
            Explorar archivos
          </button>
          <button
            type="button"
            onClick={() => onNavigate('simulator')}
            className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 transition-colors cursor-pointer whitespace-nowrap"
          >
            Probar simulador TPV
          </button>
        </div>
      </section>

      <section className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <p className="text-xs text-slate-500">Archivos del proyecto</p>
          <p className="mt-2 text-2xl font-bold text-slate-900 tabular-nums">{fileCount}</p>
          <p className="mt-1 text-xs text-slate-500">Kotlin, Gradle, XML, YAML y guías</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <p className="text-xs text-slate-500">Líneas de código y docs</p>
          <p className="mt-2 text-2xl font-bold text-slate-900 tabular-nums">{totalLines.toLocaleString()}</p>
          <p className="mt-1 text-xs text-slate-500">Implementación modular completa</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <p className="text-xs text-slate-500">Tablas SQLite (Room v2)</p>
          <p className="mt-2 text-2xl font-bold text-slate-900 tabular-nums">22</p>
          <p className="mt-1 text-xs text-slate-500">Multi-sucursal, traspasos y outbox</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-5">
          <p className="text-xs text-slate-500">Giros y suites JUnit4</p>
          <p className="mt-2 text-2xl font-bold text-slate-900 tabular-nums">17 / {testFiles}</p>
          <p className="mt-1 text-xs text-slate-500">Giros adaptables y pruebas unitarias</p>
        </div>
      </section>

      <section className="rounded-xl border border-slate-200 bg-white overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200 px-6 py-4">
          <div>
            <h2 className="text-base font-semibold text-slate-900">Monitor del Servidor Central de Sincronización</h2>
            <p className="text-xs text-slate-500">
              Endpoints activos: POST /api/sync/push · GET /api/sync/pull · GET /api/sync/status
            </p>
          </div>
          <button
            type="button"
            onClick={loadSyncStatus}
            disabled={syncLoading}
            className="inline-flex items-center gap-2 rounded-lg border border-slate-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-slate-800 hover:bg-slate-50 transition-colors cursor-pointer whitespace-nowrap disabled:opacity-60"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${syncLoading ? 'animate-spin' : ''}`} />
            <span>Actualizar</span>
          </button>
        </div>

        {syncError ? (
          <div className="px-6 py-6 text-sm text-red-700">{syncError}</div>
        ) : syncLoading && !syncStatus ? (
          <div className="px-6 py-6 text-sm text-slate-500">Consultando estado de sincronización...</div>
        ) : syncStatus ? (
          <div className="divide-y divide-slate-200">
            <div className="grid grid-cols-2 sm:grid-cols-4 divide-y sm:divide-y-0 sm:divide-x divide-slate-200">
              <div className="px-6 py-4">
                <p className="text-xs text-slate-500">Versión del servidor</p>
                <p className="mt-1 font-mono text-lg font-bold text-slate-900 tabular-nums">v{syncStatus.serverVersion}</p>
              </div>
              <div className="px-6 py-4">
                <p className="text-xs text-slate-500">Eventos procesados</p>
                <p className="mt-1 font-mono text-lg font-bold text-slate-900 tabular-nums">{syncStatus.totalEvents}</p>
              </div>
              <div className="px-6 py-4">
                <p className="text-xs text-slate-500">Sucursales / Cajas</p>
                <p className="mt-1 font-mono text-lg font-bold text-slate-900 tabular-nums">
                  {syncStatus.branchesSeen.length} / {syncStatus.terminalsSeen.length}
                </p>
              </div>
              <div className="px-6 py-4">
                <p className="text-xs text-slate-500">Conflictos no destructivos</p>
                <p className="mt-1 font-mono text-lg font-bold text-slate-900 tabular-nums">{syncStatus.conflictsCount}</p>
              </div>
            </div>

            {syncStatus.recentEvents.length === 0 ? (
              <div className="px-6 py-6 text-sm text-slate-500">
                Aún no se han recibido eventos desde dispositivos Android. Configura la URL de este servidor en Ajustes de la app para comenzar a sincronizar.
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="bg-slate-50 text-xs text-slate-500 border-b border-slate-200">
                    <tr>
                      <th className="px-6 py-2.5 font-medium">Versión</th>
                      <th className="px-6 py-2.5 font-medium">Entidad</th>
                      <th className="px-6 py-2.5 font-medium">Operación</th>
                      <th className="px-6 py-2.5 font-medium">Sucursal / Caja</th>
                      <th className="px-6 py-2.5 font-medium">Recibido</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 tabular-nums">
                    {syncStatus.recentEvents.slice(0, 8).map((evt) => (
                      <tr key={`${evt.globalId}-${evt.serverVersion}`} className="hover:bg-slate-50">
                        <td className="px-6 py-2.5 font-mono text-xs text-slate-900">#{evt.serverVersion}</td>
                        <td className="px-6 py-2.5 font-mono text-xs font-semibold text-teal-800">{evt.entityType}</td>
                        <td className="px-6 py-2.5 text-xs text-slate-700">{evt.operation}</td>
                        <td className="px-6 py-2.5 text-xs text-slate-600">
                          Sucursal {evt.branchId ?? '-'} · Caja {evt.posTerminalId ?? '-'}
                        </td>
                        <td className="px-6 py-2.5 font-mono text-xs text-slate-500">
                          {new Date(evt.receivedAtEpochMillis).toLocaleTimeString('es-MX')}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        ) : null}
      </section>

      <section className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {ARCHITECTURE_LAYERS.map((layer) => (
          <div key={layer.title} className="rounded-xl border border-slate-200 bg-white p-6 space-y-2">
            <h2 className="text-base font-semibold text-slate-900">{layer.title}</h2>
            <p className="font-mono text-xs text-teal-700">{layer.packages}</p>
            <p className="text-sm text-slate-600 leading-relaxed">{layer.detail}</p>
          </div>
        ))}
      </section>

      <section className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        <div className="lg:col-span-7 rounded-xl border border-slate-200 bg-white overflow-hidden">
          <div className="border-b border-slate-200 px-6 py-4">
            <h2 className="text-base font-semibold text-slate-900">Esquema de base de datos Room v2 (22 tablas)</h2>
          </div>
          <div className="overflow-x-auto max-h-[540px]">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs text-slate-500 sticky top-0">
                <tr>
                  <th className="px-6 py-3 font-medium">Tabla</th>
                  <th className="px-6 py-3 font-medium">Responsabilidad</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {ROOM_TABLES.map((t) => (
                  <tr key={t.name} className="hover:bg-slate-50">
                    <td className="px-6 py-2.5 font-mono text-xs font-semibold text-slate-900 whitespace-nowrap">{t.name}</td>
                    <td className="px-6 py-2.5 text-slate-600">{t.role}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        <div className="lg:col-span-5 rounded-xl border border-slate-200 bg-white overflow-hidden">
          <div className="border-b border-slate-200 px-6 py-4">
            <h2 className="text-base font-semibold text-slate-900">Dependencias estables (libs.versions.toml)</h2>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-slate-200 bg-slate-50 text-xs text-slate-500">
                <tr>
                  <th className="px-5 py-3 font-medium">Librería</th>
                  <th className="px-5 py-3 font-medium">Versión</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {DEPENDENCIES.map((d) => (
                  <tr key={d.lib} className="hover:bg-slate-50">
                    <td className="px-5 py-3">
                      <p className="font-medium text-slate-900">{d.lib}</p>
                      <p className="text-xs text-slate-500">{d.purpose}</p>
                    </td>
                    <td className="px-5 py-3 font-mono text-xs text-slate-700 tabular-nums whitespace-nowrap">{d.version}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </section>
    </div>
  );
}
