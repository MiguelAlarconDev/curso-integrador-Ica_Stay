import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal, viewChild } from '@angular/core';
import { LucideCalendarDays, LucideCompass, LucideHotel, LucideLogIn, LucideLogOut, LucideMenu, LucideUserRound, LucideX } from '@lucide/angular';
import { AuthService } from '../../core/services/auth.service';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-site-header',
  imports: [RouterLink, LucideMenu, LucideX, LucideHotel, LucideCompass, LucideCalendarDays, LucideUserRound, LucideLogIn, LucideLogOut],
  templateUrl: './site-header.html',
  styleUrls: ['./site-header.css', './site-header-public.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.home-header]': 'home()', '[class.public-header]': 'publicMode()', '[class.menu-open]': 'menuOpen()' },
})
export class SiteHeader {
  readonly home = input(false);
  /** Frontend 3.0 public look (catalog, detail). Home implies it; admin screens keep the default header. */
  readonly public = input(false);
  protected readonly publicMode = computed(() => this.home() || this.public());
  protected readonly auth = inject(AuthService);
  protected readonly menuOpen = signal(false);
  private readonly menuButton = viewChild<ElementRef<HTMLButtonElement>>('menuButton');

  protected onNavigationClick(event: MouseEvent): void {
    if (event.target instanceof Element && event.target.closest('a, button')) this.closeMenu();
  }

  protected closeMenu(): void {
    if (!this.menuOpen()) return;
    this.menuOpen.set(false);
    this.menuButton()?.nativeElement.focus();
  }
}
