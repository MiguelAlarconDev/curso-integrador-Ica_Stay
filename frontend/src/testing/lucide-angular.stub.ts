/**
 * Test-only stand-in for @lucide/angular (mapped in tsconfig.spec.json).
 * @lucide/angular 1.87 ships every icon in one ~12 MB ESM file; evaluating it in each jsdom spec
 * made the first test of every file time out. Production builds use the real package (tree-shaken).
 * Keep selectors and inputs in sync with the icons imported by the app (missing ones fail to compile).
 */
import { ChangeDetectionStrategy, Component, Directive, input } from '@angular/core';

@Directive()
abstract class IconStub { readonly size = input<string | number>(24); readonly title = input<string | null>(null); }

@Component({ selector: 'svg[lucideLoaderCircle]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'LoaderCircle' } })
export class LucideLoaderCircle extends IconStub {}

@Component({ selector: 'svg[lucideInbox]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Inbox' } })
export class LucideInbox extends IconStub {}

@Component({ selector: 'svg[lucideCircleExclamationPoint]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'CircleExclamationPoint' } })
export class LucideCircleExclamationPoint extends IconStub {}

@Component({ selector: 'svg[lucideSearch]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Search' } })
export class LucideSearch extends IconStub {}

@Component({ selector: 'svg[lucideRefreshCw]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'RefreshCw' } })
export class LucideRefreshCw extends IconStub {}

@Component({ selector: 'svg[lucideChevronLeft]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'ChevronLeft' } })
export class LucideChevronLeft extends IconStub {}

@Component({ selector: 'svg[lucideChevronRight]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'ChevronRight' } })
export class LucideChevronRight extends IconStub {}

@Component({ selector: 'svg[lucideMenu]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Menu' } })
export class LucideMenu extends IconStub {}

@Component({ selector: 'svg[lucideMessageSquarePlus]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'MessageSquarePlus' } })
export class LucideMessageSquarePlus extends IconStub {}

@Component({ selector: 'svg[lucideX]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'X' } })
export class LucideX extends IconStub {}

@Component({ selector: 'svg[lucideLogIn]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'LogIn' } })
export class LucideLogIn extends IconStub {}

@Component({ selector: 'svg[lucideLogOut]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'LogOut' } })
export class LucideLogOut extends IconStub {}

@Component({ selector: 'svg[lucideUserRound]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'UserRound' } })
export class LucideUserRound extends IconStub {}

@Component({ selector: 'svg[lucideMapPin]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'MapPin' } })
export class LucideMapPin extends IconStub {}

@Component({ selector: 'svg[lucideArrowRight]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'ArrowRight' } })
export class LucideArrowRight extends IconStub {}

@Component({ selector: 'svg[lucideArrowLeft]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'ArrowLeft' } })
export class LucideArrowLeft extends IconStub {}

@Component({ selector: 'svg[lucideCalendarDays]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'CalendarDays' } })
export class LucideCalendarDays extends IconStub {}

@Component({ selector: 'svg[lucideUsers]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Users' } })
export class LucideUsers extends IconStub {}

@Component({ selector: 'svg[lucideCamera]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Camera' } })
export class LucideCamera extends IconStub {}

@Component({ selector: 'svg[lucideShieldCheck]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'ShieldCheck' } })
export class LucideShieldCheck extends IconStub {}

@Component({ selector: 'svg[lucideCheck]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Check' } })
export class LucideCheck extends IconStub {}

@Component({ selector: 'svg[lucideCompass]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Compass' } })
export class LucideCompass extends IconStub {}

@Component({ selector: 'svg[lucideHotel]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Hotel' } })
export class LucideHotel extends IconStub {}

@Component({ selector: 'svg[lucideClock]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Clock' } })
export class LucideClock extends IconStub {}

@Component({ selector: 'svg[lucideBedDouble]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'BedDouble' } })
export class LucideBedDouble extends IconStub {}

@Component({ selector: 'svg[lucideMail]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Mail' } })
export class LucideMail extends IconStub {}

@Component({ selector: 'svg[lucideLockKeyhole]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'LockKeyhole' } })
export class LucideLockKeyhole extends IconStub {}

@Component({ selector: 'svg[lucideCreditCard]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'CreditCard' } })
export class LucideCreditCard extends IconStub {}

@Component({ selector: 'svg[lucideTimer]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Timer' } })
export class LucideTimer extends IconStub {}

@Component({ selector: 'svg[lucideCircleCheck]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'CircleCheck' } })
export class LucideCircleCheck extends IconStub {}

@Component({ selector: 'svg[lucideCircleX]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'CircleX' } })
export class LucideCircleX extends IconStub {}

@Component({ selector: 'svg[lucideReceipt]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Receipt' } })
export class LucideReceipt extends IconStub {}

@Component({ selector: 'svg[lucideUserPlus]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'UserPlus' } })
export class LucideUserPlus extends IconStub {}

@Component({ selector: 'svg[lucideLayoutDashboard]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'LayoutDashboard' } })
export class LucideLayoutDashboard extends IconStub {}

@Component({ selector: 'svg[lucideStore]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Store' } })
export class LucideStore extends IconStub {}

@Component({ selector: 'svg[lucideHouse]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'House' } })
export class LucideHouse extends IconStub {}

@Component({ selector: 'svg[lucideSearchX]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'SearchX' } })
export class LucideSearchX extends IconStub {}

@Component({ selector: 'svg[lucideInfo]', template: '', changeDetection: ChangeDetectionStrategy.OnPush, host: { 'data-icon-stub': 'Info' } })
export class LucideInfo extends IconStub {}
