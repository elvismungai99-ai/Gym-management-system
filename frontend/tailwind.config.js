/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        gym: {
          50: '#f8fafc',
          100: '#f1f5f9',
          500: '#3b82f6',
          600: '#2563eb',
          700: '#1d4ed8',
          800: '#1e293b',
          900: '#0f172a',
          accent: '#10b981', // energetic green for active status
          warning: '#f59e0b', // amber for expiring
          danger: '#ef4444' // red for expired
        }
      }
    },
  },
  plugins: [],
}
