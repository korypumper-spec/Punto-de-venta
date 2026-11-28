import { useEffect, useState } from 'react';
import { TopBar } from './components/TopBar';
import { ArchitectureView } from './components/ArchitectureView';
import { CodeExplorerView } from './components/CodeExplorerView';
import { PosSimulatorView } from './components/PosSimulatorView';
import { DocsView } from './components/DocsView';
import { ActiveSection, ProjectTreeResponse } from './types/project';

export default function App() {
  const [activeSection, setActiveSection] = useState<ActiveSection>('architecture');
  const [tree, setTree] = useState<ProjectTreeResponse | null>(null);
  const [showStartupSplash, setShowStartupSplash] = useState(true);

  useEffect(() => {
    fetch('/api/project/tree')
      .then((res) => res.json())
      .then((data: ProjectTreeResponse) => setTree(data))
      .catch(() => setTree(null));
  }, []);

  useEffect(() => {
    if (!showStartupSplash) return;
    const timer = window.setTimeout(() => setShowStartupSplash(false), 1600);
    return () => window.clearTimeout(timer);
  }, [showStartupSplash]);

  const handleDownloadZip = () => {
    window.location.href = '/api/project/download-zip';
  };

  if (showStartupSplash) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center bg-white px-6 text-center">
        <div className="max-w-sm w-full flex flex-col items-center space-y-5">
          <img
            src="/assets/aistudio/Proyecto_DRK_icono_1024_0b1ddbfe.png"
            alt="Punto de Venta DRK"
            referrerPolicy="no-referrer"
            className="h-56 w-56 rounded-2xl object-contain bg-white"
          />
          <div className="space-y-1">
            <h1 className="text-2xl font-bold tracking-tight text-slate-900">Punto de Venta DRK</h1>
            <p className="text-sm text-slate-500">Sistema POS Android · Offline-First</p>
          </div>
          <div className="h-1 w-44 overflow-hidden rounded-full bg-slate-100">
            <div className="h-full w-2/3 rounded-full bg-teal-700 animate-pulse" />
          </div>
          <button
            type="button"
            onClick={() => setShowStartupSplash(false)}
            className="text-xs font-semibold text-teal-700 hover:text-teal-800 cursor-pointer"
          >
            Continuar
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen flex flex-col bg-slate-50 text-slate-900">
      <TopBar
        activeSection={activeSection}
        onSelectSection={setActiveSection}
        onDownloadZip={handleDownloadZip}
      />

      <main className="flex-1">
        {activeSection === 'architecture' && (
          <ArchitectureView tree={tree} onNavigate={setActiveSection} />
        )}
        {activeSection === 'code' && <CodeExplorerView tree={tree} />}
        {activeSection === 'simulator' && <PosSimulatorView />}
        {activeSection === 'docs' && <DocsView />}
      </main>

      <footer className="border-t border-slate-200 bg-white">
        <div className="mx-auto flex max-w-[1440px] flex-wrap items-center justify-between gap-4 px-6 py-4 text-xs text-slate-500">
          <span>Punto de Venta DRK · Kotlin + Jetpack Compose + Room + ESC/POS</span>
          <span>Offline-First · GitHub Actions CI/CD</span>
        </div>
      </footer>
    </div>
  );
}
