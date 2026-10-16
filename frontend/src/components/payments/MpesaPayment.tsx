import React, { useCallback, useEffect, useRef, useState } from 'react';
import { CheckCircle2, Smartphone, XCircle, RotateCcw } from 'lucide-react';
import { billingApi, parseApiError } from '../../api/client';
import { MpesaPaymentPurpose, MpesaPaymentStatusResponse } from '../../types';
import { formatCurrency } from '../../utils/format';
import { Spinner } from '../ui/Spinner';

interface MpesaPaymentProps {
  purpose: MpesaPaymentPurpose;
  planId: string;
  /** Amount shown to the user (the server computes the authoritative amount). */
  amount: number;
  memberProfileId?: string;
  subscriptionId?: string;
  defaultPhone?: string;
  /** Wording for who holds the phone, e.g. "the member" at the front desk, "you" in the portal. */
  payerLabel?: 'you' | 'the member';
  onSuccess: (result: MpesaPaymentStatusResponse) => void;
  onCancel?: () => void;
}

const POLL_INTERVAL_MS = 3000;
const POLL_TIMEOUT_MS = 3 * 60 * 1000;

/** Accepts 07.., 01.., 7.., +254.. and 254.. Kenyan mobile numbers. */
const isValidKenyanMobile = (value: string) => {
  const digits = value.replace(/[\s\-()+]/g, '');
  return /^(?:254|0)?(7|1)\d{8}$/.test(digits);
};

type Stage = 'form' | 'waiting' | 'success' | 'failed' | 'slow';

/**
 * Lipa Na M-Pesa (STK push) flow: enter phone -> PIN prompt on the phone -> live status.
 * The server confirms the result with Safaricom; this component only polls and reports.
 */
