import { useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { authApi } from '../api/endpoints';
import { ErrorAlert } from '../components/Feedback';
import { orNull } from '../utils/format';

export function RegisterPage() {
  const navigate = useNavigate();
  const [form, setForm] = useState({ firstName: '', lastName: '', email: '', phone: '', password: '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<UiError | null>(null);
  const field = (name: keyof typeof form) => ({
    id: name,
    className: 'form-control mb-3',
    value: form[name],
    onChange: (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [name]: e.target.value }),
  });

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await authApi.register({ ...form, phone: orNull(form.phone) });
      navigate('/login', { state: { registered: form.email } });
    } catch (failure) {
      setError(toUiError(failure));
      setBusy(false);
    }
  };

  return (
    <div className="row justify-content-center">
      <div className="col-md-7 col-lg-5">
        <h1 className="h4 mb-3">Create your account</h1>
        <ErrorAlert error={error} />
        <form className="card card-body" onSubmit={submit}>
          <label className="form-label" htmlFor="firstName">First name</label>
          <input {...field('firstName')} required maxLength={80} autoComplete="given-name" />
          <label className="form-label" htmlFor="lastName">Last name</label>
          <input {...field('lastName')} required maxLength={80} autoComplete="family-name" />
          <label className="form-label" htmlFor="email">Email</label>
          <input {...field('email')} type="email" required maxLength={254} autoComplete="email" />
          <label className="form-label" htmlFor="phone">Phone (optional)</label>
          <input {...field('phone')} type="tel" placeholder="+15551234567" autoComplete="tel" />
          <label className="form-label" htmlFor="password">Password</label>
          <input {...field('password')} type="password" required minLength={8} maxLength={72}
            autoComplete="new-password" aria-describedby="password-help" />
          <div id="password-help" className="form-text mb-3">
            At least 8 characters with a letter and a digit.
          </div>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? 'Creating account…' : 'Register'}
          </button>
        </form>
      </div>
    </div>
  );
}
