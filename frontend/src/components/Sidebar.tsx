import React from 'react';
import { NavLink } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { Role } from '../types';
import { Avatar } from './ui/Avatar';
import { Dumbbell, UserCheck, LayoutDashboard, Activity, LogOut, CalendarDays, Users, LucideIcon } from 'lucide-react';

interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
  iconClass: string;
  roles: Role[];
}

const STAFF: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN', 'ROLE_TRAINER'];
const ADMINS: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN'];
const ALL_ROLES: Role[] = ['ROLE_SUPER_ADMIN', 'ROLE_ADMIN', 'ROLE_TRAINER', 'ROLE_MEMBER'];

const NAV_ITEMS: NavItem[] = [
  { to: '/admin', label: 'Admin Management', icon: LayoutDashboard, iconClass: 'text-blue-300', roles: ADMINS },
  { to: '/check-in', label: 'Front-Desk Check-in', icon: UserCheck, iconClass: 'text-emerald-400', roles: STAFF },
  { to: '/classes', label: 'Class Schedules', icon: Users, iconClass: 'text-amber-400', roles: ALL_ROLES },
  { to: '/trainer', label: 'Workout Builder', icon: CalendarDays, iconClass: 'text-indigo-400', roles: ['ROLE_TRAINER'] },
  { to: '/member', label: 'My Progress', icon: Activity, iconClass: 'text-cyan-400', roles: ['ROLE_MEMBER'] },
];

const ROLE_LABEL: Record<Role, string> = {
  ROLE_SUPER_ADMIN: 'Super admin',
  ROLE_ADMIN: 'Administrator',
  ROLE_TRAINER: 'Trainer',
  ROLE_MEMBER: 'Member',
};

export const Sidebar: React.FC<{ onNavigate?: () => void }> = ({ onNavigate }) => {
  const { user, logout, hasRole } = useAuth();
  const items = NAV_ITEMS.filter((item) => hasRole(item.roles));

  return (
    <div className="flex flex-col h-full">
      <div className="p-6 border-b border-slate-800/80 flex items-center space-x-3">
        <div className="w-10 h-10 rounded-xl bg-gradient-to-tr from-blue-600 to-indigo-500 flex items-center justify-center shadow-lg shadow-blue-500/20">
          <Dumbbell className="w-6 h-6 text-white" aria-hidden />
        </div>
        <div>
          <p className="text-xl font-bold tracking-tight text-white">
            Apex<span className="text-blue-500">Gym</span>
          </p>
          <p className="text-xs text-slate-400 font-medium">Ops & Monitoring</p>
        </div>
      </div>

      <nav className="flex-1 p-4 space-y-1.5 overflow-y-auto" aria-label="Main navigation">
        {items.map(({ to, label, icon: Icon, iconClass }) => (
          <NavLink
            key={to}
            to={to}
            onClick={onNavigate}
            className={({ isActive }) =>
              `flex items-center space-x-3 px-3.5 py-2.5 rounded-xl font-medium text-sm transition-all duration-200 focus-ring ${
                isActive
                  ? 'bg-blue-600 text-white shadow-lg shadow-blue-600/25'
                  : 'text-slate-400 hover:text-white hover:bg-slate-800/60'
              }`
            }
          >
            {({ isActive }) => (
              <>
                <Icon className={`w-5 h-5 ${isActive ? 'text-white' : iconClass}`} aria-hidden />
                <span>{label}</span>
              </>
            )}
          </NavLink>
        ))}
      </nav>

      <div className="p-4 border-t border-slate-800/80 bg-slate-900/40">
        <div className="flex items-center space-x-3 mb-3">
          <Avatar name={user?.fullName} src={user?.avatarUrl} size="sm" />
          <div className="flex-1 min-w-0">
            <p className="text-sm font-semibold text-white truncate">{user?.fullName}</p>
            <p className="text-xs text-slate-400 truncate">{user ? ROLE_LABEL[user.role] : ''}</p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => logout('manual')}
          className="w-full flex items-center justify-center space-x-2 px-3 py-2 rounded-lg text-xs font-medium text-slate-400 hover:text-rose-400 hover:bg-rose-500/10 transition-colors focus-ring"
        >
          <LogOut className="w-4 h-4" aria-hidden />
          <span>Sign Out</span>
        </button>
      </div>
    </div>
  );
};
