import { ChangeDetectionStrategy, Component, Pipe, PipeTransform, computed, input } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { parseRichText, richTextToPlain } from './rich-text-parser';

/** Renders a description written in the safe Markdown subset (see rich-text-parser) without innerHTML. */
@Component({
  selector: 'app-rich-text',
  imports: [NgTemplateOutlet],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (block of blocks(); track $index) {
      @switch (block.type) {
        @case ('p') { <p>@for (line of block.lines; track $index; let last = $last) {<ng-container *ngTemplateOutlet="inline; context: { $implicit: line }" />@if (!last) {<br>}}</p> }
        @case ('ul') { <ul>@for (item of block.items; track $index) {<li><ng-container *ngTemplateOutlet="inline; context: { $implicit: item }" /></li>}</ul> }
        @case ('ol') { <ol [attr.start]="block.start === 1 ? null : block.start">@for (item of block.items; track $index) {<li><ng-container *ngTemplateOutlet="inline; context: { $implicit: item }" /></li>}</ol> }
      }
    } @empty { @if (empty()) { <p class="rich-empty">{{ empty() }}</p> } }
    <ng-template #inline let-segments>@for (s of segments; track $index) {@if (s.bold && s.italic) {<strong><em>{{ s.text }}</em></strong>} @else if (s.bold) {<strong>{{ s.text }}</strong>} @else if (s.italic) {<em>{{ s.text }}</em>} @else {{{ s.text }}}}</ng-template>
  `,
  styles: `
    :host { display: block; overflow-wrap: anywhere; }
    p, ul, ol, li { white-space: normal; }
    p { margin: 0 0 .6em; }
    ul, ol { margin: 0 0 .6em; padding-left: 1.4em; }
    li + li { margin-top: .2em; }
    :host > :last-child { margin-bottom: 0; }
    strong { font-weight: 700; }
  `,
})
export class RichText {
  readonly text = input<string | null | undefined>('');
  /** Text shown when the description is empty (e.g. "Sin descripción disponible."). */
  readonly empty = input('');
  protected readonly blocks = computed(() => parseRichText(this.text()));
}

/** `{{ description | richTextPlain }}` for one-line previews in cards. */
@Pipe({ name: 'richTextPlain' })
export class RichTextPlainPipe implements PipeTransform {
  transform(value: string | null | undefined): string { return richTextToPlain(value); }
}
