import { useState, type FormEvent } from 'react';
import { Eye, EyeOff } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { authService, type AuthUser } from '@/services/api/auth.service';

interface AuthDialogProps {
  open: boolean;
  onClose: () => void;
  onAuthenticated: (user: AuthUser) => void;
}

export function AuthDialog({ open, onClose, onAuthenticated }: AuthDialogProps) {
  const [registering, setRegistering] = useState(false);
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [passwordVisible, setPasswordVisible] = useState(false);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  if (!open) return null;

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      const session = registering
        ? await authService.register(name, email, password)
        : await authService.login(email, password);
      onAuthenticated(session.user);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Unable to sign in. Try again.');
    } finally {
      setBusy(false);
    }
  };

  return <div className="fixed inset-0 z-50 grid place-items-center bg-slate-950/40 p-4" onMouseDown={(event) => {
    if (event.target === event.currentTarget) onClose();
  }}>
    <section role="dialog" aria-modal="true" aria-labelledby="auth-title" className="w-full max-w-md rounded-xl bg-white p-6 shadow-xl">
      <h2 id="auth-title" className="text-xl font-semibold text-slate-900">{registering ? 'Create your TaskFlow account' : 'Sign in to TaskFlow'}</h2>
      <p className="mt-1 text-sm text-slate-600">{registering ? 'Create an operator account to manage jobs.' : 'Use your TaskFlow account to continue.'}</p>
      <form className="mt-5 space-y-4" onSubmit={submit}>
        {registering && <label className="block text-sm font-medium text-slate-700">Name
          <input required maxLength={100} autoComplete="name" value={name} onChange={(event) => setName(event.target.value)} className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2" />
        </label>}
        <label className="block text-sm font-medium text-slate-700">Email
          <input required type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2" />
        </label>
        <div>
          <label htmlFor="auth-password" className="block text-sm font-medium text-slate-700">Password</label>
          <div className="relative mt-1">
            <input id="auth-password" required type={passwordVisible ? 'text' : 'password'} minLength={registering ? 12 : 1} maxLength={72} autoComplete={registering ? 'new-password' : 'current-password'} value={password} onChange={(event) => setPassword(event.target.value)} className="block w-full rounded-md border border-slate-300 px-3 py-2 pr-11" />
            <button
              type="button"
              aria-label={passwordVisible ? 'Hide password' : 'Show password'}
              aria-pressed={passwordVisible}
              onClick={() => setPasswordVisible((visible) => !visible)}
              className="absolute inset-y-0 right-0 flex items-center px-3 text-slate-500 hover:text-slate-800 focus-visible:outline-2 focus-visible:outline-indigo-600"
            >
              {passwordVisible ? <EyeOff className="size-4" aria-hidden /> : <Eye className="size-4" aria-hidden />}
            </button>
          </div>
        </div>
        {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
        <div className="flex items-center justify-between gap-3 pt-1">
          <button type="button" onClick={() => { setRegistering((value) => !value); setError(''); }} className="text-sm text-indigo-700 hover:underline">
            {registering ? 'I already have an account' : 'Create account'}
          </button>
          <div className="flex gap-2">
            <Button type="button" variant="secondary" onClick={onClose}>Cancel</Button>
            <Button type="submit" disabled={busy}>{busy ? 'Please wait…' : registering ? 'Create account' : 'Sign in'}</Button>
          </div>
        </div>
      </form>
    </section>
  </div>;
}
