export type ActiveSection = 'architecture' | 'code' | 'simulator' | 'docs';

export interface ProjectFileNode {
  path: string;
  name: string;
  moduleGroup: string;
  extension: string;
  sizeBytes: number;
  lines: number;
}

export interface ProjectTreeResponse {
  projectName: string;
  fileCount: number;
  totalLines: number;
  totalBytes: number;
  files: ProjectFileNode[];
}

export interface SyncStatusEvent {
  globalId: string;
  companyId: number;
  branchId?: number | null;
  posTerminalId?: number | null;
  entityType: string;
  entityGlobalId: string;
  operation: string;
  version: number;
  serverVersion: number;
  receivedAtEpochMillis: number;
}

export interface SyncStatusResponse {
  serverVersion: number;
  totalEvents: number;
  companiesCount: number;
  branchesSeen: Array<{ companyId: number; branchId: number; name: string; lastSeenAt: number }>;
  terminalsSeen: Array<{ companyId: number; branchId: number; posTerminalId: number; lastSeenAt: number }>;
  countsByEntityType: Record<string, number>;
  conflictsCount: number;
  recentEvents: SyncStatusEvent[];
  lastPushAt: number | null;
}
