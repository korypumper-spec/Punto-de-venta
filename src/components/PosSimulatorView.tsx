import { useMemo, useState } from 'react';
import { Minus, Plus, Search, Trash2 } from 'lucide-react';

interface SimProduct {
  id: number;
  name: string;
  sku: string;
  barcode: string;
  altBarcodes: string[];
  priceCents: number;
  stockByBranch: Record<string, number>;
  category: string;
  unit: string;
}

interface SimCartItem {
  product: SimProduct;
  quantity: number;
}

const BRANCH_OPTIONS = [
  { id: 'SUC-01', name: 'Sucursal Matriz', terminals: ['Caja 1', 'Caja 2'] },
  { id: 'SUC-02', name: 'Sucursal Norte', terminals: ['Caja 1 Norte'] }
];

const VERTICAL_OPTIONS = [
  'Abarrotes / Minisúper',
  'Ferretería',
  'Farmacia',
  'Ropa y calzado',
  'Restaurante / Cafetería',
  'Comercio general'
];

const CATALOG: SimProduct[] = [
  {
    id: 1,
    name: 'Café Espresso Americano',
    sku: 'CAF-001',
    barcode: '7501000110011',
    altBarcodes: ['CAF-ESP-01'],
    priceCents: 4500,
    stockByBranch: { 'SUC-01': 42, 'SUC-02': 18 },
    category: 'Bebidas',
    unit: 'PZA'
  },
  {
    id: 2,
    name: 'Agua Mineral 600 ml',
    sku: 'AGU-012',
    barcode: '7501000220022',
    altBarcodes: ['PACK-AGU-6'],
    priceCents: 1800,
    stockByBranch: { 'SUC-01': 80, 'SUC-02': 35 },
    category: 'Bebidas',
    unit: 'PZA'
  },
  {
    id: 3,
    name: 'Aceite Sintético 1L',
    sku: 'ACE-104',
    barcode: '7501000330033',
    altBarcodes: ['194500001044'],
    priceCents: 14900,
    stockByBranch: { 'SUC-01': 14, 'SUC-02': 9 },
    category: 'Refacciones',
    unit: 'LT'
  },
  {
    id: 4,
    name: 'Galletas Artesanales 120 g',
    sku: 'PAN-033',
    barcode: '7501000440044',
    altBarcodes: [],
    priceCents: 3200,
    stockByBranch: { 'SUC-01': 26, 'SUC-02': 12 },
    category: 'Panadería',
    unit: 'PZA'
  },
  {
    id: 5,
    name: 'Manzana Gala a granel',
    sku: 'FRU-210',
    barcode: '2000210000001',
    altBarcodes: ['FRU-MAN-KG'],
    priceCents: 5200,
    stockByBranch: { 'SUC-01': 19, 'SUC-02': 24 },
    category: 'Frutería',
    unit: 'KG'
  },
  {
    id: 6,
    name: 'Cuaderno Profesional 100h',
    sku: 'PAP-088',
    barcode: '7501000660066',
    altBarcodes: ['CUAD-PRO-100'],
    priceCents: 4900,
    stockByBranch: { 'SUC-01': 31, 'SUC-02': 15 },
    category: 'Papelería',
    unit: 'PZA'
  }
];

function formatMoney(cents: number): string {
  return `$${(cents / 100).toFixed(2)}`;
}

function padKeyValue(left: string, right: string, cols: number): string {
  const maxLeft = Math.max(1, cols - right.length - 1);
  const cleanLeft = left.length > maxLeft ? left.slice(0, maxLeft) : left;
  const spaces = Math.max(1, cols - cleanLeft.length - right.length);
  return `${cleanLeft}${' '.repeat(spaces)}${right}`;
}

function centerLine(text: string, cols: number): string {
  if (text.length >= cols) return text.slice(0, cols);
  const leftPad = Math.floor((cols - text.length) / 2);
  return `${' '.repeat(leftPad)}${text}`;
}

