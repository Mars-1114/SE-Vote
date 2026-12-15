import { Navigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { ROUTES } from '../../constants/routes';
// The form loads authoritative reviewer context and handles authentication errors.
export default function ProtectedRoute({ children }: { children: JSX.Element }) {
  return useAuth().token ? children : <Navigate to={ROUTES.SIGN_IN} replace />;
}
