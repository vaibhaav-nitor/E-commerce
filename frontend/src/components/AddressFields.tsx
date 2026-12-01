import type { ShippingAddress } from '../api/types';
import { orNull } from '../utils/format';

export type AddressForm = Record<keyof ShippingAddress, string>;

export const emptyAddress: AddressForm = {
  recipient: '', line1: '', line2: '', city: '', state: '', postalCode: '', country: 'US', phone: '',
};

export function toShippingAddress(form: AddressForm): ShippingAddress {
  return {
    recipient: form.recipient.trim(),
    line1: form.line1.trim(),
    line2: orNull(form.line2),
    city: form.city.trim(),
    state: orNull(form.state),
    postalCode: form.postalCode.trim(),
    country: form.country.trim().toUpperCase(),
    phone: orNull(form.phone),
  };
}

const FIELDS: { name: keyof ShippingAddress; label: string; required: boolean; width: string; max: number }[] = [
  { name: 'recipient', label: 'Recipient', required: true, width: 'col-md-6', max: 160 },
  { name: 'phone', label: 'Phone (optional)', required: false, width: 'col-md-6', max: 16 },
  { name: 'line1', label: 'Address line 1', required: true, width: 'col-12', max: 160 },
  { name: 'line2', label: 'Address line 2 (optional)', required: false, width: 'col-12', max: 160 },
  { name: 'city', label: 'City', required: true, width: 'col-md-5', max: 80 },
  { name: 'state', label: 'State (optional)', required: false, width: 'col-md-3', max: 80 },
  { name: 'postalCode', label: 'Postal code', required: true, width: 'col-md-2', max: 20 },
  { name: 'country', label: 'Country code', required: true, width: 'col-md-2', max: 2 },
];

export function AddressFields({ value, onChange }: { value: AddressForm; onChange: (next: AddressForm) => void }) {
  return (
    <div className="row g-3">
      {FIELDS.map((field) => (
        <div className={field.width} key={field.name}>
          <label className="form-label" htmlFor={`address-${field.name}`}>{field.label}</label>
          <input id={`address-${field.name}`} className="form-control" required={field.required}
            maxLength={field.max} value={value[field.name]}
            onChange={(event) => onChange({ ...value, [field.name]: event.target.value })} />
        </div>
      ))}
    </div>
  );
}
