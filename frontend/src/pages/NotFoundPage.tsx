import React from 'react';
import { Link } from 'react-router-dom';
import { Compass } from 'lucide-react';
import { homePathFor, useAuth } from '../context/AuthContext';

export const NotFoundPage: React.FC = () => {
  const { user } = useAuth();
  return (
    <div className="min-h-screen bg-slate-950 flex items-center justify-center p-6">
      <div className="glass-panel max-w-md w-full p-8 rounded-3xl text-center border border-slate-800">
        <div className="w-14 h-14 rounded-2xl bg-blue-500/10 flex items-center justify-center mx-auto mb-4">
          <Compass className="w-7 h-7 text-blue-400" aria-hidden />
        </div>
        <h1 className="text-2xl font-bold text-white">Page not found</h1>
        <p className="text-sm text-slate-400 mt-2">The page you're looking for doesn't exist or has moved.</p>
        <Link
          to={user ? homePathFor(user.role) : '/login'}
          className="mt-6 inline-flex px-5 py-2.5 rounded-xl bg-blue-600 hover:bg-blue-500 text-white text-sm font-semibold focus-ring"
        >
          {user ? 'Back to dashboard' : 'Go to sign in'}
        </Link>
      </div>
    </div>
  );
};
