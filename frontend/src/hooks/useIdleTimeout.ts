import { useCallback, useEffect, useRef, useState } from 'react';

const ACTIVITY_KEY = 'gym_last_activity';
const ACTIVITY_EVENTS = ['mousemove', 'mousedown', 'keydown', 'touchstart', 'scroll', 'wheel'] as const;

interface IdleTimeoutOptions {
  /** Total inactivity before sign-out. */
  timeoutMs: number;
  /** How long before sign-out to show the warning. */
  warningMs: number;
  onTimeout: () => void;
  enabled?: boolean;
}

/**
 * Signs the user out after a period of inactivity, with an advance warning.
 * Activity is shared across tabs (via a non-sensitive timestamp in localStorage) so an
 * active tab keeps background tabs alive.
 */
export const useIdleTimeout = ({ timeoutMs, warningMs, onTimeout, enabled = true }: IdleTimeoutOptions) => {
  const [secondsLeft, setSecondsLeft] = useState<number | null>(null);
  const lastWrite = useRef(0);
  const timedOut = useRef(false);
  const onTimeoutRef = useRef(onTimeout);
  onTimeoutRef.current = onTimeout;
  const secondsLeftRef = useRef<number | null>(secondsLeft);
  secondsLeftRef.current = secondsLeft;

  const markActive = useCallback(() => {
    const now = Date.now();
    // Throttle writes: high-frequency events like mousemove fire constantly
    if (now - lastWrite.current > 5000) {
      lastWrite.current = now;
      localStorage.setItem(ACTIVITY_KEY, String(now));
    }
  }, []);

  const staySignedIn = useCallback(() => {
    lastWrite.current = 0;
    markActive();
    setSecondsLeft(null);
  }, [markActive]);

  useEffect(() => {
    if (!enabled) return;
    timedOut.current = false;
    localStorage.setItem(ACTIVITY_KEY, String(Date.now()));

    const onActivity = () => {
      // Once the warning is visible, require an explicit "Stay signed in"
      if (secondsLeftRef.current === null) markActive();
    };
    ACTIVITY_EVENTS.forEach((evt) => window.addEventListener(evt, onActivity, { passive: true }));

    const interval = window.setInterval(() => {
      const last = Number(localStorage.getItem(ACTIVITY_KEY) || Date.now());
      const remaining = timeoutMs - (Date.now() - last);
      if (remaining <= 0) {
        if (!timedOut.current) {
          timedOut.current = true;
          setSecondsLeft(null);
          onTimeoutRef.current();
        }
      } else if (remaining <= warningMs) {
        setSecondsLeft(Math.ceil(remaining / 1000));
      } else {
        setSecondsLeft(null);
      }
    }, 1000);

    return () => {
      ACTIVITY_EVENTS.forEach((evt) => window.removeEventListener(evt, onActivity));
      window.clearInterval(interval);
    };
  }, [enabled, timeoutMs, warningMs, markActive]);

  return { secondsLeft, staySignedIn };
};
