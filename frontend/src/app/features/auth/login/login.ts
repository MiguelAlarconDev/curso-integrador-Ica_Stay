import { LucideArrowLeft, LucideArrowRight, LucideCircleCheck, LucideLockKeyhole, LucideMail, LucideMapPin } from '@lucide/angular';
import { DsButton } from '../../../shared/ui';
import { PasswordToggle } from '../../../shared/password-toggle/password-toggle';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';
import { SiteHeader } from '../../../shared/site-header/site-header';
import { bookingReturn } from '../../../core/auth/booking-return';

@Component({
  selector: 'app-login', imports: [ReactiveFormsModule, RouterLink, SiteHeader, PasswordToggle, DsButton, LucideMail, LucideLockKeyhole, LucideMapPin, LucideCircleCheck, LucideArrowRight, LucideArrowLeft],
  templateUrl: './login.html', styleUrls: ['./login.css', './auth-form.css'], changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Login {
  private readonly returnUrl = bookingReturn(inject(ActivatedRoute).snapshot.queryParamMap.get('returnUrl'));
  protected readonly registered = inject(ActivatedRoute).snapshot.queryParamMap.get('registered') === '1';
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly sending = signal(false);
  protected readonly error = signal('');
  protected readonly form = new FormGroup({
    email: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.email] }),
    password: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  protected submit(): void {
    if (this.sending()) return;
    this.form.controls.email.setValue(this.form.controls.email.value.trim());
    this.form.markAllAsTouched();
    this.error.set('');
    if (this.form.invalid) return;
    this.sending.set(true);
    this.auth.login(this.form.getRawValue()).pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.sending.set(false)),
    ).subscribe({
      next: () => {
        this.form.controls.password.reset();
        void this.router.navigateByUrl(this.auth.hasRole('HOTEL_ADMIN') ? '/admin/hotel'
          : this.auth.hasRole('SUPER_ADMIN') ? '/superadmin/dashboard'
          : this.auth.hasRole('USER') && this.returnUrl ? this.returnUrl : '/');
      },
      error: (error: unknown) => {
        this.form.controls.password.reset();
        this.error.set(error instanceof HttpErrorResponse && error.status === 401
          ? 'El correo o la contraseña no son correctos.'
          : error instanceof HttpErrorResponse && error.status === 0
            ? 'No pudimos conectar. Revisa tu conexión e inténtalo de nuevo.'
            : 'No pudimos iniciar sesión. Inténtalo de nuevo más tarde.');
      },
    });
  }
}
