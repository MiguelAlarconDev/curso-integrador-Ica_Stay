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
        @case ('heading') {
          @switch (block.level) {
            @case (1) { <h1><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h1> }
            @case (2) { <h2><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h2> }
            @case (3) { <h3><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h3> }
            @case (4) { <h4><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h4> }
            @case (5) { <h5><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h5> }
            @default { <h6><ng-container *ngTemplateOutlet="inline; context: { $implicit: block.content }" /></h6> }
          }
        }
        @case ('table') { <div class="table-scroll" tabindex="0" role="region" aria-label="Tabla de la respuesta"><table><thead><tr>@for (cell of block.headers; track $index) {<th scope="col"><ng-container *ngTemplateOutlet="inline; context: { $implicit: cell }" /></th>}</tr></thead>
          <tbody>@for (row of block.rows; track $index) {<tr>@for (cell of row; track $index) {<td><ng-container *ngTemplateOutlet="inline; context: { $implicit: cell }" /></td>}</tr>}</tbody></table></div> }
      }
    } @empty { @if (empty()) { <p class="rich-empty">{{ empty() }}</p> } }
    <ng-template #inline let-segments>@for (s of segments; track $index) {@if (s.href) {<a [href]="s.href" target="_blank" rel="noopener noreferrer"><ng-container *ngTemplateOutlet="styled; context: { $implicit: s }" /></a>} @else {<ng-container *ngTemplateOutlet="styled; context: { $implicit: s }" />}}</ng-template>
    <ng-template #styled let-s>@if (s.bold && s.italic) {<strong><em>{{ s.text }}</em></strong>} @else if (s.bold) {<strong>{{ s.text }}</strong>} @else if (s.italic) {<em>{{ s.text }}</em>} @else {{{ s.text }}}</ng-template>
  `,
  styles: `
    :host { display: block; overflow-wrap: anywhere; }
    p, ul, ol, li { white-space: normal; }
    p { margin: 0 0 .6em; }
    ul, ol { margin: 0 0 .6em; padding-left: 1.4em; }
    li + li { margin-top: .2em; }
    :host > :last-child { margin-bottom: 0; }
    strong { font-weight: 700; }
    h1, h2, h3, h4, h5, h6 { font-size: 1.05em; margin: .6em 0 .3em; }
    a { color: var(--ds-color-primary); text-decoration: underline; }
    .table-scroll { max-width: 100%; overflow-x: auto; margin: .6em 0; }
    table { border-collapse: collapse; font-size: inherit; }
    th, td { border: 1px solid var(--ds-color-border-strong); padding: .35em .6em; text-align: left; }
  `,
})
export class RichText {
  readonly text = input<string | null | undefined>('');
  /** Text shown when the description is empty (e.g. "Sin descripción disponible."). */
  readonly empty = input('');
  readonly extended = input(false);
  protected readonly blocks = computed(() => parseRichText(this.text(), this.extended()));
}

/** `{{ description | richTextPlain }}` for one-line previews in cards. */
@Pipe({ name: 'richTextPlain' })
export class RichTextPlainPipe implements PipeTransform {
  transform(value: string | null | undefined): string { return richTextToPlain(value); }
}
