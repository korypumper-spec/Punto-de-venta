import express from 'express';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import JSZip from 'jszip';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;
const ANDROID_ROOT = path.resolve(__dirname, 'android-pos');
const WORKFLOW_FILE = path.resolve(__dirname, '.github/workflows/android.yml');
const SYNC_DATA_DIR = path.resolve(__dirname, '.sync-data');
const SYNC_STORE_FILE = path.join(SYNC_DATA_DIR, 'sync-store.json');

interface ProjectFileNode {
  path: string;
  name: string;
  moduleGroup: string;
  extension: string;
  sizeBytes: number;
  lines: number;
}

interface SyncMutationDto {
  globalId: string;
  companyId: number;
  branchId?: number | null;
  posTerminalId?: number | null;
  entityType: string;
  entityGlobalId: string;
  operation: string;
  payloadJson: string;
  version: number;
  createdAtEpochMillis: number;
}

interface SyncPushRequest {
  companyId: number;
  companyGlobalId?: string;
  branchId?: number;
  posTerminalId?: number;
  mutations: SyncMutationDto[];
}

interface StoredSyncEvent extends SyncMutationDto {
  serverVersion: number;
  receivedAtEpochMillis: number;
}

interface SyncAckDto {
  globalId: string;
  status: 'SYNCED' | 'CONFLICT' | 'REJECTED';
  serverVersion: number;
  message?: string | null;
}

interface TerminalPresence {
  companyId: number;
  branchId: number;
  posTerminalId: number;
  lastSeenAt: number;
}

interface BranchSummary {
  companyId: number;
  branchId: number;
  name: string;
  lastSeenAt: number;
}

interface PersistedSyncStore {
  serverVersion: number;
  lastPushAt: number | null;
  conflictsCount: number;
  processedMutationIds: Record<string, SyncAckDto>;
  entityVersions: Record<string, number>;
  events: StoredSyncEvent[];
  branches: Record<string, BranchSummary>;
  terminals: Record<string, TerminalPresence>;
}

function defaultSyncStore(): PersistedSyncStore {
  return {
    serverVersion: 0,
    lastPushAt: null,
    conflictsCount: 0,
    processedMutationIds: {},
    entityVersions: {},
    events: [],
    branches: {},
    terminals: {}
  };
}

function loadSyncStore(): PersistedSyncStore {
  try {
    if (fs.existsSync(SYNC_STORE_FILE)) {
      const raw = fs.readFileSync(SYNC_STORE_FILE, 'utf-8');
      const parsed = JSON.parse(raw) as Partial<PersistedSyncStore>;
      return {
        ...defaultSyncStore(),
        ...parsed,
        processedMutationIds: parsed.processedMutationIds || {},
        entityVersions: parsed.entityVersions || {},
        events: Array.isArray(parsed.events) ? parsed.events : [],
        branches: parsed.branches || {},
        terminals: parsed.terminals || {}
      };
    }
  } catch {
    // Fallback to clean store if corrupted
  }
  return defaultSyncStore();
}

function saveSyncStore(store: PersistedSyncStore): void {
  if (!fs.existsSync(SYNC_DATA_DIR)) {
    fs.mkdirSync(SYNC_DATA_DIR, { recursive: true });
  }
  const tempFile = `${SYNC_STORE_FILE}.tmp`;
  fs.writeFileSync(tempFile, JSON.stringify(store, null, 2), 'utf-8');
  fs.renameSync(tempFile, SYNC_STORE_FILE);
}

