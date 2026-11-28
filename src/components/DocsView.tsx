import { useEffect, useState } from 'react';

const DOC_TABS = [
  { id: 'install', label: 'Manual de instalación', path: 'android-pos/docs/MANUAL_INSTALACION.md' },
  { id: 'user', label: 'Manual de usuario', path: 'android-pos/docs/MANUAL_USUARIO.md' },
  { id: 'build', label: 'Compilación y APK', path: 'android-pos/docs/COMPILACION_APK.md' },
  { id: 'printer', label: 'Pruebas Bluetooth ESC/POS', path: 'android-pos/docs/PRUEBAS_IMPRESORA_BLUETOOTH.md' }
];

export function DocsView() {
  const [activeDoc, setActiveDoc] = useState(DOC_TABS[0]);
  const [content, setContent] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let mounted = true;
    setLoading(true);
    fetch(`/api/project/file?path=${encodeURIComponent(activeDoc.path)}`)
      .then((res) => res.json())
      .then((data) => {
        if (mounted) {
          setContent(data.content || '');
          setLoading(false);
        }
      })
      .catch(() => {
        if (mounted) {
          setContent('No se pudo cargar la documentación.');
          setLoading(false);
        }
      });
    return () => {
      mounted = false;
    };
  }, [activeDoc]);

  return (
    <div className="mx-auto max-w-[1100px] px-6 py-8 space-y-6">
      <div className="flex flex-wrap items-center gap-2 border-b border-slate-200 pb-4">
        {DOC_TABS.map((tab) => {
          const isActive = activeDoc.id === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveDoc(tab)}
              className={`rounded-lg px-3.5 py-2 text-xs font-semibold transition-colors cursor-pointer whitespace-nowrap ${
                isActive ? 'bg-slate-900 text-white' : 'bg-white border border-slate-200 text-slate-700 hover:bg-slate-50'
              }`}
            >
              {tab.label}
            </button>
          );
        })}
      </div>

      <article className="rounded-xl border border-slate-200 bg-white p-6 sm:p-8">
        {loading ? (
          <p className="text-sm text-slate-500">Cargando documento...</p>
        ) : (
          <pre className="font-sans text-sm leading-7 text-slate-800 whitespace-pre-wrap">{content}</pre>
        )}
      </article>
    </div>
  );
}
