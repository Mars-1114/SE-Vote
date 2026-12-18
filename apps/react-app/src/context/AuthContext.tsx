import { createContext, useContext, useState, useEffect, useCallback, ReactNode } from 'react';
import { clearVotingDrafts } from '../lib/voting';
interface AuthContextType { token: string | null; username: string | null; mustChangePassword: boolean; setToken: (token: string, mustChangePassword: boolean) => void; setName: (name: string) => void; logout: () => void }
const AuthContext = createContext<AuthContextType | undefined>(undefined);
export const AuthProvider = ({ children }: { children: ReactNode }) => {
  const [token, updateToken] = useState(() => localStorage.getItem('token'));
  const [username, setUsername] = useState<string | null>(() => localStorage.getItem('token') ? localStorage.getItem('name') : null);
  const [mustChangePassword, setMustChangePassword] = useState(() => localStorage.getItem('mustChangePassword') === 'true');
  const setToken = (value: string, changeRequired: boolean) => {
    clearVotingDrafts(); localStorage.setItem('mustChangePassword', String(changeRequired));
    localStorage.setItem('token', value); localStorage.removeItem('name');
    setMustChangePassword(changeRequired);
    updateToken(value); setUsername(null);
  };
  const setName = (name: string) => { localStorage.setItem('name', name); setUsername(name); };
  const logout = useCallback(() => {
    clearVotingDrafts(); localStorage.removeItem('token'); localStorage.removeItem('name');
    localStorage.removeItem('mustChangePassword'); updateToken(null); setUsername(null); setMustChangePassword(false);
  }, []);
  useEffect(() => {
    const sync = (event: StorageEvent) => {
      if (event.key === 'token' || event.key === null) {
        clearVotingDrafts(); updateToken(localStorage.getItem('token'));
        setUsername(localStorage.getItem('token') ? localStorage.getItem('name') : null);
        setMustChangePassword(localStorage.getItem('mustChangePassword') === 'true');
      }
    };
    window.addEventListener('storage', sync);
    return () => window.removeEventListener('storage', sync);
  }, []);
  return <AuthContext.Provider value={{ token, username, mustChangePassword, setToken, setName, logout }}>{children}</AuthContext.Provider>;
};
export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used within an AuthProvider');
  return context;
};
