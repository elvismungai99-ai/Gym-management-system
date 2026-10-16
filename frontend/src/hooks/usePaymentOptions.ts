import { useEffect, useState } from 'react';
import { billingApi } from '../api/client';
import { PaymentOptions } from '../types';

let cached: PaymentOptions | null = null;
let inflight: Promise<PaymentOptions> | null = null;

/** Which payment methods the server accepts (M-Pesa appears once Daraja is configured). */
export const usePaymentOptions = (): PaymentOptions | null => {
  const [options, setOptions] = useState<PaymentOptions | null>(cached);

  useEffect(() => {
    if (cached) return;
    inflight ??= billingApi.getPaymentOptions().finally(() => {
      inflight = null;
    });
    inflight
      .then((opts) => {
        cached = opts;
        setOptions(opts);
      })
      .catch(() => setOptions({ cash: true, mpesa: false, currency: 'KES' }));
  }, []);

  return options;
};
