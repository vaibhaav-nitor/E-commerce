import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { EmptyState, Loading } from './Feedback';

/** Hides pages in the UI. The services enforce the real authorisation. */
export function ProtectedRoute({ admin = false }: { admin?: boolean }) {
  const { user, restoring, isAdmin } = useAuth();
  const location = useLocation();

  if (restoring) return <Loading />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  if (admin && !isAdmin) {
    return (
      <EmptyState title="Administrator access required">
        <p className="mb-0">Sign in with an administrator account to use this area.</p>
      </EmptyState>
    );
  }
  return <Outlet />;
}
