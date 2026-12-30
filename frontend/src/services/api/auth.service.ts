import { z } from 'zod';
import { setAuthTokenProvider } from '@/utils/authEvents';

import { apiClient } from './client';

const userSchema = z.object({ id: z.string(), name: z.string(), email: z.string(), role: z.enum(['ADMIN', 'OPERATOR', 'VIEWER']) });
const sessionSchema = z.object({ accessToken: z.string(), tokenType: z.literal('Bearer'), expiresInSeconds: z.number(), user: userSchema });
export type AuthUser = z.infer<typeof userSchema>;
export type AuthSession = z.infer<typeof sessionSchema>;

let accessToken: string | null = null;
let refreshInFlight: Promise<AuthSession> | null = null;

export const authService = {
  token: () => accessToken,
  setToken: (token: string | null) => { accessToken = token; },
  async csrf(): Promise<void> {
    await apiClient.get('/auth/csrf');
  },
  async login(email: string, password: string): Promise<AuthSession> {
    await this.csrf();
    const { data } = await apiClient.post<unknown>('/auth/login', { email, password });
    const session = sessionSchema.parse(data);
    accessToken = session.accessToken;
    return session;
  },
  async register(name: string, email: string, password: string): Promise<AuthSession> {
    await this.csrf();
    const { data } = await apiClient.post<unknown>('/auth/register', { name, email, password });
    const session = sessionSchema.parse(data);
    accessToken = session.accessToken;
    return session;
  },
  async refresh(): Promise<AuthSession> {
    if (!refreshInFlight) {
      refreshInFlight = (async () => {
        await this.csrf();
        const { data } = await apiClient.post<unknown>('/auth/refresh');
        const session = sessionSchema.parse(data);
        accessToken = session.accessToken;
        return session;
      })().finally(() => { refreshInFlight = null; });
    }
    return refreshInFlight;
  },
  async logout(): Promise<void> {
    try {
      await this.csrf();
      await apiClient.post('/auth/logout');
    } finally {
      accessToken = null;
    }
  },
};

setAuthTokenProvider(authService.token);
