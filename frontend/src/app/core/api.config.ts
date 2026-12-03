import { inject, InjectionToken } from '@angular/core';
import { environment } from '../../environments/environment';

// Resolved per build configuration via fileReplacements in angular.json.
export const API_BASE_URL = new InjectionToken<string>('API_BASE_URL', {
  providedIn: 'root',
  factory: () => environment.apiBaseUrl,
});

// Empty string is intentional in production; null inherits the development API.
export const AI_API_BASE_URL = new InjectionToken<string>('AI_API_BASE_URL', {
  providedIn: 'root',
  factory: () => environment.aiApiBaseUrl ?? inject(API_BASE_URL),
});
