/**
 * FIX-08: safe Markdown subset for hotel and room descriptions.
 * Supported: **bold**, *italic* / _italic_, "- " or "* " bullet lists, "1. " numbered lists,
 * paragraphs (blank line) and line breaks. Everything else, HTML included, stays literal text:
 * the result is plain data rendered through Angular interpolation, never as HTML.
 */
export interface RichSegment { text: string; bold: boolean; italic: boolean; }
export type RichLine = RichSegment[];
export type RichBlock =
  | { type: 'p'; lines: RichLine[] }
  | { type: 'ul'; items: RichLine[] }
  | { type: 'ol'; start: number; items: RichLine[] };

const BULLET = /^\s*[-*]\s+(.*)$/;
const NUMBERED = /^\s*(\d{1,6})[.)]\s+(.*)$/;
const INLINE = /\*\*(?=\S)(.+?)(?<=\S)\*\*|\*(?=[^\s*])(.+?)(?<=[^\s*])\*|(?<![\p{L}\p{N}_])_(?=\S)(.+?)(?<=\S)_(?![\p{L}\p{N}_])/gu;

export function parseInline(text: string, bold = false, italic = false): RichLine {
  const segments: RichLine = [];
  let last = 0;
  for (const match of text.matchAll(INLINE)) {
    if (match.index! > last) segments.push({ text: text.slice(last, match.index), bold, italic });
    if (match[1] !== undefined) segments.push(...parseInline(match[1], true, italic));
    else segments.push(...parseInline(match[2] ?? match[3], bold, true));
    last = match.index! + match[0].length;
  }
  if (last < text.length) segments.push({ text: text.slice(last), bold, italic });
  return segments;
}

export function parseRichText(source: string | null | undefined): RichBlock[] {
  const blocks: RichBlock[] = [];
  let current: RichBlock | null = null;
  for (const raw of (source ?? '').replace(/\r\n?/g, '\n').split('\n')) {
    const line = raw.trimEnd();
    const bullet = BULLET.exec(line), numbered = bullet ? null : NUMBERED.exec(line);
    if (!line.trim()) { current = null; continue; }
    if (bullet) {
      if (current?.type !== 'ul') blocks.push(current = { type: 'ul', items: [] });
      current.items.push(parseInline(bullet[1]));
    } else if (numbered) {
      if (current?.type !== 'ol') blocks.push(current = { type: 'ol', start: Number(numbered[1]), items: [] });
      current.items.push(parseInline(numbered[2]));
    } else {
      if (current?.type !== 'p') blocks.push(current = { type: 'p', lines: [] });
      current.lines.push(parseInline(line.trim()));
    }
  }
  return blocks;
}

/** Plain-text version for short previews (cards): markers removed, whitespace collapsed. */
export function richTextToPlain(source: string | null | undefined): string {
  return parseRichText(source).flatMap(block => block.type === 'p' ? block.lines : block.items)
    .map(line => line.map(segment => segment.text).join('')).join(' ').replace(/\s+/g, ' ').trim();
}
