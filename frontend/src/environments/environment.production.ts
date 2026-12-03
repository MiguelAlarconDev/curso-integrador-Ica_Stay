// Production environment. Replaces environment.ts via fileReplacements
// when building with --configuration production.
export const environment = {
  production: true,
  apiBaseUrl: 'https://icastay-backend.onrender.com',
  aiApiBaseUrl: '', // Same-origin Vercel proxy; never a third-party cookie request.
};
