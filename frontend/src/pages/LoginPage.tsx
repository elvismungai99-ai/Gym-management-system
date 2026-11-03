import React, { useState, useEffect, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { homePathFor, LogoutReason, useAuth } from '../context/AuthContext';
import { Role } from '../types';
import { authApi, getErrorMessage } from '../api/client';
import { Dumbbell, ArrowRight, UserPlus, LogIn, Sparkles, KeyRound, CheckCircle, ShieldAlert } from 'lucide-react';

export const LoginPage: React.FC = () => {
  const [viewMode, setViewMode] = useState<'login' | 'register' | 'forgot' | 'bootstrap'>('login');
  const [isCheckingBootstrap, setIsCheckingBootstrap] = useState(true);

  // Login form state
  const [loginEmail, setLoginEmail] = useState('');
  const [loginPassword, setLoginPassword] = useState('');

  // Forgot password form state
  const [forgotEmail, setForgotEmail] = useState('');

  // Registration & Bootstrap form state
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [regEmail, setRegEmail] = useState('');
  const [phone, setPhone] = useState('');
  const [regPassword, setRegPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [selectedRole, setSelectedRole] = useState<Role>('ROLE_MEMBER');

  const [error, setError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');
  const [isLoading, setIsLoading] = useState(false);

  const { login, register, bootstrap, user, isLoading: isSessionLoading } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const navState = (location.state ?? {}) as { reason?: LogoutReason; from?: string };

  const SESSION_NOTICES: Partial<Record<LogoutReason, string>> = {
    expired: 'Your session expired. Please sign in again to continue.',
    idle: 'You were signed out after a period of inactivity.',
    'password-changed': 'Password updated. Please sign in with your new password.',
    'other-tab': 'You signed out in another tab.',
  };
  const sessionNotice = navState.reason ? SESSION_NOTICES[navState.reason] : undefined;

  /** Send users back where they were, but only to an in-app path their role can open. */
  const redirectAfterLogin = (role: Role) => {
    const from = navState.from;
    const safeFrom = from && from.startsWith('/') && !from.startsWith('//') && !from.startsWith('/login') ? from : null;
    const memberArea = (path: string) => path.startsWith('/member');
    const allowed = safeFrom && (role === 'ROLE_MEMBER' ? memberArea(safeFrom) : !memberArea(safeFrom));
    navigate(allowed ? safeFrom! : homePathFor(role), { replace: true });
  };

  // Already signed in (e.g. opened /login in a new tab): go straight to the app.
  // Skipped while this page is completing its own sign-in, which redirects itself.
  const signingInRef = useRef(false);
  useEffect(() => {
    if (!isSessionLoading && user && !signingInRef.current) {
      navigate(homePathFor(user.role), { replace: true });
    }
  }, [isSessionLoading, user, navigate]);

  useEffect(() => {
    checkBootstrap();
  }, []);

  const checkBootstrap = async () => {
    try {
      const res = await authApi.getBootstrapStatus();
      if (!res.bootstrapped) {
        setViewMode('bootstrap');
      }
    } catch (err) {
      console.error('Failed to query bootstrap status', err);
    } finally {
      setIsCheckingBootstrap(false);
    }
  };

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMessage('');
    setIsLoading(true);

    try {
      signingInRef.current = true;
      const signedIn = await login(loginEmail.trim(), loginPassword);
      redirectAfterLogin(signedIn.role);
    } catch (err: any) {
      signingInRef.current = false;
      setError(getErrorMessage(err, 'Invalid email or password credentials'));
    } finally {
      setIsLoading(false);
    }
  };

  const validatePassword = (pass: string, confirm: string): boolean => {
    if (pass !== confirm) {
      setError('Passwords do not match');
      return false;
    }
    if (pass.length < 8) {
      setError('Password must be at least 8 characters in length');
      return false;
    }
    const passwordPattern = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).*$/;
    if (!passwordPattern.test(pass)) {
      setError('Password must include at least one uppercase letter, one lowercase letter, and one number');
      return false;
    }
    return true;
  };

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMessage('');

    if (!validatePassword(regPassword, confirmPassword)) {
      return;
    }

    setIsLoading(true);
    try {
      signingInRef.current = true;
      const created = await register({
        email: regEmail.trim(),
        password: regPassword,
        firstName,
        lastName,
        phone: phone || undefined,
        role: selectedRole,
      });

      if (created.status === 'PENDING_APPROVAL') {
        signingInRef.current = false;
        setLoginEmail(regEmail.trim());
        setViewMode('login');
        if (selectedRole === 'ROLE_ADMIN') {
          setSuccessMessage(
            'Your Admin / Front Office account has been created and is awaiting authorization from the Super Administrator before you can sign in.'
          );
        } else {
          setSuccessMessage(
            'Your Trainer account has been created and is awaiting authorization from the Admin / Front Office before you can sign in.'
          );
        }
        return;
      }

      navigate(homePathFor(created.role), { replace: true });
    } catch (err: any) {
      signingInRef.current = false;
      setError(getErrorMessage(err, 'Registration failed. Please verify your details.'));
    } finally {
      setIsLoading(false);
    }
  };

  const handleBootstrap = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMessage('');

    if (!validatePassword(regPassword, confirmPassword)) {
      return;
    }

    setIsLoading(true);
    try {
      signingInRef.current = true;
      await bootstrap({
        email: regEmail,
        password: regPassword,
        firstName,
        lastName,
        phone: phone || undefined,
      });

      navigate('/admin', { replace: true });
    } catch (err: any) {
      signingInRef.current = false;
      setError(getErrorMessage(err, 'Bootstrap initialization failed. Please try again.'));
    } finally {
      setIsLoading(false);
    }
  };

  const handleForgotPassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccessMessage('');
    setIsLoading(true);

    try {
      const res = await authApi.forgotPassword(forgotEmail);
      setSuccessMessage(res.message || 'If an account exists with this email, password reset instructions have been sent.');
    } catch (err: any) {
      setSuccessMessage('If an account exists with this email, password reset instructions have been sent.');
    } finally {
      setIsLoading(false);
    }
  };

  if (isCheckingBootstrap) {
    return (
      <div className="min-h-screen bg-slate-950 flex items-center justify-center text-slate-400 text-sm">
        Initializing security system...
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-950 flex flex-col justify-center items-center p-4 relative overflow-hidden">
      {/* Dynamic Background Glows */}
      <div className="absolute top-1/4 left-1/2 -translate-x-1/2 -translate-y-1/2 w-[600px] h-[600px] bg-blue-600/10 rounded-full blur-3xl pointer-events-none" />
      <div className="absolute bottom-10 right-10 w-[400px] h-[400px] bg-emerald-600/10 rounded-full blur-3xl pointer-events-none" />

      <div className="w-full max-w-lg z-10">
        {/* Brand Header */}
        <div className="text-center mb-6">
          <div className="inline-flex items-center justify-center w-14 h-14 rounded-2xl bg-gradient-to-tr from-blue-600 to-indigo-500 shadow-xl shadow-blue-500/25 mb-4">
            <Dumbbell className="w-7 h-7 text-white" />
          </div>
          <h1 className="text-3xl font-extrabold text-white tracking-tight">
            Apex<span className="text-blue-500">Gym</span>
          </h1>
          <p className="text-slate-400 text-sm mt-1">Gym Management & Member Fitness Monitoring</p>
        </div>

        {/* Auth Card */}
        <div className="glass-panel p-8 rounded-3xl shadow-2xl border border-slate-800">
          {/* Header Tabs (only visible when not in bootstrap or forgot view) */}
          {viewMode !== 'bootstrap' && viewMode !== 'forgot' && (
            <div className="flex border-b border-slate-800 mb-6">
              <button
                type="button"
                onClick={() => {
                  setViewMode('login');
                  setError('');
                  setSuccessMessage('');
                }}
                className={`flex-1 pb-3 text-sm font-semibold flex items-center justify-center space-x-2 border-b-2 transition-all ${
                  viewMode === 'login'
                    ? 'border-blue-500 text-blue-400'
                    : 'border-transparent text-slate-400 hover:text-slate-200'
                }`}
              >
                <LogIn className="w-4 h-4" />
                <span>Sign In</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  setViewMode('register');
                  setError('');
                  setSuccessMessage('');
                }}
                className={`flex-1 pb-3 text-sm font-semibold flex items-center justify-center space-x-2 border-b-2 transition-all ${
                  viewMode === 'register'
                    ? 'border-blue-500 text-blue-400'
                    : 'border-transparent text-slate-400 hover:text-slate-200'
                }`}
              >
                <UserPlus className="w-4 h-4" />
                <span>Create Account</span>
              </button>
            </div>
          )}

          {sessionNotice && !error && viewMode === 'login' && (
            <div role="status" className="mb-5 p-3.5 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs font-medium leading-relaxed flex items-center space-x-2">
              <ShieldAlert className="w-4 h-4 flex-shrink-0" aria-hidden />
              <span>{sessionNotice}</span>
            </div>
          )}

          {error && (
            <div role="alert" className="mb-5 p-3.5 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-400 text-xs font-medium leading-relaxed">
              {error}
            </div>
          )}

          {successMessage && (
            <div className="mb-5 p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-400 text-xs font-medium leading-relaxed flex items-center space-x-2">
              <CheckCircle className="w-4 h-4 flex-shrink-0" />
              <span>{successMessage}</span>
            </div>
          )}

          {/* 1. MASTER SUPER ADMIN BOOTSTRAP VIEW */}
          {viewMode === 'bootstrap' && (
            <div className="space-y-4">
              <div className="p-4 rounded-2xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs leading-relaxed flex items-start space-x-3 mb-2">
                <Sparkles className="w-5 h-5 flex-shrink-0 mt-0.5 text-amber-400" />
                <div>
                  <h4 className="font-bold text-amber-200 text-sm">System Initialization Required</h4>
                  <p className="mt-1">
                    No administrator account exists yet. Create the master Super Administrator account to bootstrap the gym management system.
                  </p>
                </div>
              </div>

              <form onSubmit={handleBootstrap} className="space-y-4">
                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                      First Name
                    </label>
                    <input
                      type="text"
                      value={firstName}
                      autoComplete="given-name"
                      onChange={(e) => setFirstName(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
                      placeholder="Super"
                    />
                  </div>
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                      Last Name
                    </label>
                    <input
                      type="text"
                      value={lastName}
                      autoComplete="family-name"
                      onChange={(e) => setLastName(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
                      placeholder="Admin"
                    />
                  </div>
                </div>

                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Master Email Address
                  </label>
                  <input
                    type="email"
                    value={regEmail}
                    autoComplete="email"
                    onChange={(e) => setRegEmail(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
                    placeholder="admin@apexfitness.com"
                  />
                </div>

                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Phone (Optional)
                  </label>
                  <input
                    type="tel"
                    value={phone}
                    autoComplete="tel"
                    onChange={(e) => setPhone(e.target.value)}
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
                    placeholder="+1 555-0100"
                  />
                </div>

                <div className="grid grid-cols-2 gap-3">
                  <div>
                    <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                      Master Password
                    </label>
                    <input
                      type="password"
                      value={regPassword}
                      autoComplete="new-password"
                      onChange={(e) => setRegPassword(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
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
                      autoComplete="new-password"
                      onChange={(e) => setConfirmPassword(e.target.value)}
                      required
                      className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-amber-500"
                      placeholder="Repeat password"
                    />
                  </div>
                </div>

                <button
                  type="submit"
                  disabled={isLoading}
                  className="w-full mt-2 py-3.5 px-4 bg-gradient-to-r from-amber-600 to-amber-500 hover:from-amber-500 hover:to-amber-400 text-slate-950 font-bold rounded-xl shadow-lg shadow-amber-500/20 transition-all flex items-center justify-center space-x-2 text-sm disabled:opacity-50"
                >
                  <span>{isLoading ? 'Initializing System...' : 'Bootstrap & Enter Management'}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </form>
            </div>
          )}

          {/* 2. SIGN IN VIEW */}
          {viewMode === 'login' && (
            <form onSubmit={handleLogin} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Email Address
                </label>
                <input
                  type="email"
                  value={loginEmail}
                  autoComplete="username"
                  onChange={(e) => setLoginEmail(e.target.value)}
                  required
                  className="w-full px-4 py-3 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 focus:ring-1 focus:ring-blue-500 transition-colors text-sm"
                  placeholder="name@example.com"
                />
              </div>

              <div>
                <div className="flex justify-between items-center mb-1.5">
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider">
                    Password
                  </label>
                  <button
                    type="button"
                    onClick={() => {
                      setViewMode('forgot');
                      setError('');
                      setSuccessMessage('');
                    }}
                    className="text-xs text-blue-400 hover:text-blue-300 font-medium"
                  >
                    Forgot Password?
                  </button>
                </div>
                <input
                  type="password"
                  value={loginPassword}
                  autoComplete="current-password"
                  onChange={(e) => setLoginPassword(e.target.value)}
                  required
                  className="w-full px-4 py-3 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 focus:ring-1 focus:ring-blue-500 transition-colors text-sm"
                  placeholder="••••••••"
                />
              </div>

              <button
                type="submit"
                disabled={isLoading}
                className="w-full mt-2 py-3.5 px-4 bg-blue-600 hover:bg-blue-500 active:bg-blue-700 text-white font-semibold rounded-xl shadow-lg shadow-blue-600/30 transition-all duration-200 flex items-center justify-center space-x-2 text-sm disabled:opacity-50"
              >
                <span>{isLoading ? 'Authenticating...' : 'Sign In'}</span>
                <ArrowRight className="w-4 h-4" />
              </button>

              <div className="pt-4 text-center">
                <p className="text-xs text-slate-400">
                  New member at ApexGym?{' '}
                  <button
                    type="button"
                    onClick={() => {
                      setViewMode('register');
                      setError('');
                      setSuccessMessage('');
                    }}
                    className="text-blue-400 hover:text-blue-300 font-semibold"
                  >
                    Register your member account
                  </button>
                </p>
              </div>
            </form>
          )}

          {/* 3. FORGOT PASSWORD VIEW */}
          {viewMode === 'forgot' && (
            <div className="space-y-4">
              <div className="text-center mb-4">
                <KeyRound className="w-10 h-10 text-blue-400 mx-auto mb-2" />
                <h3 className="text-lg font-bold text-white">Reset Your Password</h3>
                <p className="text-xs text-slate-400 mt-1">
                  Enter your email address and we'll send you instructions to reset your password.
                </p>
              </div>

              <form onSubmit={handleForgotPassword} className="space-y-4">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Account Email Address
                  </label>
                  <input
                    type="email"
                    value={forgotEmail}
                    autoComplete="email"
                    onChange={(e) => setForgotEmail(e.target.value)}
                    required
                    className="w-full px-4 py-3 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 focus:outline-none focus:border-blue-500 text-sm"
                    placeholder="name@example.com"
                  />
                </div>

                <button
                  type="submit"
                  disabled={isLoading}
                  className="w-full py-3.5 px-4 bg-blue-600 hover:bg-blue-500 text-white font-semibold rounded-xl shadow-lg shadow-blue-600/30 text-sm disabled:opacity-50 transition-all"
                >
                  {isLoading ? 'Sending Instructions...' : 'Send Password Reset Link'}
                </button>

                <div className="pt-2 text-center">
                  <button
                    type="button"
                    onClick={() => {
                      setViewMode('login');
                      setError('');
                      setSuccessMessage('');
                    }}
                    className="text-xs text-slate-400 hover:text-slate-200 font-medium"
                  >
                    ← Back to Sign In
                  </button>
                </div>
              </form>
            </div>
          )}

          {/* 4. ACCOUNT REGISTRATION VIEW WITH ROLE SELECTION & AUTHORIZATION HIERARCHY */}
          {viewMode === 'register' && (
            <form onSubmit={handleRegister} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-2">
                  Choose Account Role
                </label>
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                  {[
                    {
                      role: 'ROLE_MEMBER' as Role,
                      title: 'Gym Member',
                      sub: 'Immediate access',
                      desc: 'Check-in, workouts & fitness progress',
                    },
                    {
                      role: 'ROLE_TRAINER' as Role,
                      title: 'Trainer',
                      sub: 'Authorized by Admin',
                      desc: 'Workout builder & member coaching',
                    },
                    {
                      role: 'ROLE_ADMIN' as Role,
                      title: 'Admin / Front Office',
                      sub: 'Authorized by Super Admin',
                      desc: 'Front desk, attendance register & billing',
                    },
                  ].map((opt) => {
                    const active = selectedRole === opt.role;
                    return (
                      <button
                        key={opt.role}
                        type="button"
                        onClick={() => setSelectedRole(opt.role)}
                        className={`text-left p-3 rounded-xl border transition-all ${
                          active
                            ? 'bg-blue-600/15 border-blue-500 text-white shadow-md shadow-blue-500/10'
                            : 'bg-slate-900/70 border-slate-800 text-slate-300 hover:border-slate-700'
                        }`}
                      >
                        <div className="flex items-center justify-between">
                          <span className="text-xs font-bold">{opt.title}</span>
                          {active && <CheckCircle className="w-3.5 h-3.5 text-blue-400 flex-shrink-0" />}
                        </div>
                        <p className="text-[10px] font-semibold text-blue-400 mt-0.5">{opt.sub}</p>
                        <p className="text-[10px] text-slate-400 mt-1 leading-snug">{opt.desc}</p>
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    First Name
                  </label>
                  <input
                    type="text"
                    value={firstName}
                    autoComplete="given-name"
                    onChange={(e) => setFirstName(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
                    placeholder="John"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Last Name
                  </label>
                  <input
                    type="text"
                    value={lastName}
                    autoComplete="family-name"
                    onChange={(e) => setLastName(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
                    placeholder="Doe"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Email Address
                </label>
                <input
                  type="email"
                  value={regEmail}
                  autoComplete="email"
                  onChange={(e) => setRegEmail(e.target.value)}
                  required
                  className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
                  placeholder="john.doe@example.com"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Phone Number <span className="text-slate-500 font-normal">(Optional)</span>
                </label>
                <input
                  type="tel"
                  value={phone}
                  autoComplete="tel"
                  onChange={(e) => setPhone(e.target.value)}
                  className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
                  placeholder="+1 555-0199"
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                    Password
                  </label>
                  <input
                    type="password"
                    value={regPassword}
                    autoComplete="new-password"
                    onChange={(e) => setRegPassword(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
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
                    autoComplete="new-password"
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 bg-slate-900/80 border border-slate-700/80 rounded-xl text-white placeholder-slate-500 text-sm focus:outline-none focus:border-blue-500"
                    placeholder="Repeat password"
                  />
                </div>
              </div>

              <p className="text-[11px] text-slate-400">
                Password must contain at least 8 characters with 1 uppercase letter, 1 lowercase letter, and 1 number.
              </p>

              <button
                type="submit"
                disabled={isLoading}
                className="w-full mt-2 py-3.5 px-4 bg-gradient-to-r from-blue-600 to-indigo-600 hover:from-blue-500 hover:to-indigo-500 text-white font-semibold rounded-xl shadow-lg shadow-blue-600/30 transition-all duration-200 flex items-center justify-center space-x-2 text-sm disabled:opacity-50"
              >
                <span>
                  {isLoading
                    ? 'Creating Account...'
                    : selectedRole === 'ROLE_ADMIN'
                    ? 'Register as Admin / Front Office'
                    : selectedRole === 'ROLE_TRAINER'
                    ? 'Register as Trainer'
                    : 'Register as Gym Member'}
                </span>
                <ArrowRight className="w-4 h-4" />
              </button>

              <div className="pt-2 text-center">
                <p className="text-xs text-slate-400">
                  Already have an account?{' '}
                  <button
                    type="button"
                    onClick={() => {
                      setViewMode('login');
                      setError('');
                      setSuccessMessage('');
                    }}
                    className="text-blue-400 hover:text-blue-300 font-semibold"
                  >
                    Sign in here
                  </button>
                </p>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};
