import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { parseInline, parseRichText, richTextToPlain } from './rich-text-parser';
import { RichText, RichTextPlainPipe } from './rich-text';
import { RichTextToolbar } from './rich-text-toolbar';

describe('Rich text parser (FIX-08)', () => {
  it('parses bold, italic, nested emphasis and leaves unmatched or intra-word markers literal', () => {
    expect(parseInline('Vista **amplia** y *tranquila* con _piscina_')).toEqual([
      { text: 'Vista ', bold: false, italic: false }, { text: 'amplia', bold: true, italic: false },
      { text: ' y ', bold: false, italic: false }, { text: 'tranquila', bold: false, italic: true },
      { text: ' con ', bold: false, italic: false }, { text: 'piscina', bold: false, italic: true },
    ]);
    expect(parseInline('**muy _bonito_**')).toEqual([{ text: 'muy ', bold: true, italic: false }, { text: 'bonito', bold: true, italic: true }]);
    for (const literal of ['2 * 3 * 4', 'snake_case_name', '**sin cierre', '* ']) {
      expect(parseInline(literal).map(s => s.text).join('')).toBe(literal);
      expect(parseInline(literal).every(s => !s.bold && !s.italic)).toBe(true);
    }
  });

  it('builds paragraphs with line breaks, bullet and numbered lists', () => {
    const blocks = parseRichText('Hotel céntrico\r\ncon jardín\n\n- Wifi\n* Piscina\n\n3. Llegada\n4. Salida');
    expect(blocks.map(b => b.type)).toEqual(['p', 'ul', 'ol']);
    expect(blocks[0]).toMatchObject({ type: 'p', lines: [[{ text: 'Hotel céntrico' }], [{ text: 'con jardín' }]] });
    expect(blocks[1]).toMatchObject({ items: [[{ text: 'Wifi' }], [{ text: 'Piscina' }]] });
    expect(blocks[2]).toMatchObject({ start: 3, items: [[{ text: 'Llegada' }], [{ text: 'Salida' }]] });
  });

  it('keeps legacy plain descriptions and empty values compatible', () => {
    expect(parseRichText('Descripción antigua sin formato.')).toEqual([{ type: 'p', lines: [[{ text: 'Descripción antigua sin formato.', bold: false, italic: false }]] }]);
    expect(parseRichText(null)).toEqual([]); expect(parseRichText('  \n \n')).toEqual([]);
    expect(richTextToPlain('**Hotel**\n\n- Wifi\n- *Piscina*')).toBe('Hotel Wifi Piscina');
  });
});

@Component({
  imports: [RichText, RichTextPlainPipe],
  template: `<app-rich-text [text]="text()" empty="Sin descripción." /><span class="plain">{{ text() | richTextPlain }}</span>`,
})
class RenderHost { readonly text = signal<string | null>(''); }

describe('RichText rendering (FIX-08)', () => {
  it('renders formatting as elements and any HTML as inert text', () => {
    const fixture = TestBed.createComponent(RenderHost);
    fixture.componentInstance.text.set('**<img src=x onerror="alert(1)">** <script>alert(2)</script>\nlínea 2\n\n- <a href="javascript:alert(3)">x</a>\n1. *uno*');
    fixture.detectChanges();
    const host: HTMLElement = fixture.nativeElement.querySelector('app-rich-text');
    expect(host.querySelector('img, script, a, iframe')).toBeNull();
    expect(host.querySelector('strong')!.textContent).toBe('<img src=x onerror="alert(1)">');
    expect(host.querySelector('p')!.textContent).toContain('<script>alert(2)</script>');
    expect(host.querySelectorAll('p br').length).toBe(1);
    expect(host.querySelector('ul li')!.textContent).toBe('<a href="javascript:alert(3)">x</a>');
    expect(host.querySelector('ol li em')!.textContent).toBe('uno');
    expect(fixture.nativeElement.querySelector('.plain').textContent).not.toContain('**');
  });

  it('shows the fallback text for empty descriptions', () => {
    const fixture = TestBed.createComponent(RenderHost); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.rich-empty').textContent).toBe('Sin descripción.');
  });
});

@Component({
  imports: [RichTextToolbar, ReactiveFormsModule],
  template: `<textarea #field id="desc" [formControl]="control"></textarea><app-rich-text-toolbar [target]="field" [control]="control" />`,
})
class ToolbarHost { readonly control = new FormControl<string | null>('Hotel tranquilo\nWifi\nPiscina'); }

describe('RichTextToolbar (FIX-08)', () => {
  function setup() {
    const fixture = TestBed.createComponent(ToolbarHost); fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    const field = page.querySelector('textarea')!;
    const click = (selector: string) => { page.querySelector<HTMLButtonElement>(selector)!.click(); fixture.detectChanges(); };
    return { fixture, page, field, click, control: fixture.componentInstance.control };
  }

  it('wraps the selection in bold or italic markers and supports keyboard shortcuts', () => {
    const { field, click, control } = setup();
    field.setSelectionRange(6, 15); click('.fmt-bold');
    expect(control.value).toBe('Hotel **tranquilo**\nWifi\nPiscina');
    expect(field.value.slice(field.selectionStart, field.selectionEnd)).toBe('tranquilo');
    field.setSelectionRange(0, 5);
    const shortcut = new KeyboardEvent('keydown', { key: 'i', ctrlKey: true, cancelable: true });
    field.dispatchEvent(shortcut);
    expect(shortcut.defaultPrevented).toBe(true);
    expect(control.value!.startsWith('*Hotel* **tranquilo**')).toBe(true);
    expect(control.dirty).toBe(true);
  });

  it('turns selected lines into bullet or numbered lists without duplicating markers', () => {
    const { field, click, control } = setup();
    const start = control.value!.indexOf('Wifi');
    field.setSelectionRange(start, control.value!.length); click('.fmt-ul');
    expect(control.value).toBe('Hotel tranquilo\n- Wifi\n- Piscina');
    field.setSelectionRange(control.value!.indexOf('- Wifi'), control.value!.length); click('.fmt-ol');
    expect(control.value).toBe('Hotel tranquilo\n1. Wifi\n2. Piscina');
  });

  it('shows an accessible live preview that follows the text', () => {
    const { page, click, control, fixture } = setup();
    const toggle = page.querySelector<HTMLButtonElement>('.fmt-preview')!;
    expect(toggle.getAttribute('aria-pressed')).toBe('false'); expect(page.querySelector('.preview')).toBeNull();
    click('.fmt-preview');
    expect(toggle.getAttribute('aria-pressed')).toBe('true');
    control.setValue('**Nuevo** <b>texto</b>'); fixture.detectChanges();
    const preview = page.querySelector('.preview')!;
    expect(preview.querySelector('strong')!.textContent).toBe('Nuevo');
    expect(preview.querySelector('b')).toBeNull(); expect(preview.textContent).toContain('<b>texto</b>');
  });

  it('disables formatting while the control is disabled', () => {
    const { page, control, fixture } = setup();
    control.disable(); fixture.detectChanges();
    expect(page.querySelector<HTMLButtonElement>('.fmt-bold')!.disabled).toBe(true);
  });
});