export function PosSimulatorView() {
  const [branchId, setBranchId] = useState(BRANCH_OPTIONS[0].id);
  const [terminalName, setTerminalName] = useState(BRANCH_OPTIONS[0].terminals[0]);
  const [vertical, setVertical] = useState(VERTICAL_OPTIONS[0]);
  const [query, setQuery] = useState('');
  const [cart, setCart] = useState<SimCartItem[]>([
    { product: CATALOG[0], quantity: 2 },
    { product: CATALOG[2], quantity: 1 }
  ]);
  const [discountInput, setDiscountInput] = useState('0.00');
  const [taxRate, setTaxRate] = useState(16);
  const [taxIncluded, setTaxIncluded] = useState(true);
  const [paperWidth, setPaperWidth] = useState<'58mm' | '80mm'>('58mm');
  const [paymentMethod, setPaymentMethod] = useState<'Efectivo' | 'Tarjeta' | 'Transferencia'>('Efectivo');
  const [receivedInput, setReceivedInput] = useState('300.00');
  const [businessName, setBusinessName] = useState('Comercio Central MX');
  const [ticketFooter, setTicketFooter] = useState('Conserve su ticket para aclaraciones.');

  const activeBranch = BRANCH_OPTIONS.find((b) => b.id === branchId) ?? BRANCH_OPTIONS[0];

  const handleBranchChange = (nextBranchId: string) => {
    setBranchId(nextBranchId);
    const branch = BRANCH_OPTIONS.find((b) => b.id === nextBranchId) ?? BRANCH_OPTIONS[0];
    setTerminalName(branch.terminals[0]);
  };

  const filteredCatalog = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return CATALOG;
    return CATALOG.filter(
      (p) =>
        p.name.toLowerCase().includes(q) ||
        p.sku.toLowerCase().includes(q) ||
        p.barcode.toLowerCase().includes(q) ||
        p.altBarcodes.some((alt) => alt.toLowerCase().includes(q)) ||
        p.category.toLowerCase().includes(q)
    );
  }, [query]);

  const addProduct = (product: SimProduct) => {
    const available = product.stockByBranch[branchId] ?? 0;
    setCart((prev) => {
      const existing = prev.find((item) => item.product.id === product.id);
      if (existing) {
        return prev.map((item) =>
          item.product.id === product.id
            ? { ...item, quantity: Math.min(available, item.quantity + 1) }
            : item
        );
      }
      return [...prev, { product, quantity: 1 }];
    });
  };

  const updateQty = (productId: number, nextQty: number) => {
    if (nextQty <= 0) {
      setCart((prev) => prev.filter((item) => item.product.id !== productId));
      return;
    }
    setCart((prev) =>
      prev.map((item) => {
        if (item.product.id !== productId) return item;
        const available = item.product.stockByBranch[branchId] ?? 0;
        return { ...item, quantity: Math.min(available, nextQty) };
      })
    );
  };

  const totals = useMemo(() => {
    const grossCents = cart.reduce((acc, item) => acc + item.product.priceCents * item.quantity, 0);
    const rawDiscount = Math.round((parseFloat(discountInput) || 0) * 100);
    const discountCents = Math.max(0, Math.min(grossCents, rawDiscount));
    const netCents = Math.max(0, grossCents - discountCents);
    const rate = Math.max(0, Math.min(50, taxRate)) / 100;

    let subtotalCents = netCents;
    let taxCents = 0;
    let totalCents = netCents;

    if (taxIncluded) {
      totalCents = netCents;
      subtotalCents = rate > 0 ? Math.round(totalCents / (1 + rate)) : totalCents;
      taxCents = Math.max(0, totalCents - subtotalCents);
    } else {
      subtotalCents = netCents;
      taxCents = Math.round(subtotalCents * rate);
      totalCents = subtotalCents + taxCents;
    }

    const receivedCents =
      paymentMethod === 'Efectivo'
        ? Math.max(0, Math.round((parseFloat(receivedInput) || 0) * 100))
        : totalCents;
    const changeCents = paymentMethod === 'Efectivo' ? Math.max(0, receivedCents - totalCents) : 0;

    return { subtotalCents, discountCents, taxCents, totalCents, receivedCents, changeCents };
  }, [cart, discountInput, taxRate, taxIncluded, paymentMethod, receivedInput]);

  const thermalPreview = useMemo(() => {
    const cols = paperWidth === '58mm' ? 32 : 48;
    const lines: string[] = [];
    lines.push(centerLine(businessName || 'Mi Comercio', cols));
    lines.push(centerLine('Av. Reforma 123 · Tel 555-0192', cols));
    lines.push('='.repeat(cols));
    lines.push(padKeyValue('Sucursal:', activeBranch.name, cols));
    lines.push(padKeyValue('Caja:', terminalName, cols));
    lines.push(padKeyValue('Ticket:', 'T-20261127-104', cols));
    lines.push(padKeyValue('Cajero:', 'Administrador Maestro', cols));
    lines.push('-'.repeat(cols));
    lines.push(padKeyValue('CANT x DESCRIPCION', 'IMPORTE', cols));
    for (const item of cart) {
      lines.push(item.product.name.slice(0, cols));
      lines.push(
        padKeyValue(
          `  ${item.quantity} ${item.product.unit} x ${formatMoney(item.product.priceCents)}`,
          formatMoney(item.product.priceCents * item.quantity),
          cols
        )
      );
    }
    lines.push('-'.repeat(cols));
    lines.push(padKeyValue('Subtotal:', formatMoney(totals.subtotalCents), cols));
    if (totals.discountCents > 0) {
      lines.push(padKeyValue('Descuentos:', `-${formatMoney(totals.discountCents)}`, cols));
    }
    lines.push(padKeyValue(`IVA (${taxRate}%):`, formatMoney(totals.taxCents), cols));
    lines.push(padKeyValue('TOTAL (MXN):', formatMoney(totals.totalCents), cols));
    lines.push('-'.repeat(cols));
    lines.push(padKeyValue(`Pago (${paymentMethod}):`, formatMoney(totals.receivedCents), cols));
    lines.push(padKeyValue('Cambio:', formatMoney(totals.changeCents), cols));
    lines.push('='.repeat(cols));
    if (ticketFooter.trim()) {
      lines.push(centerLine(ticketFooter.trim(), cols));
    }
    return lines.join('\n');
  }, [paperWidth, businessName, activeBranch.name, terminalName, cart, totals, taxRate, paymentMethod, ticketFooter]);

  return (
    <div className="mx-auto max-w-[1440px] px-6 py-6 space-y-6">
      <div className="flex flex-col lg:flex-row lg:items-end lg:justify-between gap-4 border-b border-slate-200 pb-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Simulador TPV Multi-Sucursal y ESC/POS</h1>
          <p className="text-sm text-slate-600">
            Replica del cálculo de impuestos, búsqueda por códigos alternativos, stock por sucursal y formato ESC/POS (58 mm / 80 mm) implementado en Kotlin.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3 text-xs">
          <label className="flex items-center gap-2 text-slate-600">
            <span>Sucursal</span>
            <select
              value={branchId}
              onChange={(e) => handleBranchChange(e.target.value)}
              className="rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-900"
            >
              {BRANCH_OPTIONS.map((b) => (
                <option key={b.id} value={b.id}>
                  {b.name}
                </option>
              ))}
            </select>
          </label>
          <label className="flex items-center gap-2 text-slate-600">
            <span>Caja</span>
            <select
              value={terminalName}
              onChange={(e) => setTerminalName(e.target.value)}
              className="rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-900"
            >
              {activeBranch.terminals.map((t) => (
                <option key={t} value={t}>
                  {t}
                </option>
              ))}
            </select>
          </label>
          <label className="flex items-center gap-2 text-slate-600">
            <span>Giro</span>
            <select
              value={vertical}
              onChange={(e) => setVertical(e.target.value)}
              className="rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-900"
            >
              {VERTICAL_OPTIONS.map((v) => (
                <option key={v} value={v}>
                  {v}
                </option>
              ))}
            </select>
          </label>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        <div className="lg:col-span-5 space-y-4">
          <div className="rounded-xl border border-slate-200 bg-white p-4 space-y-3">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Buscar por nombre, SKU, código de barras o alias..."
                className="w-full rounded-lg border border-slate-200 bg-slate-50 py-2 pl-9 pr-3 text-sm focus:border-teal-700 focus:bg-white focus:outline-none"
              />
            </div>

            <div className="divide-y divide-slate-100">
              {filteredCatalog.map((product) => {
                const branchStock = product.stockByBranch[branchId] ?? 0;
                return (
                  <div key={product.id} className="flex items-center justify-between py-2.5 gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900 truncate">{product.name}</p>
                      <p className="text-xs text-slate-500">
                        {product.sku} · {product.barcode} · Stock ({branchId}): {branchStock} {product.unit}
                      </p>
                    </div>
                    <div className="flex items-center gap-3 shrink-0">
                      <span className="font-mono text-sm font-semibold text-slate-900 tabular-nums">
                        {formatMoney(product.priceCents)}
                      </span>
                      <button
                        type="button"
                        onClick={() => addProduct(product)}
                        className="rounded-lg bg-teal-700 px-3 py-1.5 text-xs font-semibold text-white hover:bg-teal-800 cursor-pointer whitespace-nowrap"
                      >
                        Agregar
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <div className="rounded-xl border border-slate-200 bg-white p-4 space-y-3">
            <h2 className="text-sm font-semibold text-slate-900">Parámetros fiscales y ticket · {vertical}</h2>
            <div className="grid grid-cols-2 gap-3">
              <label className="text-xs text-slate-600 space-y-1 block">
                <span>Nombre comercial</span>
                <input
                  type="text"
                  value={businessName}
                  onChange={(e) => setBusinessName(e.target.value)}
                  className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm text-slate-900"
                />
              </label>
              <label className="text-xs text-slate-600 space-y-1 block">
                <span>IVA (%)</span>
                <input
                  type="number"
                  min={0}
                  max={50}
                  value={taxRate}
                  onChange={(e) => setTaxRate(Number(e.target.value) || 0)}
                  className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm text-slate-900 tabular-nums"
                />
              </label>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
              <label className="inline-flex items-center gap-2 text-xs text-slate-700 cursor-pointer">
                <input
                  type="checkbox"
                  checked={taxIncluded}
                  onChange={(e) => setTaxIncluded(e.target.checked)}
                />
                <span>Impuesto incluido en precio</span>
              </label>
              <div className="flex items-center gap-1 rounded-lg bg-slate-100 p-1">
                {(['58mm', '80mm'] as const).map((pw) => (
                  <button
                    key={pw}
                    type="button"
                    onClick={() => setPaperWidth(pw)}
                    className={`rounded-md px-2.5 py-1 text-xs font-medium cursor-pointer whitespace-nowrap ${
                      paperWidth === pw ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-600'
                    }`}
                  >
                    {pw}
                  </button>
                ))}
              </div>
            </div>
            <label className="text-xs text-slate-600 space-y-1 block">
              <span>Pie de ticket</span>
              <input
                type="text"
                value={ticketFooter}
                onChange={(e) => setTicketFooter(e.target.value)}
                className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm text-slate-900"
              />
            </label>
          </div>
        </div>

        <div className="lg:col-span-4 rounded-xl border border-slate-200 bg-white p-5 space-y-4">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-semibold text-slate-900">Ticket en curso</h2>
            {cart.length > 0 && (
              <button
                type="button"
                onClick={() => setCart([])}
                className="text-xs font-medium text-red-600 hover:underline cursor-pointer"
              >
                Vaciar ticket
              </button>
            )}
          </div>

          <div className="divide-y divide-slate-100 max-h-64 overflow-y-auto">
            {cart.map((item) => (
              <div key={item.product.id} className="flex items-center justify-between py-2.5 gap-2">
                <div className="min-w-0 flex-1">
                  <p className="text-sm font-medium text-slate-900 truncate">{item.product.name}</p>
                  <p className="font-mono text-xs text-slate-500 tabular-nums">
                    {formatMoney(item.product.priceCents)} / {item.product.unit}
                  </p>
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() => updateQty(item.product.id, item.quantity - 1)}
                    className="rounded border border-slate-200 p-1 text-slate-600 hover:bg-slate-50 cursor-pointer"
                    aria-label="Restar"
                  >
                    <Minus className="h-3.5 w-3.5" />
                  </button>
                  <span className="w-6 text-center font-mono text-sm font-semibold tabular-nums">
                    {item.quantity}
                  </span>
                  <button
                    type="button"
                    onClick={() => updateQty(item.product.id, item.quantity + 1)}
                    className="rounded border border-slate-200 p-1 text-slate-600 hover:bg-slate-50 cursor-pointer"
                    aria-label="Sumar"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => updateQty(item.product.id, 0)}
                    className="ml-1 p-1 text-red-600 hover:bg-red-50 rounded cursor-pointer"
                    aria-label="Eliminar"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>
            ))}
            {cart.length === 0 && (
              <p className="py-8 text-center text-sm text-slate-500">Agrega productos del catálogo.</p>
            )}
          </div>

          <div className="grid grid-cols-2 gap-3 border-t border-slate-200 pt-3">
            <label className="text-xs text-slate-600 space-y-1 block">
              <span>Descuento global ($)</span>
              <input
                type="number"
                step="0.50"
                min={0}
                value={discountInput}
                onChange={(e) => setDiscountInput(e.target.value)}
                className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm font-mono tabular-nums"
              />
            </label>
            <label className="text-xs text-slate-600 space-y-1 block">
              <span>Método de pago</span>
              <select
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value as 'Efectivo' | 'Tarjeta' | 'Transferencia')}
                className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm bg-white"
              >
                <option value="Efectivo">Efectivo</option>
                <option value="Tarjeta">Tarjeta</option>
                <option value="Transferencia">Transferencia</option>
              </select>
            </label>
          </div>

          {paymentMethod === 'Efectivo' && (
            <label className="text-xs text-slate-600 space-y-1 block">
              <span>Efectivo recibido ($)</span>
              <input
                type="number"
                step="1"
                min={0}
                value={receivedInput}
                onChange={(e) => setReceivedInput(e.target.value)}
                className="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm font-mono tabular-nums"
              />
            </label>
          )}

          <div className="space-y-1.5 border-t border-slate-200 pt-3 text-sm tabular-nums">
            <div className="flex justify-between text-slate-600">
              <span>Subtotal</span>
              <span className="font-mono">{formatMoney(totals.subtotalCents)}</span>
            </div>
            {totals.discountCents > 0 && (
              <div className="flex justify-between text-red-600">
                <span>Descuento</span>
                <span className="font-mono">-{formatMoney(totals.discountCents)}</span>
              </div>
            )}
            <div className="flex justify-between text-slate-600">
              <span>IVA ({taxRate}%)</span>
              <span className="font-mono">{formatMoney(totals.taxCents)}</span>
            </div>
            <div className="flex justify-between text-base font-bold text-slate-900 pt-1">
              <span>Total MXN</span>
              <span className="font-mono text-teal-700">{formatMoney(totals.totalCents)}</span>
            </div>
            <div className="flex justify-between text-sm font-medium text-slate-700">
              <span>Cambio</span>
              <span className="font-mono">{formatMoney(totals.changeCents)}</span>
            </div>
          </div>
        </div>

        <div className="lg:col-span-3 rounded-xl border border-slate-200 bg-white p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-semibold text-slate-900">Salida térmica ESC/POS</h2>
            <span className="font-mono text-xs text-slate-500">
              {paperWidth === '58mm' ? '32 col' : '48 col'}
            </span>
          </div>
          <div className="overflow-x-auto rounded-lg border border-slate-200 bg-amber-50/40 p-3">
            <pre className="font-mono text-[11px] leading-5 text-slate-900 whitespace-pre">{thermalPreview}</pre>
          </div>
        </div>
      </div>
    </div>
  );
}
