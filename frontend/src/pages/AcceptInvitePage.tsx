import React, { useState, useEffect } from 'react';
import { useSearchParams, useNavigate } from 'react-router-dom';
import { authApi } from '../api/client';
import { useAuth } from '../context/AuthContext';
import { InvitationDetailsResponse } from '../types';
import { Dumbbell, ShieldCheck, ArrowRight, AlertCircle, CheckCircle2 } from 'lucide-react';

export const AcceptInvitePage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';
  const navigate = useNavigate();
  const { setSession } = useAuth();

  const [invitation, setInvitation] = useState<InvitationDetailsResponse | null>(null);
  const [isValidating, setIsValidating] = useState(true);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [phone, setPhone] = useState('');

  useEffect(() => {
    if (!token) {
      setError('No invitation token provided in the URL.');
      setIsValidating(false);
      return;
    }

    validateToken(token);
  }, [token]);

  const validateToken = async (tok: string) => {
    try {
      const res = await authApi.getInvitation(tok);
      if (!res.valid) {
        setError(res.message || 'Invitation is invalid or has expired.');
      } else {
        setInvitation(res);
      }
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to validate invitation token.');
    } finally {
      setIsValidating(false);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');

    if (password !== confirmPassword) {
      setError('Passwords do not match');
      return;
    }

    if (password.length < 8) {
      setError('Password must be at least 8 characters in length');
      return;
    }

    const passwordPattern = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).*$/;
    if (!passwordPattern.test(password)) {
      setError('Password must contain at least one uppercase letter, one lowercase letter, and one number');
      return;
    }

    setIsSubmitting(true);
    try {
      const authRes = await authApi.acceptInvitation({
        token,
        password,
        phone: phone || undefined,
      });

      setSession(authRes);
      setSuccess(true);
      setTimeout(() => {
        if (authRes.user.role === 'ROLE_MEMBER') {
          navigate('/member');
        } else {
          navigate('/check-in');
        }
      }, 1500);
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to accept invitation. Please try again.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-950 flex flex-col justify-center items-center p-4 relative overflow-hidden">
      <div className="absolute top-1/4 left-1/2 -translate-x-1/2 -translate-y-1/2 w-[600px] h-[600px] bg-blue-600/10 rounded-full blur-3xl pointer-events-none" />

      <div className="w-full max-w-lg z-10">
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-500 shadow-xl shadow-blue-500/25 mb-4">
            <Dumbbell className="w-7 h-7 text-white" />
          </div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">
            Apex<span className="text-blue-500">Gym</span>
          </h1>
          <p className="text-slate-400 text-sm mt-1">Staff Team Onboarding</p>
        </div>

        <div className="glass-panel p-8 rounded-3xl shadow-2xl border border-slate-800">
          {isValidating ? (
            <div className="text-center py-8 text-slate-400 text-sm">
              Verifying your invitation token...
            </div>
          ) : error && !invitation ? (
            <div className="text-center py-6 space-y-4">
              <AlertCircle className="w-12 h-12 text-rose-400 mx-auto" />
              <h2 className="text-lg font-bold text-white">Invalid or Expired Invitation</h2>
              <p className="text-xs text-slate-400 max-w-sm mx-auto">{error}</p>
              <button
                onClick={() => navigate('/login')}
                className="mt-4 px-4 py-2 bg-slate-800 hover:bg-slate-700 text-white rounded-xl text-xs font-semibold"
              >
                Return to Sign In
              </button>
            </div>
          ) : success ? (
            <div className="text-center py-8 space-y-3">
              <CheckCircle2 className="w-12 h-12 text-emerald-400 mx-auto" />
              <h2 className="text-xl font-bold text-white">Welcome to the Team!</h2>
              <p className="text-xs text-slate-400">
                Your staff account is activated. Redirecting you to your dashboard...
              </p>
            </div>
          ) : (
            <div className="space-y-6">
              <div className="p-4 rounded-2xl bg-blue-600/10 border border-blue-500/20 text-xs">
                <div className="flex items-center space-x-2 text-blue-400 font-bold mb-1">
                  <ShieldCheck className="w-4 h-4" />
                  <span>Official Staff Invitation</span>
                </div>
                <p className="text-slate-300">
                  Welcome, <strong className="text-white">{invitation?.firstName} {invitation?.lastName}</strong>! You've been invited to join the ApexGym team with the role of{' '}
                  <span className="px-2 py-0.5 rounded bg-blue-500/20 text-blue-300 font-bold font-mono">
                    {invitation?.role.replace('ROLE_', '')}
                  </span>.
                </p>
                <p className="text-slate-400 text-[11px] mt-1">Email: {invitation?.email}</p>
              </div>

              {error && (
                <div className="p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs font-medium">
                  {error}
                </div>
              )}

              <form onSubmit={handleSubmit} className="space-y-4">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Phone Number (Optional)
                  </label>
                  <input
                    type="tel"
                    value={phone}
                    onChange={(e) => setPhone(e.target.value)}
                    className="w-full px-4 py-3 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 text-sm"
                    placeholder="+1 555-0100"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                      Set Password
                    </label>
                    <input
                      type="password"
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 text-sm"
                      placeholder="Min 8 chars"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                      Confirm Password
                    </label>
                    <input
                      type="password"
                      value={confirmPassword}
                      onChange={(e) => setConfirmPassword(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 text-sm"
                      placeholder="Repeat password"
                    />
                  </div>
                </div>

                <p className="text-[11px] text-slate-400">
                  Password must contain at least 8 characters with 1 uppercase letter, 1 lowercase letter, and 1 number.
                </p>

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="w-full mt-2 py-3.5 px-4 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white font-semibold rounded-xl shadow-lg shadow-blue-600/30 transition-all flex items-center justify-center space-x-2 text-sm disabled:opacity-50"
                >
                  <span>{isSubmitting ? 'Activating Account...' : 'Accept Invitation & Enter'}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </form>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

