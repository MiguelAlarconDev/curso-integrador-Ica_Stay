import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';

export const routes: Routes = [
  {
    // Frontend 3.0 (03.4): shared SUPER_ADMIN layout. URLs, titles, guards and role data of each page are unchanged.
    path: 'superadmin',
    canActivate: [authGuard],
    data: { roles: ['SUPER_ADMIN'] },
    loadComponent: () => import('./features/superadmin/superadmin-layout').then((m) => m.SuperadminLayout),
    children: [
      {
        path: 'users/:id',
        title: 'Detalle de usuario | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () =>
          import('./features/superadmin/user-detail').then((m) => m.SuperadminUserDetailPage),
      },
      {
        path: 'users',
        title: 'Usuarios | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () => import('./features/superadmin/users').then((m) => m.SuperadminUsers),
      },
      {
        path: 'hotels/new',
        title: 'Registrar hotel | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () => import('./features/superadmin/create-hotel').then((m) => m.CreateHotel),
      },
      {
        path: 'hotels/:id',
        title: 'Detalle del hotel | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () =>
          import('./features/superadmin/hotel-detail').then((m) => m.SuperadminHotelDetailPage),
      },
      {
        path: 'hotels',
        title: 'Hoteles de la plataforma | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () => import('./features/superadmin/hotels').then((m) => m.SuperadminHotels),
      },
      {
        path: 'dashboard',
        title: 'Dashboard | Ica Stay',
        canActivate: [authGuard],
        data: { roles: ['SUPER_ADMIN'] },
        loadComponent: () => import('./features/superadmin/dashboard').then((m) => m.Dashboard),
      },
    ],
  },
  {
    path: 'my-reservations',
    title: 'Mis reservas | Ica Stay',
    canActivate: [authGuard],
    data: { roles: ['USER'] },
    loadComponent: () =>
      import('./features/reservations/my-reservations').then((m) => m.MyReservations),
  },
  {
    path: 'my-reservations/:id',
    title: 'Mi reserva | Ica Stay',
    canActivate: [authGuard],
    data: { roles: ['USER'] },
    loadComponent: () =>
      import('./features/reservations/my-reservations').then((m) => m.MyReservations),
  },
  {
    path: 'hotels',
    title: 'Hoteles | Ica Stay',
    data: { aiChat: true },
    loadComponent: () => import('./features/hotels/catalog').then((m) => m.HotelCatalog),
  },
  {
    path: 'hotels/:id',
    title: 'Detalle del hotel | Ica Stay',
    data: { aiChat: true },
    loadComponent: () => import('./features/hotels/detail').then((m) => m.HotelDetail),
  },
  {
    path: 'admin/hotel',
    canActivate: [authGuard],
    canActivateChild: [authGuard],
    data: { roles: ['HOTEL_ADMIN'] },
    loadComponent: () => import('./features/admin/hotel/admin-layout').then((m) => m.AdminLayout),
    loadChildren: () => import('./features/admin/hotel/admin.routes').then((m) => m.adminRoutes),
  },
  {
    path: 'register',
    data: { aiChat: true },
    title: 'Crear cuenta | Ica Stay',
    loadComponent: () => import('./features/auth/register/register').then((m) => m.Register),
  },
  {
    path: 'login',
    data: { aiChat: true },
    title: 'Iniciar sesión | Ica Stay',
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: '',
    data: { aiChat: true },
    pathMatch: 'full',
    title: 'Ica Stay | Encuentra dónde quedarte en Ica',
    loadComponent: () => import('./features/home/home').then((m) => m.Home),
  },
  {
    path: '**',
    title: 'Página no encontrada | Ica Stay',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];
