import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState, type ReactNode } from 'react';

import { env } from '@/config/env';
import type { User } from '@/types/user';
import { onUnauthorized } from '@/utils/authEvents';
import { authService } from '@/services/api/auth.service';

import { AuthContext, type AuthContextValue } from './auth-context';
import { MOCK_USER } from './mockUser';
import { AuthDialog } from './AuthDialog';

/**
 * Provides the current user.
 *
 * Development can use a mock user for UI work. Real mode restores the session
 * through the refresh cookie and keeps the access token in memory.
 *
 * Any 401 from the API (reported by the HTTP client) signs the user out and
 * flags the session as expired, so the shell can ask them to sign in again.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<User | null>(env.mockAuth ? MOCK_USER : null);
  const [sessionExpired, setSessionExpired] = useState(false);
  const [authDialogOpen, setAuthDialogOpen] = useState(false);

  useEffect(() => {
    if (env.mockAuth) return;
    let mounted = true;
    authService.refresh().then((session) => {
      if (mounted) setUser(session.user);
    }).catch(() => {
      authService.setToken(null);
    });
    return () => { mounted = false; };
  }, []);

  useEffect(
    () =>
      onUnauthorized(() => {
        setUser(null);
        setSessionExpired(true);
      }),
    [],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: user !== null,
      isMockAuth: env.mockAuth,
      sessionExpired,
      signIn: () => {
        if (env.mockAuth) setUser(MOCK_USER);
        else setAuthDialogOpen(true);
        if (sessionExpired) {
          setSessionExpired(false);
          // Anything that failed while signed out can now be loaded.
          void queryClient.invalidateQueries();
        }
      },
      signOut: () => {
        setUser(null);
        if (env.mockAuth) return;
        void authService.logout().catch(() => authService.setToken(null));
      },
    }),
    [user, sessionExpired, queryClient],
  );

  return <AuthContext value={value}>
    {children}
    <AuthDialog open={authDialogOpen} onClose={() => setAuthDialogOpen(false)} onAuthenticated={(sessionUser) => {
      setUser(sessionUser);
      setSessionExpired(false);
      setAuthDialogOpen(false);
      void queryClient.invalidateQueries();
    }} />
  </AuthContext>;
}
