import { useEffect, useMemo, useState } from 'react';
import { Check, Copy, Search } from 'lucide-react';
import { ProjectFileNode, ProjectTreeResponse } from '../types/project';

interface CodeExplorerViewProps {
  tree: ProjectTreeResponse | null;
}

export function CodeExplorerView({ tree }: CodeExplorerViewProps) {
  const [search, setSearch] = useState('');
  const [selectedGroup, setSelectedGroup] = useState<string>('Todos');
  const [selectedFile, setSelectedFile] = useState<ProjectFileNode | null>(null);
  const [fileContent, setFileContent] = useState<string>('');
  const [fileImageUrl, setFileImageUrl] = useState<string | null>(null);
  const [loadingFile, setLoadingFile] = useState(false);
  const [copied, setCopied] = useState(false);

  const groups = useMemo(() => {
    if (!tree) return ['Todos'];
    const unique = Array.from(new Set(tree.files.map((f) => f.moduleGroup)));
    return ['Todos', ...unique];
  }, [tree]);

  const filteredFiles = useMemo(() => {
    if (!tree) return [];
    const q = search.trim().toLowerCase();
    return tree.files.filter((f) => {
      const groupOk = selectedGroup === 'Todos' || f.moduleGroup === selectedGroup;
      const queryOk = !q || f.path.toLowerCase().includes(q) || f.moduleGroup.toLowerCase().includes(q);
      return groupOk && queryOk;
    });
  }, [tree, search, selectedGroup]);

  useEffect(() => {
    if (!selectedFile && filteredFiles.length > 0) {
      const preferred =
        filteredFiles.find((f) => f.name === 'SalesRepository.kt') ||
        filteredFiles.find((f) => f.name === 'EscPosCommandBuilder.kt') ||
        filteredFiles[0];
      setSelectedFile(preferred);
    }
  }, [filteredFiles, selectedFile]);

  useEffect(() => {
    if (!selectedFile) return;
    let active = true;
    setLoadingFile(true);
    setFileImageUrl(null);
    fetch(`/api/project/file?path=${encodeURIComponent(selectedFile.path)}`)
      .then((res) => res.json())
      .then((data) => {
        if (active) {
          setFileContent(data.content || '');
          setFileImageUrl(data.dataUrl || null);
          setLoadingFile(false);
        }
      })
      .catch(() => {
        if (active) {
          setFileContent('Error al cargar el archivo.');
          setFileImageUrl(null);
          setLoadingFile(false);
        }
      });
    return () => {
      active = false;
    };
  }, [selectedFile]);

  const handleCopy = () => {
    if (!fileContent) return;
    navigator.clipboard.writeText(fileContent).then(() => {
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    });
  };

  return (
    <div className="mx-auto max-w-[1440px] px-6 py-6">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <aside className="lg:col-span-4 rounded-xl border border-slate-200 bg-white overflow-hidden">
          <div className="border-b border-slate-200 p-4 space-y-3">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Filtrar archivo o paquete..."
                className="w-full rounded-lg border border-slate-200 bg-slate-50 py-2 pl-9 pr-3 text-sm text-slate-900 focus:border-teal-700 focus:bg-white focus:outline-none"
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
              {groups.map((grp) => (
                <button
                  key={grp}
                  type="button"
                  onClick={() => setSelectedGroup(grp)}
                  className={`rounded-md px-2.5 py-1 text-xs font-medium transition-colors cursor-pointer whitespace-nowrap ${
                    selectedGroup === grp
                      ? 'bg-slate-900 text-white'
                      : 'bg-slate-100 text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {grp}
                </button>
              ))}
            </div>
          </div>

          <div className="max-h-[620px] overflow-y-auto divide-y divide-slate-100">
            {filteredFiles.map((file) => {
              const isSelected = selectedFile?.path === file.path;
              return (
                <button
                  key={file.path}
                  type="button"
                  onClick={() => setSelectedFile(file)}
                  className={`w-full text-left px-4 py-2.5 transition-colors cursor-pointer ${
                    isSelected ? 'bg-teal-50' : 'hover:bg-slate-50'
                  }`}
                >
                  <p className={`text-sm font-medium truncate ${isSelected ? 'text-teal-800' : 'text-slate-900'}`}>
                    {file.name}
                  </p>
                  <p className="text-xs text-slate-500 truncate">
                    {file.moduleGroup} · {file.lines} líneas
                  </p>
                </button>
              );
            })}
            {filteredFiles.length === 0 && (
              <p className="p-6 text-sm text-slate-500">No se encontraron archivos con ese criterio.</p>
            )}
          </div>
        </aside>

        <section className="lg:col-span-8 rounded-xl border border-slate-200 bg-white overflow-hidden">
          <div className="flex items-center justify-between gap-4 border-b border-slate-200 px-5 py-3.5 bg-slate-50">
            <div className="min-w-0">
              <p className="font-mono text-xs font-semibold text-slate-900 truncate">
                {selectedFile?.path || 'Selecciona un archivo'}
              </p>
              {selectedFile && (
                <p className="text-xs text-slate-500">
                  {selectedFile.moduleGroup} · {selectedFile.lines} líneas · {(selectedFile.sizeBytes / 1024).toFixed(1)} KB
                </p>
              )}
            </div>
            <button
              type="button"
              onClick={handleCopy}
              disabled={!fileContent}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50 cursor-pointer shrink-0"
            >
              {copied ? <Check className="h-3.5 w-3.5 text-teal-700" /> : <Copy className="h-3.5 w-3.5" />}
              <span>{copied ? 'Copiado' : 'Copiar'}</span>
            </button>
          </div>

          <div className="max-h-[680px] overflow-auto bg-slate-950 p-5 text-slate-100">
            {loadingFile ? (
              <p className="font-mono text-xs text-slate-400">Cargando archivo...</p>
            ) : fileImageUrl ? (
              <div className="flex flex-col items-center justify-center rounded-xl bg-white p-8">
                <img
                  src={fileImageUrl}
                  alt={selectedFile?.name || 'Recurso de imagen'}
                  className="max-h-80 max-w-full object-contain"
                />
                <p className="mt-4 font-mono text-xs text-slate-500">
                  {selectedFile?.path} · {((selectedFile?.sizeBytes || 0) / 1024).toFixed(1)} KB
                </p>
              </div>
            ) : (
              <pre className="font-mono text-xs leading-6 whitespace-pre">{fileContent}</pre>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