export const MpesaPayment: React.FC<MpesaPaymentProps> = ({
  purpose,
  planId,
  amount,
  memberProfileId,
  subscriptionId,
  defaultPhone = '',
  payerLabel = 'the member',
  onSuccess,
  onCancel,
}) => {
  const [phone, setPhone] = useState(defaultPhone);
  const [stage, setStage] = useState<Stage>('form');
  const [message, setMessage] = useState('');
  const [isSending, setIsSending] = useState(false);
  const [maskedPhone, setMaskedPhone] = useState<string | undefined>();
  const pollTimer = useRef<number | null>(null);
  const startedAt = useRef(0);
  const mounted = useRef(true);
  const onSuccessRef = useRef(onSuccess);
  onSuccessRef.current = onSuccess;

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (pollTimer.current) window.clearTimeout(pollTimer.current);
    };
  }, []);

  const finish = useCallback((res: MpesaPaymentStatusResponse) => {
    if (res.status === 'SUCCESS') {
      setStage('success');
      setMessage(res.message);
      onSuccessRef.current(res);
    } else {
      setStage('failed');
      setMessage(res.message || 'The M-Pesa payment was not completed.');
    }
  }, []);

  const poll = useCallback(
    (id: string) => {
      pollTimer.current = window.setTimeout(async () => {
        if (!mounted.current) return;
        try {
          const res = await billingApi.getMpesaStatus(id);
          if (!mounted.current) return;
          if (res.status !== 'PENDING') {
            finish(res);
            return;
          }
        } catch {
          // Transient network hiccup: keep polling until the timeout
        }
        if (Date.now() - startedAt.current > POLL_TIMEOUT_MS) {
          setStage('slow');
          setMessage("We haven't heard back from M-Pesa yet. It will keep being checked in the background.");
          return;
        }
        poll(id);
      }, POLL_INTERVAL_MS);
    },
    [finish]
  );

  const sendPrompt = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValidKenyanMobile(phone)) {
      setMessage('Enter a Safaricom number like 0712 345 678.');
      return;
    }
    setIsSending(true);
    setMessage('');
    try {
      const res = await billingApi.sendMpesaPrompt({ purpose, planId, phone, memberProfileId, subscriptionId });
      if (res.status !== 'PENDING' || !res.id) {
        finish(res);
        return;
      }
      setMaskedPhone(res.phone);
      setStage('waiting');
      startedAt.current = Date.now();
      poll(res.id);
    } catch (err) {
      setMessage(parseApiError(err, 'Could not send the M-Pesa prompt.').message);
    } finally {
      setIsSending(false);
    }
  };

  const reset = () => {
    if (pollTimer.current) window.clearTimeout(pollTimer.current);
    setStage('form');
    setMessage('');
  };

  if (stage === 'waiting' || stage === 'slow') {
    return (
      <div className="text-center py-4 space-y-4" role="status" aria-live="polite">
        <div className="w-16 h-16 mx-auto rounded-2xl bg-emerald-500/10 border border-emerald-500/30 flex items-center justify-center">
          <Smartphone className="w-8 h-8 text-emerald-400 animate-pulse" aria-hidden />
        </div>
        <div>
          <p className="text-base font-semibold text-white">
            {payerLabel === 'you' ? 'Check your phone' : 'Ask the member to check their phone'}
          </p>
          <p className="text-sm text-slate-400 mt-1">
            An M-Pesa prompt for <strong className="text-white">{formatCurrency(amount)}</strong> was sent to{' '}
            <span className="font-mono text-slate-200">{maskedPhone}</span>. Enter the M-Pesa PIN to pay.
          </p>
        </div>
        {stage === 'waiting' ? (
          <Spinner className="w-5 h-5 text-emerald-400" label="Waiting for confirmation…" />
        ) : (
          <p className="text-xs text-amber-300">{message}</p>
        )}
        <div className="flex gap-3 pt-2">
          <button
            type="button"
            onClick={onCancel ?? reset}
            className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
          >
            Close
          </button>
          {stage === 'slow' && (
            <button
              type="button"
              onClick={reset}
              className="flex-1 py-2.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-white text-sm font-semibold focus-ring"
            >
              Send a new prompt
            </button>
          )}
        </div>
      </div>
    );
  }

  if (stage === 'success') {
    return (
      <div className="text-center py-4 space-y-3" role="status">
        <CheckCircle2 className="w-14 h-14 text-emerald-400 mx-auto" aria-hidden />
        <p className="text-base font-semibold text-white">Payment received</p>
        <p className="text-sm text-slate-400">{message}</p>
      </div>
    );
  }

  return (
    <form onSubmit={sendPrompt} className="space-y-4">
      {stage === 'failed' && (
        <div role="alert" className="flex items-start gap-2 p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-300 text-sm">
          <XCircle className="w-4 h-4 mt-0.5 flex-shrink-0" aria-hidden />
          <span>{message}</span>
        </div>
      )}
      <div>
        <label htmlFor="mpesa-phone" className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
          M-Pesa phone number
        </label>
        <input
          id="mpesa-phone"
          data-autofocus
          type="tel"
          inputMode="tel"
          autoComplete="tel"
          value={phone}
          onChange={(e) => {
            setPhone(e.target.value);
            if (stage === 'form') setMessage('');
          }}
          placeholder="0712 345 678"
          className="w-full px-3 py-2.5 bg-slate-900 border border-slate-700 rounded-xl text-white text-base font-mono placeholder-slate-500 focus:outline-none focus:border-emerald-500"
        />
        {stage === 'form' && message && (
          <p role="alert" className="text-xs text-rose-400 mt-1.5">
            {message}
          </p>
        )}
      </div>
      <div className="flex items-center justify-between p-3 rounded-xl bg-slate-900/70 border border-slate-800 text-sm">
        <span className="text-slate-400">Amount</span>
        <span className="font-bold text-white tabular-nums">{formatCurrency(amount)}</span>
      </div>
      <div className="flex flex-col-reverse sm:flex-row gap-3">
        {onCancel && (
          <button
            type="button"
            onClick={onCancel}
            disabled={isSending}
            className="flex-1 py-2.5 rounded-xl border border-slate-700 text-slate-300 hover:text-white hover:bg-slate-800 text-sm font-semibold focus-ring"
          >
            Cancel
          </button>
        )}
        <button
          type="submit"
          disabled={isSending}
          className="flex-1 flex items-center justify-center gap-2 py-2.5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white text-sm font-semibold shadow-lg shadow-emerald-600/20 disabled:opacity-60 focus-ring"
        >
          {isSending ? <Spinner className="w-4 h-4" /> : stage === 'failed' ? <RotateCcw className="w-4 h-4" aria-hidden /> : <Smartphone className="w-4 h-4" aria-hidden />}
          {stage === 'failed' ? 'Try again' : 'Send M-Pesa prompt'}
        </button>
      </div>
    </form>
  );
};
