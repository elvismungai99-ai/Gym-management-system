import React from 'react';

interface AvatarProps {
  name?: string;
  src?: string | null;
  size?: 'sm' | 'md' | 'lg';
  className?: string;
}

const PALETTE = ['bg-blue-600', 'bg-indigo-600', 'bg-emerald-600', 'bg-cyan-600', 'bg-violet-600', 'bg-amber-600', 'bg-rose-600'];

const SIZES = { sm: 'w-9 h-9 text-xs', md: 'w-11 h-11 text-sm', lg: 'w-14 h-14 text-base' };

/** Only same-origin or https images; anything else (e.g. javascript:, data:) falls back to initials. */
const isSafeImage = (src?: string | null): src is string => !!src && (/^https:\/\//i.test(src) || src.startsWith('/'));

/**
 * Initials avatar. Replaces the hard-coded third-party stock photo, which leaked every page
 * view to an external CDN and showed the same face for every member.
 */
export const Avatar: React.FC<AvatarProps> = ({ name = '', src, size = 'md', className = '' }) => {
  const [failed, setFailed] = React.useState(false);
  const initials =
    name
      .split(/\s+/)
      .filter(Boolean)
      .slice(0, 2)
      .map((p) => p[0]?.toUpperCase())
      .join('') || '?';
  const color = PALETTE[Array.from(name).reduce((sum, ch) => sum + ch.charCodeAt(0), 0) % PALETTE.length];

  if (isSafeImage(src) && !failed) {
    return (
      <img
        src={src}
        alt=""
        referrerPolicy="no-referrer"
        onError={() => setFailed(true)}
        className={`${SIZES[size]} rounded-xl object-cover border border-slate-700 ${className}`}
      />
    );
  }

  return (
    <div
      aria-hidden
      className={`${SIZES[size]} ${color} rounded-xl flex items-center justify-center font-bold text-white flex-shrink-0 ${className}`}
    >
      {initials}
    </div>
  );
};
