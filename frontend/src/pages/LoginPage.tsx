import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { toUiError, type UiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { ErrorAlert } from '../components/Feedback';

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const state = location.state as { from?: string; registered?: string } | null;
  const [email, setEmail] = useState(state?.registered ?? '');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<UiError | null>(null);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const user = await login(email, password);
      navigate(state?.from ?? (user.roles.includes('ADMIN') ? '/admin' : '/products'), { replace: true });
    } catch (failure) {
      setError(toUiError(failure));
      setBusy(false);
    }
  };

  return (
    <div className="row justify-content-center">
      <div className="col-md-6 col-lg-4">
        <h1 className="h4 mb-3">Sign in</h1>
        {state?.registered && <div className="alert alert-success">Account created. You can sign in now.</div>}
        <ErrorAlert error={error} />
        <form className="card card-body" onSubmit={submit}>
          <label className="form-label" htmlFor="email">Email</label>
          <input id="email" type="email" className="form-control mb-3" required autoComplete="username"
            value={email} onChange={(e) => setEmail(e.target.value)} />
          <label className="form-label" htmlFor="password">Password</label>
          <input id="password" type="password" className="form-control mb-3" required autoComplete="current-password"
            value={password} onChange={(e) => setPassword(e.target.value)} />
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? 'Signing in…' : 'Sign in'}
          </button>
        </form>
        <p className="small mt-3">No account? <Link to="/register">Register</Link></p>
      </div>
    </div>
  );
}
