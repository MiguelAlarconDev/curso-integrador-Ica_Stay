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
