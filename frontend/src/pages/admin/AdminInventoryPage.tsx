import { useState, type FormEvent } from 'react';
import { toUiError, type UiError } from '../../api/client';
import { inventoryApi } from '../../api/endpoints';
import type { Inventory } from '../../api/types';
import { ErrorAlert, Loading } from '../../components/Feedback';
import { Pagination } from '../../components/Pagination';
import { useAsync } from '../../hooks/useAsync';

export function AdminInventoryPage() {
  const [page, setPage] = useState(0);
  const inventory = useAsync(() => inventoryApi.list(page), String(page));
  const [created, setCreated] = useState({ sku: '', quantity: '0' });
  const [error, setError] = useState<UiError | null>(null);

  const run = async (action: () => Promise<unknown>) => {
    setError(null);
    try {
      await action();
      await inventory.reload();
      return true;
    } catch (failure) {
      setError(toUiError(failure));
      return false;
    }
  };

  const create = async (event: FormEvent) => {
    event.preventDefault();
    if (await run(() => inventoryApi.create(created.sku.trim().toUpperCase(), Number(created.quantity)))) {
      setCreated({ sku: '', quantity: '0' });
    }
  };

  return (
    <>
      <h1 className="h4">Inventory</h1>
      <form className="card card-body mb-3" onSubmit={create}>
        <div className="row g-2 align-items-end">
          <div className="col-md-5">
            <label className="form-label" htmlFor="new-sku">New SKU record</label>
            <input id="new-sku" className="form-control" required value={created.sku}
              onChange={(e) => setCreated({ ...created, sku: e.target.value })} />
          </div>
          <div className="col-md-3">
            <label className="form-label" htmlFor="new-quantity">Initial quantity</label>
            <input id="new-quantity" type="number" min={0} className="form-control" required value={created.quantity}
              onChange={(e) => setCreated({ ...created, quantity: e.target.value })} />
          </div>
          <div className="col-auto"><button type="submit" className="btn btn-primary">Create</button></div>
        </div>
      </form>
      <ErrorAlert error={inventory.error} onRetry={inventory.reload} />
      <ErrorAlert error={error} />
      {inventory.loading && !inventory.data && <Loading />}
      {inventory.data && (
        <div className="table-responsive card">
          <table className="table align-middle mb-0">
            <thead><tr><th>SKU</th><th>Available</th><th>Reserved</th><th>On hand</th></tr></thead>
            <tbody>
              {inventory.data.items.map((row) => (
                <InventoryRow key={`${row.sku}:${row.quantityOnHand}`} row={row}
                  onSave={(quantity) => void run(() => inventoryApi.update(row.sku, quantity))} />
              ))}
            </tbody>
          </table>
        </div>
      )}
      {inventory.data && <Pagination page={page} totalPages={inventory.data.totalPages} onChange={setPage} />}
    </>
  );
}

function InventoryRow({ row, onSave }: { row: Inventory; onSave: (quantity: number) => void }) {
  const [value, setValue] = useState(String(row.quantityOnHand));
  return (
    <tr>
      <td>{row.sku}</td>
      <td className={row.available <= 5 ? 'text-danger fw-semibold' : ''}>{row.available}</td>
      <td>{row.quantityReserved}</td>
      <td>
        <form className="d-flex gap-2" onSubmit={(e) => { e.preventDefault(); onSave(Number(value)); }}>
          <input type="number" min={0} required className="form-control form-control-sm quantity-input"
            aria-label={`On hand for ${row.sku}`} value={value} onChange={(e) => setValue(e.target.value)} />
          <button type="submit" className="btn btn-sm btn-outline-primary"
            disabled={value === '' || Number(value) === row.quantityOnHand}>Save</button>
        </form>
      </td>
    </tr>
  );
}
