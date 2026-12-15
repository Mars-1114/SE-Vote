import axios from 'axios';
const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE, timeout: 10000 });
api.interceptors.request.use(config => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
export function apiError(error: unknown): string {
  if (axios.isAxiosError(error)) return error.response?.data?.error?.message ?? '無法連線至伺服器，請稍後重試。';
  return '無法完成操作，請稍後重試。';
}
export default api;
