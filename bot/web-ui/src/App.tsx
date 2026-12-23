import { useCallback, useEffect, useRef, useState } from 'react';
import { api } from './api';
import { AdminWorkspace } from './features/admin/AdminWorkspace';
import { AllServersInbox } from './features/inbox/AllServersInbox';
import { FollowUps } from './features/followups/FollowUps';
import { LandingPage } from './components/LandingPage';
import { MemberWorkspace } from './features/member/MemberWorkspace';
import { ServerHub } from './components/ServerHub';
import { TopBar } from './components/TopBar';
import { ToastRegion, type ToastMessage } from './shared/Ui';
import type { AuthState, ServerListResponse } from './types';

interface Route {
  mode: 'hub' | 'member' | 'admin' | 'inbox' | 'follow-ups';
  guildId: string | null;
}

function parsePath(pathname: string): Route {
  const m = /^\/servers\/(\d+)\/(member|admin)\/?$/.exec(pathname);
  if (m) {
    return { mode: m[2] as 'member' | 'admin', guildId: m[1] };
  }
  if (/^\/inbox\/?$/.test(pathname)) {
    return { mode: 'inbox', guildId: null };                  // DEV-25: all servers
  }
  if (/^\/follow-ups\/?$/.test(pathname)) {
    return { mode: 'follow-ups', guildId: null };             // DEV-26
  }
  return { mode: 'hub', guildId: null };
}

export function App() {
  const [auth, setAuth] = useState<AuthState | null>(null);
  const [servers, setServers] = useState<ServerListResponse | null>(null);
  const [serversLoading, setServersLoading] = useState(false);
  const [route, setRoute] = useState<Route>(() => parsePath(window.location.pathname));
  const [authError, setAuthError] = useState<string | null>(() =>
    new URLSearchParams(window.location.search).get('authError')
  );
  const [toasts, setToasts] = useState<ToastMessage[]>([]);
  const nextToastId = useRef(1);

  const notify = useCallback((kind: ToastMessage['kind'], text: string) => {
    const id = nextToastId.current++;
    setToasts((prev) => [...prev, { id, kind, text }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 5500);
  }, []);

  const navigate = useCallback((path: string) => {
    if (window.location.pathname !== path) {
      window.history.pushState(null, '', path);
    }
    setRoute(parsePath(path));
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }, []);

  useEffect(() => {
    const onPopState = () => setRoute(parsePath(window.location.pathname));
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  const loadServers = useCallback(async () => {
    setServersLoading(true);
    try {
      const data = await api.listServers();
      setServers(data);
    } catch (err) {
      notify('error', err instanceof Error ? err.message : 'Could not load servers.');
    } finally {
      setServersLoading(false);
    }
  }, [notify]);

  useEffect(() => {
    if (authError) {
      const url = new URL(window.location.href);
      url.searchParams.delete('authError');
      window.history.replaceState(null, '', url.pathname + url.search);
    }
  }, [authError]);

  useEffect(() => {
    let active = true;
    api
      .authMe()
      .then((state) => {
        if (!active) return;
        setAuth(state);
        if (state.authenticated) {
          void loadServers();
        }
      })
      .catch((err) => {
        if (!active) return;
        notify('error', err instanceof Error ? err.message : 'Failed to connect to dashboard backend.');
      });
    return () => {
      active = false;
    };
  }, [loadServers, notify]);

  async function handleDevLogin(userId: string, username: string) {
    try {
      const state = await api.devLogin(userId, username);
      setAuth(state);
      setAuthError(null);
      notify('success', `Signed in as ${state.user?.username ?? userId}.`);
      await loadServers();
    } catch (err) {
      notify('error', err instanceof Error ? err.message : 'Local sign-in failed.');
    }
  }

  async function handleLogout() {
    try {
      await api.logout();
      setAuth((prev) => (prev ? { ...prev, authenticated: false, user: null } : null));
      setServers(null);
      navigate('/');
      notify('info', 'Signed out.');
    } catch (err) {
      notify('error', err instanceof Error ? err.message : 'Sign-out failed.');
    }
  }

  if (!auth) {
    return (
      <div className="app-shell">
        <main className="container">
          <div className="card">Connecting to Attention Bot…</div>
        </main>
        <ToastRegion
          toasts={toasts}
          onDismiss={(id) => setToasts((p) => p.filter((t) => t.id !== id))}
        />
      </div>
    );
  }

  return (
    <div className="app-shell">
      <TopBar
        auth={auth}
        servers={servers?.servers ?? []}
        currentGuildId={route.guildId}
        currentMode={route.mode}
        onNavigate={navigate}
        onLogout={handleLogout}
      />

      <main className="container">
        {!auth.authenticated ? (
          <LandingPage auth={auth} authError={authError} onDevLogin={handleDevLogin} />
        ) : route.mode === 'follow-ups' ? (
          <FollowUps onNavigate={navigate} onNotify={notify} />
        ) : route.mode === 'inbox' ? (
          <AllServersInbox onNavigate={navigate} onNotify={notify} />
        ) : route.mode === 'member' && route.guildId ? (
          <MemberWorkspace
            guildId={route.guildId}
            onNavigate={navigate}
            onNotify={notify}
            onServersChanged={() => void loadServers()}
          />
        ) : route.mode === 'admin' && route.guildId ? (
          <AdminWorkspace
            guildId={route.guildId}
            onNavigate={navigate}
            onNotify={notify}
            onServersChanged={() => void loadServers()}
          />
        ) : (
          <ServerHub
            data={servers}
            loading={serversLoading}
            onRefresh={() => void loadServers()}
            onNavigate={navigate}
          />
        )}
      </main>

      <ToastRegion
        toasts={toasts}
        onDismiss={(id) => setToasts((p) => p.filter((t) => t.id !== id))}
      />
    </div>
  );
}

export default App;
