import axios from 'axios';
import { handleMockRequest } from './mockApi';

// Clear separation: GitHub Pages or explicit VITE_DEMO_MODE=true uses simulated client-side engine;
// full-stack/production deployments strictly talk to the live backend with zero silent mock fallback.
const isGitHubPages = typeof window !== 'undefined' && window.location.hostname.endsWith('github.io');
const isExplicitDemo = import.meta.env.VITE_DEMO_MODE === 'true';
export const isDemoModeActive = isGitHubPages || isExplicitDemo;

const baseURL = import.meta.env.VITE_API_BASE_URL || (isDemoModeActive ? '/api' : 'http://localhost:8080/api');

export function notifyBackendStatus(online: boolean, message?: string) {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent('syncora:backend-status', { detail: { online, message } }));
  }
}

export async function resetClientDemoData() {
  return handleMockRequest({ url: '/demo/reset', method: 'post', data: {} });
}

export const api = axios.create({
  baseURL,
  timeout: 8000,
});

let activeRefreshPromise: Promise<string | null> | null = null;

async function attemptTokenRefresh(): Promise<string | null> {
  const userStr = localStorage.getItem('prs_user');
  if (!userStr) return null;
  try {
    const user = JSON.parse(userStr);
    if (!user.refreshToken) return null;

    if (!activeRefreshPromise) {
      activeRefreshPromise = axios
        .post(`${baseURL}/auth/refresh`, { refreshToken: user.refreshToken }, { timeout: 8000 })
        .then((res) => {
          const updated = { ...user, ...res.data };
          localStorage.setItem('prs_user', JSON.stringify(updated));
          return updated.token as string;
        })
        .catch(() => null)
        .finally(() => {
          activeRefreshPromise = null;
        });
    }
    return await activeRefreshPromise;
  } catch {
    return null;
  }
}

api.interceptors.request.use(async (config) => {
  if (isDemoModeActive) {
    config.adapter = async () => handleMockRequest(config);
  }

  const userStr = localStorage.getItem('prs_user');
  if (userStr) {
    try {
      const user = JSON.parse(userStr);
      if (user.token) {
        config.headers.Authorization = `Bearer ${user.token}`;
      }
    } catch {
      // Ignore malformed stored session
    }
  }

  // Never send X-Organization-Id when discovering user organizations or authenticating
  const isOrgListing = config.url === '/organizations' && config.method?.toLowerCase() === 'get';
  const isAuth = config.url?.startsWith('/auth');
  if (!isOrgListing && !isAuth) {
    const currentOrgId = localStorage.getItem('prs_current_org_id');
    if (currentOrgId) {
      config.headers['X-Organization-Id'] = currentOrgId;
    }
  }
  return config;
});

api.interceptors.response.use(
  (response) => {
    if (!isDemoModeActive) {
      notifyBackendStatus(true);
    }
    return response;
  },
  async (error) => {
    // Only use mock fallback when explicitly running standalone GitHub Pages / VITE_DEMO_MODE demo.
    if ((!error.response || error.code === 'ERR_NETWORK') && isDemoModeActive && error.config && !error.config._mockFallback) {
      error.config._mockFallback = true;
      try {
        return await handleMockRequest(error.config);
      } catch (e: any) {
        return Promise.reject(e?.response ? e : error);
      }
    }

    // In real production/full-stack mode, surface backend connectivity loss honestly with NO mock fallback
    if ((!error.response || error.code === 'ERR_NETWORK') && !isDemoModeActive) {
      notifyBackendStatus(
        false,
        error.message || 'Backend API server is unreachable. Verify Spring Boot & PostgreSQL services and retry.'
      );
      return Promise.reject(error);
    }

    if (error.response?.status === 401 && error.config) {
      const isAuthEndpoint = error.config.url?.includes('/auth/');
      if (!isAuthEndpoint && !error.config._retryRefresh) {
        error.config._retryRefresh = true;
        const freshToken = await attemptTokenRefresh();
        if (freshToken) {
          error.config.headers = error.config.headers || {};
          error.config.headers.Authorization = `Bearer ${freshToken}`;
          return api.request(error.config);
        }
      }

      if (!error.config.url?.includes('/auth/login')) {
        localStorage.removeItem('prs_user');
        localStorage.removeItem('prs_current_org_id');
        if (typeof window !== 'undefined' && !window.location.hash.includes('/login') && window.location.pathname !== '/login') {
          window.location.hash = '#/login?session_expired=true';
        }
      }
    } else if (error.response?.status === 403) {
      const msg = error.response?.data?.message || '';
      if (msg.includes('membership in organization') || msg.includes('Organization not found')) {
        localStorage.removeItem('prs_current_org_id');
      }
    }
    return Promise.reject(error);
  }
);