function classifyModule(relPath: string): string {
  if (relPath.startsWith('.github/')) return 'GitHub Actions';
  if (relPath.startsWith('android-pos/docs/') || relPath.endsWith('README.md')) return 'Documentación';
  if (relPath.includes('/src/test/')) return 'Pruebas';
  if (relPath.endsWith('.gradle.kts') || relPath.endsWith('.toml') || relPath.endsWith('.properties') || relPath.endsWith('gradlew') || relPath.endsWith('gradlew.bat')) {
    return 'Gradle y Build';
  }
  if (relPath.includes('/res/') || relPath.endsWith('AndroidManifest.xml')) return 'Manifiesto y Recursos';
  if (relPath.includes('/authentication/') || relPath.includes('/users/')) return 'Seguridad y Usuarios';
  if (relPath.includes('/database/') || relPath.includes('/core/')) return 'Base de Datos y Core';
  if (relPath.includes('/sync/')) return 'Sincronización';
  if (relPath.includes('/transfers/')) return 'Traspasos y Sucursales';
  if (relPath.includes('/central/')) return 'Administración Central';
  if (relPath.includes('/printer/')) return 'Impresora ESC/POS';
  if (relPath.includes('/backup/')) return 'Respaldos';
  if (relPath.includes('/sales/') || relPath.includes('/products/') || relPath.includes('/inventory/')) return 'Ventas e Inventario';
  if (relPath.includes('/reports/')) return 'Caja y Reportes';
  if (relPath.includes('/customers/') || relPath.includes('/settings/')) return 'Clientes y Configuración';
  return 'Navegación y App';
}

const BINARY_EXTENSIONS = new Set(['png', 'jpg', 'jpeg', 'webp', 'gif', 'ico', 'jar', 'keystore', 'jks']);

function collectProjectFiles(): ProjectFileNode[] {
  const results: ProjectFileNode[] = [];

  function walk(dir: string) {
    if (!fs.existsSync(dir)) return;
    const entries = fs.readdirSync(dir, { withFileTypes: true });
    for (const entry of entries) {
      const fullPath = path.join(dir, entry.name);
      if (entry.isDirectory()) {
        if (entry.name === 'build' || entry.name === '.gradle') continue;
        walk(fullPath);
      } else {
        const relPath = path.relative(__dirname, fullPath).replace(/\\/g, '/');
        const ext = (path.extname(entry.name).replace('.', '') || 'file').toLowerCase();
        const isBinary = BINARY_EXTENSIONS.has(ext);
        if (isBinary) {
          const stat = fs.statSync(fullPath);
          results.push({
            path: relPath,
            name: entry.name,
            moduleGroup: classifyModule(relPath),
            extension: ext,
            sizeBytes: stat.size,
            lines: 0
          });
        } else {
          const content = fs.readFileSync(fullPath, 'utf-8');
          results.push({
            path: relPath,
            name: entry.name,
            moduleGroup: classifyModule(relPath),
            extension: ext,
            sizeBytes: Buffer.byteLength(content, 'utf-8'),
            lines: content.split('\n').length
          });
        }
      }
    }
  }

  walk(ANDROID_ROOT);
  if (fs.existsSync(WORKFLOW_FILE)) {
    const content = fs.readFileSync(WORKFLOW_FILE, 'utf-8');
    results.push({
      path: '.github/workflows/android.yml',
      name: 'android.yml',
      moduleGroup: 'GitHub Actions',
      extension: 'yml',
      sizeBytes: Buffer.byteLength(content, 'utf-8'),
      lines: content.split('\n').length
    });
  }

  return results.sort((a, b) => a.path.localeCompare(b.path));
}

function resolveSafeProjectFile(requestedPath: string): string | null {
  if (!requestedPath || requestedPath.includes('\0')) return null;
  const normalized = requestedPath.replace(/^\/+/, '');
  if (!normalized.startsWith('android-pos/') && normalized !== '.github/workflows/android.yml') {
    return null;
  }
  const abs = path.resolve(__dirname, normalized);
  if (!abs.startsWith(ANDROID_ROOT + path.sep) && abs !== WORKFLOW_FILE) {
    return null;
  }
  if (!fs.existsSync(abs) || fs.statSync(abs).isDirectory()) {
    return null;
  }
  return abs;
}

const IMMUTABLE_APPEND_ONLY_ENTITIES = new Set(['SALE', 'INVENTORY_MOVEMENT', 'CASH_SHIFT']);

