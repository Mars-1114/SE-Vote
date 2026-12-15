import { Outlet, Navigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { ROUTES } from '../constants/routes';
export default function ProtectedLayout() { return useAuth().token ? <Outlet /> : <Navigate to={ROUTES.SIGN_IN} replace />; }
