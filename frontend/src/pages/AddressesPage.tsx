import { useState, type FormEvent } from 'react';
import { toUiError, type UiError } from '../api/client';
import { addressApi } from '../api/endpoints';
import type { Address, AddressInput } from '../api/types';
import { AddressFields, emptyAddress, toShippingAddress, type AddressForm } from '../components/AddressFields';
import { EmptyState, ErrorAlert, Loading } from '../components/Feedback';
import { useAsync } from '../hooks/useAsync';

interface Editing {
  id: string | null;
  label: string;
  defaultAddress: boolean;
  fields: AddressForm;
}

const blank: Editing = { id: null, label: 'Home', defaultAddress: false, fields: emptyAddress };

export function AddressesPage() {
  const addresses = useAsync(() => addressApi.list(), 'addresses');
  const [editing, setEditing] = useState<Editing | null>(null);
  const [error, setError] = useState<UiError | null>(null);

  const run = async (action: () => Promise<unknown>) => {
    setError(null);
    try {
      await action();
      setEditing(null);
      await addresses.reload();
    } catch (failure) {
      setError(toUiError(failure));
    }
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!editing) return;
    const input: AddressInput = {
      ...toShippingAddress(editing.fields), label: editing.label, defaultAddress: editing.defaultAddress,
    };
    void run(() => (editing.id ? addressApi.update(editing.id, input) : addressApi.create(input)));
  };

  const edit = (a: Address) => setEditing({
    id: a.id,
    label: a.label,
    defaultAddress: a.defaultAddress,
    fields: {
      recipient: a.recipient, line1: a.line1, line2: a.line2 ?? '', city: a.city, state: a.state ?? '',
      postalCode: a.postalCode, country: a.country, phone: a.phone ?? '',
    },
  });

  return (
    <>
      <div className="d-flex justify-content-between align-items-center mb-3">
        <h1 className="h4 mb-0">Addresses</h1>
        {!editing && (
          <button type="button" className="btn btn-primary" onClick={() => setEditing(blank)}>Add address</button>
        )}
      </div>
      <ErrorAlert error={addresses.error} onRetry={addresses.reload} />
      <ErrorAlert error={error} />

      {editing && (
        <form className="card card-body mb-4" onSubmit={submit}>
          <h2 className="h6">{editing.id ? 'Edit address' : 'New address'}</h2>
          <label className="form-label" htmlFor="label">Label</label>
          <input id="label" className="form-control mb-3" required maxLength={40} value={editing.label}
            onChange={(e) => setEditing({ ...editing, label: e.target.value })} />
          <AddressFields value={editing.fields} onChange={(fields) => setEditing({ ...editing, fields })} />
          <div className="form-check mt-3">
            <input id="defaultAddress" type="checkbox" className="form-check-input" checked={editing.defaultAddress}
              onChange={(e) => setEditing({ ...editing, defaultAddress: e.target.checked })} />
            <label className="form-check-label" htmlFor="defaultAddress">Use as default</label>
          </div>
          <div className="mt-3 d-flex gap-2">
            <button type="submit" className="btn btn-primary">Save address</button>
            <button type="button" className="btn btn-outline-secondary" onClick={() => setEditing(null)}>Cancel</button>
          </div>
        </form>
      )}

      {addresses.loading && !addresses.data && <Loading />}
      {addresses.data?.length === 0 && !editing && <EmptyState title="You have no saved addresses" />}
      <div className="row row-cols-1 row-cols-md-2 g-3">
        {addresses.data?.map((a) => (
          <div className="col" key={a.id}>
            <div className="card card-body h-100" data-testid="address-card">
              <div className="fw-semibold">
                {a.label} {a.defaultAddress && <span className="badge text-bg-primary">Default</span>}
              </div>
              <address className="mb-2">
                {a.recipient}<br />
                {a.line1}<br />
                {a.line2 && <>{a.line2}<br /></>}
                {a.city}{a.state ? `, ${a.state}` : ''} {a.postalCode}, {a.country}
              </address>
              <div className="mt-auto d-flex gap-2">
                <button type="button" className="btn btn-sm btn-outline-primary" onClick={() => edit(a)}>Edit</button>
                <button type="button" className="btn btn-sm btn-outline-danger"
                  onClick={() => void run(() => addressApi.remove(a.id))}>Delete</button>
              </div>
            </div>
          </div>
        ))}
      </div>
    </>
  );
}