async function startServer() {
  const app = express();
  app.use(express.json({ limit: '5mb' }));

  const syncStore = loadSyncStore();

  app.post('/api/sync/push', (req, res) => {
    const body = req.body as Partial<SyncPushRequest> | undefined;
    if (!body || typeof body.companyId !== 'number' || !Array.isArray(body.mutations)) {
      res.status(400).json({ error: 'Solicitud inválida: companyId y mutations son requeridos' });
      return;
    }

    const now = Date.now();
    const companyId = body.companyId;
    if (typeof body.branchId === 'number' && typeof body.posTerminalId === 'number') {
      const tKey = `${companyId}:${body.branchId}:${body.posTerminalId}`;
      syncStore.terminals[tKey] = {
        companyId,
        branchId: body.branchId,
        posTerminalId: body.posTerminalId,
        lastSeenAt: now
      };
      const bKey = `${companyId}:${body.branchId}`;
      if (!syncStore.branches[bKey]) {
        syncStore.branches[bKey] = {
          companyId,
          branchId: body.branchId,
          name: `Sucursal #${body.branchId}`,
          lastSeenAt: now
        };
      } else {
        syncStore.branches[bKey].lastSeenAt = now;
      }
    }

    const acks: SyncAckDto[] = [];

    for (const mut of body.mutations) {
      if (!mut || typeof mut.globalId !== 'string' || !mut.entityType || !mut.entityGlobalId) {
        continue;
      }

      const existingAck = syncStore.processedMutationIds[mut.globalId];
      if (existingAck) {
        acks.push(existingAck);
        continue;
      }

      const entityKey = `${companyId}:${mut.entityType}:${mut.entityGlobalId}`;
      const currentEntityVersion = syncStore.entityVersions[entityKey] ?? 0;

      // Regla no destructiva: ventas y movimientos históricos nunca se eliminan ni sobrescriben
      if (IMMUTABLE_APPEND_ONLY_ENTITIES.has(mut.entityType) && mut.operation === 'DELETE') {
        syncStore.conflictsCount += 1;
        const conflictAck: SyncAckDto = {
          globalId: mut.globalId,
          status: 'CONFLICT',
          serverVersion: syncStore.serverVersion,
          message: `Entidad inmutable ${mut.entityType} no admite eliminación destructiva`
        };
        syncStore.processedMutationIds[mut.globalId] = conflictAck;
        acks.push(conflictAck);
        continue;
      }

      // Conflicto de versión optimista para catálogo/sucursales (no destructivo)
      if (!IMMUTABLE_APPEND_ONLY_ENTITIES.has(mut.entityType) && mut.version < currentEntityVersion) {
        syncStore.conflictsCount += 1;
        const conflictAck: SyncAckDto = {
          globalId: mut.globalId,
          status: 'CONFLICT',
          serverVersion: syncStore.serverVersion,
          message: `Versión obsoleta (${mut.version} < ${currentEntityVersion}); conserva versión central`
        };
        syncStore.processedMutationIds[mut.globalId] = conflictAck;
        acks.push(conflictAck);
        continue;
      }

      syncStore.serverVersion += 1;
      syncStore.entityVersions[entityKey] = Math.max(currentEntityVersion, mut.version);

      // Extraer nombre de sucursal si el payload es BRANCH
      if (mut.entityType === 'BRANCH') {
        try {
          const branchPayload = JSON.parse(mut.payloadJson) as { id?: number; commercialName?: string };
          const branchNum = mut.branchId ?? branchPayload.id ?? 1;
          const bKey = `${companyId}:${branchNum}`;
          syncStore.branches[bKey] = {
            companyId,
            branchId: branchNum,
            name: branchPayload.commercialName || `Sucursal #${branchNum}`,
            lastSeenAt: now
          };
        } catch {
          // Ignore malformed optional name
        }
      }

      const storedEvent: StoredSyncEvent = {
        ...mut,
        companyId,
        serverVersion: syncStore.serverVersion,
        receivedAtEpochMillis: now
      };
      syncStore.events.push(storedEvent);
      if (syncStore.events.length > 5000) {
        syncStore.events.splice(0, syncStore.events.length - 5000);
      }

      const syncedAck: SyncAckDto = {
        globalId: mut.globalId,
        status: 'SYNCED',
        serverVersion: syncStore.serverVersion,
        message: null
      };
      syncStore.processedMutationIds[mut.globalId] = syncedAck;
      acks.push(syncedAck);
    }

    syncStore.lastPushAt = now;
    saveSyncStore(syncStore);

    res.json({
      serverVersion: syncStore.serverVersion,
      acks
    });
  });

  app.get('/api/sync/pull', (req, res) => {
    const companyId = Number(req.query.companyId ?? 1);
    const sinceVersion = Number(req.query.sinceVersion ?? 0);
    const excludeTerminalId = req.query.excludeTerminalId !== undefined ? Number(req.query.excludeTerminalId) : null;

    const events = syncStore.events
      .filter((evt) => {
        if (evt.companyId !== companyId) return false;
        if (evt.serverVersion <= sinceVersion) return false;
        if (excludeTerminalId !== null && !Number.isNaN(excludeTerminalId) && evt.posTerminalId === excludeTerminalId) {
          return false;
        }
        return true;
      })
      .map(({ serverVersion: _sv, receivedAtEpochMillis: _rec, ...dto }) => dto);

    res.json({
      serverVersion: syncStore.serverVersion,
      events
    });
  });

  app.get('/api/sync/status', (_req, res) => {
    const countsByEntityType: Record<string, number> = {};
    const companies = new Set<number>();
    for (const evt of syncStore.events) {
      companies.add(evt.companyId);
      countsByEntityType[evt.entityType] = (countsByEntityType[evt.entityType] ?? 0) + 1;
    }

    res.json({
      serverVersion: syncStore.serverVersion,
      totalEvents: syncStore.events.length,
      companiesCount: companies.size,
      branchesSeen: Object.values(syncStore.branches).sort((a, b) => a.branchId - b.branchId),
      terminalsSeen: Object.values(syncStore.terminals).sort((a, b) => b.lastSeenAt - a.lastSeenAt),
      countsByEntityType,
      conflictsCount: syncStore.conflictsCount,
      recentEvents: syncStore.events.slice(-25).reverse(),
      lastPushAt: syncStore.lastPushAt
    });
  });

  app.get('/api/project/tree', (_req, res) => {
    const files = collectProjectFiles();
    const totalLines = files.reduce((acc, f) => acc + f.lines, 0);
    const totalBytes = files.reduce((acc, f) => acc + f.sizeBytes, 0);
    res.json({
      projectName: 'Punto de Venta DRK',
      fileCount: files.length,
      totalLines,
      totalBytes,
      files
    });
  });

  app.get('/api/project/file', (req, res) => {
    const relPath = typeof req.query.path === 'string' ? req.query.path : '';
    const absPath = resolveSafeProjectFile(relPath);
    if (!absPath) {
      res.status(404).json({ error: 'Archivo no encontrado o fuera de alcance' });
      return;
    }
    const ext = path.extname(absPath).replace('.', '').toLowerCase();
    if (BINARY_EXTENSIONS.has(ext)) {
      const buf = fs.readFileSync(absPath);
      const imageExtensions = new Set(['png', 'jpg', 'jpeg', 'webp', 'gif', 'ico']);
      if (imageExtensions.has(ext)) {
        const mime = ext === 'jpg' ? 'image/jpeg' : ext === 'ico' ? 'image/x-icon' : `image/${ext}`;
        res.json({
          path: relPath,
          isBinary: true,
          dataUrl: `data:${mime};base64,${buf.toString('base64')}`,
          content: ''
        });
      } else {
        res.json({ path: relPath, isBinary: true, content: 'Archivo binario no editable.' });
      }
      return;
    }
    const content = fs.readFileSync(absPath, 'utf-8');
    res.json({ path: relPath, isBinary: false, content });
  });

  app.get('/api/project/download-zip', async (_req, res) => {
    try {
      const zip = new JSZip();
      const files = collectProjectFiles();
      for (const file of files) {
        const abs = resolveSafeProjectFile(file.path);
        if (abs) {
          const data = fs.readFileSync(abs);
          const isExecutable = file.path.endsWith('gradlew');
          zip.file(file.path, data, isExecutable ? { unixPermissions: '755' } : undefined);
        }
      }
      const buffer = await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' });
      res.setHeader('Content-Type', 'application/zip');
      res.setHeader('Content-Disposition', 'attachment; filename="Punto-de-Venta-DRK-Android.zip"');
      res.send(buffer);
    } catch {
      res.status(500).json({ error: 'No se pudo generar el archivo ZIP' });
    }
  });

  if (process.env.NODE_ENV === 'production') {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa'
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Punto de Venta DRK workspace & central sync server listening on http://localhost:${PORT}`);
  });
}

startServer();
