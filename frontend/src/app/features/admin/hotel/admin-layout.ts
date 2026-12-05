import { ChangeDetectionStrategy, Component, computed, effect, inject } from '@angular/core';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter } from 'rxjs';
import { LucideBedDouble, LucideCalendarDays, LucideHouse, LucideLayoutDashboard, LucideLogOut, LucideStore } from '@lucide/angular';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-admin-layout',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, LucideLayoutDashboard, LucideStore, LucideBedDouble, LucideCalendarDays, LucideHouse, LucideLogOut],
  templateUrl: './admin-layout.html', styleUrl: './admin-layout.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminLayout {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly navigation = toSignal(this.router.events.pipe(filter(event => event instanceof NavigationEnd)));
  protected readonly section = computed(() => {
    this.navigation();
    return this.route.firstChild?.snapshot.data['section'] ?? 'Resumen';
  });
  protected readonly links = [
    { path: '/admin/hotel', label: 'Resumen', icon: 'overview' },
    { path: '/admin/hotel/profile', label: 'Mi hotel', icon: 'hotel' },
    { path: '/admin/hotel/rooms', label: 'Habitaciones', icon: 'rooms' },
    { path: '/admin/hotel/reservations', label: 'Reservas', icon: 'reservations' },
  ];
  protected readonly initial = computed(() => (this.auth.email() ?? '?').charAt(0).toUpperCase());

  constructor() {
    // The existing session signal also changes on expiry or an authenticated 401.
    effect(() => {
      if (!this.auth.session()) void this.router.navigateByUrl('/login');
    });
  }

  protected logout(): void { this.auth.logout(); }
}
