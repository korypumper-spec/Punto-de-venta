import { ActiveSection } from '../types/project';

interface TopBarProps {
  activeSection: ActiveSection;
  onSelectSection: (section: ActiveSection) => void;
  onDownloadZip: () => void;
}

const NAV_ITEMS: { id: ActiveSection; label: string }[] = [
  { id: 'architecture', label: 'Arquitectura' },
  { id: 'code', label: 'Código fuente' },
  { id: 'simulator', label: 'Simulador TPV' },
  { id: 'docs', label: 'Documentación' }
];

export function TopBar({ activeSection, onSelectSection, onDownloadZip }: TopBarProps) {
  return (
    <header className="sticky top-0 z-30 border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-[1440px] items-center justify-between gap-8 px-6 py-3.5">
        <a
          href="#architecture"
          onClick={(e) => {
            e.preventDefault();
            onSelectSection('architecture');
          }}
          className="inline-flex items-center gap-2.5 text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap shrink-0"
        >
          <img
            src="/assets/aistudio/Proyecto_DRK_icono_1024_0b1ddbfe.png"
            alt="Punto de Venta DRK"
            referrerPolicy="no-referrer"
            className="h-8 w-8 rounded-lg border border-slate-200 bg-white object-contain p-0.5 shrink-0"
          />
          <span>Punto de Venta DRK</span>
        </a>

        <nav aria-label="Secciones principales" className="hidden md:flex items-center gap-6">
          {NAV_ITEMS.map((item) => {
            const isActive = activeSection === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectSection(item.id)}
                className={`text-sm font-medium transition-colors whitespace-nowrap shrink-0 cursor-pointer pb-0.5 border-b-2 ${
                  isActive
                    ? 'text-teal-700 border-teal-700'
                    : 'text-slate-600 border-transparent hover:text-slate-900'
                }`}
              >
                {item.label}
              </button>
            );
          })}
        </nav>

        <div className="shrink-0">
          <button
            type="button"
            onClick={onDownloadZip}
            className="rounded-lg bg-teal-700 px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-teal-800 whitespace-nowrap shrink-0 cursor-pointer"
          >
            Descargar ZIP
          </button>
        </div>
      </div>

      <nav className="flex md:hidden items-center gap-4 overflow-x-auto border-t border-slate-100 px-6 py-2">
        {NAV_ITEMS.map((item) => {
          const isActive = activeSection === item.id;
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelectSection(item.id)}
              className={`text-xs font-medium whitespace-nowrap shrink-0 py-1 ${
                isActive ? 'text-teal-700 font-semibold' : 'text-slate-600'
              }`}
            >
              {item.label}
            </button>
          );
        })}
      </nav>
    </header>
  );
}
