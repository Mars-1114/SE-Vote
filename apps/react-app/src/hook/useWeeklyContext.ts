import { useCallback, useEffect, useState } from 'react';
import axios from 'axios';
import api, { apiError } from '../lib/axios';
import { useAuth } from '../context/AuthContext';
import type { WeeklyContext } from '../types/presenter';
import { reconcileDrafts } from '../lib/voting';
export function useWeeklyContext() {
  const { token, logout } = useAuth();
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<{ owner?: string | null; context?: WeeklyContext; error?: string; loading: boolean }>({ loading: true });
  const reload = useCallback(() => setRevision(value => value + 1), []);
  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    setState({ owner: token, loading: true });
    void (async () => {
      try {
        const current = await api.get<{ week: number }>('/api/info/week/current', { signal: controller.signal });
        const response = await api.get<WeeklyContext>(`/api/weeks/${current.data.week}/context`, { signal: controller.signal });
        if (active) {
          reconcileDrafts(response.data);
          setState({ owner: token, context: response.data, loading: false });
        }
      } catch (error) {
        if (!active) return;
        if (axios.isAxiosError(error) && error.response?.status === 401) logout();
        else setState({ owner: token, loading: false, error: apiError(error) });
      }
    })();
    return () => { active = false; controller.abort(); };
  }, [token, revision, logout]);
  // Never expose a previous session's context during an account transition.
  return { ...(state.owner === token ? state : { loading: true }), reload };
}
