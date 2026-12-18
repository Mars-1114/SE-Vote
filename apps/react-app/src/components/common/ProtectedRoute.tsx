import { Navigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { ROUTES } from '../../constants/routes';
// The form loads authoritative reviewer context and handles authentication errors.
export default function ProtectedRoute({ children }: { children: JSX.Element }) {
  const { token, mustChangePassword } = useAuth();
  if (!token) return <Navigate to={ROUTES.SIGN_IN} replace />;
  return mustChangePassword ? <Navigate to={ROUTES.CHANGE_PASSWORD} replace /> : children;
}
