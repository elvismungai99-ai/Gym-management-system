/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** ISO 4217 currency code used to display prices (default USD). */
  readonly VITE_CURRENCY?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
