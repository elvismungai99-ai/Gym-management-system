import React, { useEffect, useState } from 'react';
import { useSearchParams, useNavigate } from 'react-router-dom';
import { authApi, getErrorMessage } from '../api/client';
import { Dumbbell, CheckCircle2, AlertCircle } from 'lucide-react';

export const VerifyEmailPage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';
  const navigate = useNavigate();

  const [isLoading, setIsLoading] = useState(true);
  const [success, setSuccess] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!token) {
      setError('Verification token is missing from the link.');
      setIsLoading(false);
      return;
    }

    verifyToken(token);
  }, [token]);

  const verifyToken = async (tok: string) => {
    try {
      await authApi.verifyEmail(tok);
      setSuccess(true);
    } catch (err: any) {
      setError(getErrorMessage(err, 'Verification token is invalid or has expired.'));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-950 flex flex-col justify-center items-center p-4 relative overflow-hidden">
      <div className="absolute top-1/4 left-1/2 -translate-x-1/2 -translate-y-1/2 w-[600px] h-[600px] bg-blue-600/10 rounded-full blur-3xl pointer-events-none" />

      <div className="w-full max-w-md z-10">
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-500 shadow-xl shadow-blue-500/25 mb-4">
            <Dumbbell className="w-7 h-7 text-white" />
          </div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">
            Apex<span className="text-blue-500">Gym</span>
          </h1>
          <p className="text-slate-400 text-sm mt-1">Email Verification</p>
        </div>

        <div className="glass-panel p-8 rounded-3xl shadow-2xl border border-slate-800 text-center">
          {isLoading ? (
            <div className="py-8 text-slate-400 text-sm">
              Verifying your email address...
            </div>
          ) : success ? (
            <div className="py-4 space-y-4">
              <CheckCircle2 className="w-14 h-14 text-emerald-400 mx-auto" />
              <h2 className="text-xl font-bold text-white">Email Successfully Verified!</h2>
              <p className="text-xs text-slate-400 leading-relaxed">
                Thank you for confirming your email address. Your account is fully verified and ready.
              </p>
              <button
                onClick={() => navigate('/login')}
                className="w-full py-3 bg-blue-600 hover:bg-blue-500 text-white rounded-xl text-sm font-semibold transition-all mt-4"
              >
                Proceed to Sign In
              </button>
            </div>
          ) : (
            <div className="py-4 space-y-4">
              <AlertCircle className="w-14 h-14 text-rose-400 mx-auto" />
              <h2 className="text-xl font-bold text-white">Verification Failed</h2>
              <p className="text-xs text-rose-300 leading-relaxed">{error}</p>
              <button
                onClick={() => navigate('/login')}
                className="w-full py-3 bg-slate-800 hover:bg-slate-700 text-white rounded-xl text-sm font-semibold transition-all mt-4"
              >
                Return to Sign In
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

