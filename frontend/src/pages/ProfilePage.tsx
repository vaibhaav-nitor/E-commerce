import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { authApi } from '../api/endpoints';
import { useAuth } from '../auth/AuthContext';
import { ErrorAlert } from '../components/Feedback';
import { StatusBadge } from '../components/StatusBadge';
import { orNull } from '../utils/format';

export function ProfilePage() {
  const { user, setUser } = useAuth();
  const [form, setForm] = useState({
    firstName: user?.firstName ?? '', lastName: user?.lastName ?? '', phone: user?.phone ?? '',
  });
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<UiError | null>(null);
  if (!user) return null;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setSaved(false);
    try {
      setUser(await authApi.updateMe({ ...form, phone: orNull(form.phone) }));
      setSaved(true);
    } catch (failure) {
      setError(toUiError(failure));
    }
  };

  return (
    <div className="row justify-content-center">
      <div className="col-md-8 col-lg-6">
        <h1 className="h4">Your profile</h1>
        <p className="text-muted">{user.email} <StatusBadge status={user.status} /></p>
        <ErrorAlert error={error} />
        {saved && <div className="alert alert-success" role="status">Profile saved.</div>}
        <form className="card card-body mb-3" onSubmit={submit}>
          <label className="form-label" htmlFor="firstName">First name</label>
          <input id="firstName" className="form-control mb-3" required maxLength={80} value={form.firstName}
            onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
          <label className="form-label" htmlFor="lastName">Last name</label>
          <input id="lastName" className="form-control mb-3" required maxLength={80} value={form.lastName}
            onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
          <label className="form-label" htmlFor="phone">Phone (optional)</label>
          <input id="phone" type="tel" className="form-control mb-3" value={form.phone}
            onChange={(e) => setForm({ ...form, phone: e.target.value })} />
          <button type="submit" className="btn btn-primary">Save changes</button>
        </form>
        <Link to="/addresses">Manage addresses</Link>
      </div>
    </div>
  );
}
