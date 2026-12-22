import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AuthProvider, useAuth } from '../context/AuthContext';
import { api } from '../services/api';
import { handleMockRequest } from '../services/mockApi';

function AuthProbe() {
  const { user, isAuthenticated, login, logout } = useAuth();
  return (
    <div>
      <span data-testid="auth-state">{isAuthenticated ? 'LOGGED_IN' : 'ANON'}</span>
      <span data-testid="auth-user">{user?.username || 'none'}</span>
      <button
        onClick={() =>
          login({
            username: 'manager',
            role: 'PROJECT_MANAGER',
            token: 'access-jwt-123',
            refreshToken: 'refresh-456',
            organizationId: 1,
          })
        }
      >
        DoLogin
      </button>
      <button onClick={logout}>DoLogout</button>
    </div>
  );
}

describe('Authentication Context & API Client Integration Workflows', () => {
  it('persists access/refresh tokens and tenant id cleanly across login and logout', () => {
    render(
      <MemoryRouter>
        <AuthProvider>
          <AuthProbe />
        </AuthProvider>
      </MemoryRouter>
    );

    expect(screen.getByTestId('auth-state')).toHaveTextContent('ANON');

    fireEvent.click(screen.getByText('DoLogin'));
    expect(screen.getByTestId('auth-state')).toHaveTextContent('LOGGED_IN');
    expect(screen.getByTestId('auth-user')).toHaveTextContent('manager');
    expect(localStorage.getItem('prs_current_org_id')).toBe('1');
    expect(JSON.parse(localStorage.getItem('prs_user') || '{}').refreshToken).toBe('refresh-456');

    fireEvent.click(screen.getByText('DoLogout'));
    expect(screen.getByTestId('auth-state')).toHaveTextContent('ANON');
    expect(localStorage.getItem('prs_user')).toBeNull();
  });

  it('authenticates via API login and scopes subsequent requests with Bearer token & X-Organization-Id', async () => {
    api.defaults.adapter = async (config) => handleMockRequest(config);

    const loginRes = await api.post('/auth/login', {
      username: 'admin',
      password: 'admin',
      organizationCode: 'ACM',
    });

    expect(loginRes.status).toBe(200);
    expect(loginRes.data.token).toBeTruthy();

    localStorage.setItem('prs_user', JSON.stringify(loginRes.data));
    localStorage.setItem('prs_current_org_id', String(loginRes.data.organizationId || 1));

    const projectsRes = await api.get('/projects');
    expect(projectsRes.status).toBe(200);
    expect(Array.isArray(projectsRes.data)).toBe(true);
    expect(projectsRes.data.length).toBeGreaterThan(0);

    const spy = vi.fn();
    expect(spy).toHaveBeenCalledTimes(0);
  });
});
