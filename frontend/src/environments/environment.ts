// Development environment (ng serve, ng test, --configuration development).
export const environment = {
  production: false,
  apiBaseUrl: 'http://localhost:8080',
  aiApiBaseUrl: null as string | null, // Inherit the local API base.
};
