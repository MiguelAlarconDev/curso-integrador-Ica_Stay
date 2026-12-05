import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { AbstractControl } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RichText } from './rich-text';

type Action = 'bold' | 'italic' | 'ul' | 'ol';

/**
 * Formatting buttons (bold, italic, lists) and a live preview for a description textarea.
 * It only edits the control's plain text with Markdown markers; Ctrl/Cmd+B and Ctrl/Cmd+I also work.
 */
@Component({
  selector: 'app-rich-text-toolbar',
  imports: [RichText],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="toolbar" role="toolbar" [attr.aria-label]="'Formato de ' + label()" [attr.aria-controls]="target().id || null">
      <button type="button" class="fmt-bold" title="Negrita (Ctrl+B)" aria-label="Negrita" [disabled]="disabled()" (click)="apply('bold')"><strong>B</strong></button>
      <button type="button" class="fmt-italic" title="Cursiva (Ctrl+I)" aria-label="Cursiva" [disabled]="disabled()" (click)="apply('italic')"><em>I</em></button>
      <button type="button" class="fmt-ul" title="Lista con viñetas" aria-label="Lista con viñetas" [disabled]="disabled()" (click)="apply('ul')">• Lista</button>
      <button type="button" class="fmt-ol" title="Lista numerada" aria-label="Lista numerada" [disabled]="disabled()" (click)="apply('ol')">1. Lista</button>
      <button type="button" class="fmt-preview" [attr.aria-pressed]="preview()" [attr.aria-controls]="previewId()" (click)="preview.set(!preview())">
        {{ preview() ? 'Ocultar vista previa' : 'Vista previa' }}</button>
    </div>
    <p class="hint">Formato: **negrita**, *cursiva*, líneas con «- » o «1. » para listas y una línea en blanco entre párrafos. El HTML se muestra como texto.</p>
    @if (preview()) {
      <section class="preview" [id]="previewId()" aria-live="polite" [attr.aria-label]="'Vista previa de ' + label()">
        <app-rich-text [text]="value()" empty="La descripción está vacía." />
      </section>
    }
  `,
  styles: `
    :host { display: block; margin-top: 6px; }
    .toolbar { display: flex; flex-wrap: wrap; gap: 6px; }
    button { min-height: 36px; padding: 4px 12px; border: 1px solid var(--ica-line, #ddd5c8); border-radius: var(--radius-md, 8px);
      background: var(--ica-white, #fff); color: var(--ica-green, #103F35); font: inherit; font-size: .85rem; cursor: pointer; }
    button:hover:not(:disabled) { background: var(--ica-cream, #FAF7F2); }
    button[aria-pressed="true"] { background: var(--ica-green, #103F35); color: var(--ica-cream, #FAF7F2); }
    button:focus-visible { outline: 3px solid var(--ica-gold, #B88950); outline-offset: 2px; }
    button:disabled { opacity: .6; cursor: not-allowed; }
    .hint { margin: 6px 0 0; font-size: .78rem; color: var(--ica-muted, #756f67); }
    .preview { margin-top: 8px; padding: 12px 14px; border: 1px dashed var(--ica-gold, #B88950); border-radius: var(--radius-md, 8px); background: var(--ica-white, #fff); }
  `,
})
export class RichTextToolbar implements OnInit {
  readonly target = input.required<HTMLTextAreaElement>();
  readonly control = input.required<AbstractControl<string | null>>();
  readonly label = input('la descripción');
  private readonly destroyRef = inject(DestroyRef);
  protected readonly preview = signal(false);
  protected readonly value = signal('');
  protected readonly disabled = signal(false);
  protected readonly previewId = signal(`rich-preview-${Math.random().toString(36).slice(2, 10)}`);

  ngOnInit(): void {
    const control = this.control();
    const sync = () => { this.value.set(control.value ?? ''); this.disabled.set(control.disabled); };
    sync();
    control.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(sync);
    control.statusChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(sync);
    const field = this.target();
    const shortcut = (event: KeyboardEvent) => {
      if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return;
      const key = event.key.toLowerCase();
      if (key === 'b' || key === 'i') { event.preventDefault(); this.apply(key === 'b' ? 'bold' : 'italic'); }
    };
    field.addEventListener('keydown', shortcut);
    this.destroyRef.onDestroy(() => field.removeEventListener('keydown', shortcut));
  }

  protected apply(action: Action): void {
    const field = this.target(), control = this.control();
    if (control.disabled || field.readOnly) return;
    const text = control.value ?? '';
    const start = field.selectionStart ?? text.length, end = field.selectionEnd ?? text.length;
    let next: string, selStart: number, selEnd: number;
    if (action === 'bold' || action === 'italic') {
      const marker = action === 'bold' ? '**' : '*';
      const selected = text.slice(start, end) || (action === 'bold' ? 'texto en negrita' : 'texto en cursiva');
      next = text.slice(0, start) + marker + selected + marker + text.slice(end);
      selStart = start + marker.length; selEnd = selStart + selected.length;
    } else {
      const lineStart = text.lastIndexOf('\n', start - 1) + 1;
      const lineEnd = text.indexOf('\n', end) === -1 ? text.length : text.indexOf('\n', end);
      const lines = text.slice(lineStart, lineEnd).split('\n');
      const block = lines.map((line, index) => (action === 'ul' ? '- ' : `${index + 1}. `)
        + (line.replace(/^\s*(?:[-*]|\d{1,6}[.)])\s+/, '') || 'elemento')).join('\n');
      next = text.slice(0, lineStart) + block + text.slice(lineEnd);
      selStart = lineStart; selEnd = lineStart + block.length;
    }
    control.setValue(next); control.markAsDirty();
    field.focus(); field.setSelectionRange(selStart, selEnd);
  }
}
