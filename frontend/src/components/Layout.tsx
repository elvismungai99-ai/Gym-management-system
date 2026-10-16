import React, { Suspense, useEffect, useState } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { Dumbbell, Menu, X, Clock } from 'lucide-react';
import { Sidebar } from './Sidebar';
import { ErrorBoundary } from './ui/ErrorBoundary';
import { Modal } from './ui/Modal';
import { PageLoader } from './ui/Spinner';
import { useAuth } from '../context/AuthContext';
import { useIdleTimeout } from '../hooks/useIdleTimeout';

const MINUTE = 60_000;

export const Layout: React.FC = () => {
  const location = useLocation();
  const { user, logout } = useAuth();
  const [drawerOpen, setDrawerOpen] = useState(false);

  // Staff often share front-desk terminals: sign them out sooner than members
  const isStaff = user?.role !== 'ROLE_MEMBER';
  const { secondsLeft, staySignedIn } = useIdleTimeout({
    timeoutMs: (isStaff ? 15 : 30) * MINUTE,
    warningMs: MINUTE,
    onTimeout: () => logout('idle'),
    enabled: !!user,
  });

  useEffect(() => {
    setDrawerOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    if (!drawerOpen) return;
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setDrawerOpen(false);
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [drawerOpen]);

  return (
    <div className="flex min-h-screen bg-slate-950">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:fixed focus:top-3 focus:left-3 focus:z-[70] focus:px-4 focus:py-2 focus:rounded-lg focus:bg-blue-600 focus:text-white"
      >
        Skip to content
      </a>

      {/* Desktop sidebar */}
      <aside className="hidden lg:flex w-64 glass-panel border-r border-slate-800 flex-col h-screen sticky top-0">
        <Sidebar />
      </aside>

      {/* Mobile drawer */}
      {drawerOpen && (
        <div className="lg:hidden fixed inset-0 z-40" role="dialog" aria-modal="true" aria-label="Navigation menu">
          <div className="absolute inset-0 bg-black/60 backdrop-blur-sm animate-fade-in" onClick={() => setDrawerOpen(false)} />
          <aside className="absolute inset-y-0 left-0 w-72 max-w-[85vw] glass-panel border-r border-slate-800 shadow-2xl animate-slide-up">
            <button
              type="button"
              onClick={() => setDrawerOpen(false)}
              className="absolute top-5 right-4 p-2 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 focus-ring"
              aria-label="Close menu"
            >
              <X className="w-5 h-5" />
            </button>
            <Sidebar onNavigate={() => setDrawerOpen(false)} />
          </aside>
        </div>
      )}

      <div className="flex-1 min-w-0 flex flex-col">
        {/* Mobile top bar */}
        <header className="lg:hidden sticky top-0 z-30 flex items-center justify-between px-4 py-3 glass-panel border-b border-slate-800">
          <button
            type="button"
            onClick={() => setDrawerOpen(true)}
            className="p-2 -ml-2 rounded-lg text-slate-300 hover:text-white hover:bg-slate-800 focus-ring"
            aria-label="Open menu"
            aria-expanded={drawerOpen}
          >
            <Menu className="w-6 h-6" />
          </button>
          <div className="flex items-center gap-2">
            <Dumbbell className="w-5 h-5 text-blue-500" aria-hidden />
            <span className="font-bold text-white">
              Apex<span className="text-blue-500">Gym</span>
            </span>
          </div>
          <span className="w-10" aria-hidden />
        </header>

        <main id="main-content" tabIndex={-1} className="flex-1 overflow-y-auto p-4 sm:p-6 lg:p-8 max-w-7xl mx-auto w-full focus:outline-none">
          <ErrorBoundary key={location.pathname}>
            <Suspense fallback={<PageLoader />}>
              <Outlet />
            </Suspense>
          </ErrorBoundary>
        </main>
      </div>

      <Modal
        open={secondsLeft !== null}
        title="Are you still there?"
        description={
          <span className="flex items-center gap-2">
            <Clock className="w-4 h-4 text-amber-400" aria-hidden />
            For security you'll be signed out in <strong className="text-white tabular-nums">{secondsLeft}s</strong>.
          </span>
        }
        onClose={staySignedIn}
        size="sm"
      >
        <div className="flex flex-col-reverse sm:flex-row gap-3 pt-2">
          <button
            type="button"
            onClick={() => logout('manual')}
            className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
          >
            Sign out now
          </button>
          <button
            type="button"
            data-autofocus
            onClick={staySignedIn}
            className="flex-1 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold focus-ring"
          >
            Stay signed in
          </button>
        </div>
      </Modal>
    </div>
  );
};
