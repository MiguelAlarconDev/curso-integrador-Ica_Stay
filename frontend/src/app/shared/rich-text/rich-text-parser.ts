/**
 * FIX-08: safe Markdown subset for hotel and room descriptions.
 * Supported: **bold**, *italic* / _italic_, "- " or "* " bullet lists, "1. " numbered lists,
 * paragraphs (blank line) and line breaks. Everything else, HTML included, stays literal text:
 * the result is plain data rendered through Angular interpolation, never as HTML.
 */
export interface RichSegment { text: string; bold: boolean; italic: boolean; href?: string; }
export type RichLine = RichSegment[];
export type RichBlock =
  | { type: 'p'; lines: RichLine[] }
  | { type: 'ul'; items: RichLine[] }
  | { type: 'ol'; start: number; items: RichLine[] }
  | { type: 'heading'; level: number; content: RichLine }
  | { type: 'table'; headers: RichLine[]; rows: RichLine[][] };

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

export function safeLink(value: string): string | undefined {
  if (!/^https?:\/\//i.test(value) || /[\s\u0000-\u001f\u007f\\]/u.test(value)) return undefined;
  try {
    const url = new URL(value);
    return url.username || url.password ? undefined : url.href;
  } catch { return undefined; }
}

/** Links are data, never HTML. Unsupported/dangerous links remain literal text. */
export function parseChatInline(text: string): RichLine {
  const result: RichLine = []; let last = 0;
  for (const match of text.matchAll(/(?<!!)\[([^\]\n]{1,300})\]\(([^\s)]{1,2000})\)/g)) {
    result.push(...parseInline(text.slice(last, match.index)));
    const href = safeLink(match[2]);
    result.push(...(href ? parseInline(match[1]).map(segment => ({ ...segment, href })) : parseInline(match[0])));
    last = match.index! + match[0].length;
  }
  result.push(...parseInline(text.slice(last)));
  return result;
}

export function parseRichText(source: string | null | undefined, extended = false): RichBlock[] {
  const blocks: RichBlock[] = [];
  let current: RichBlock | null = null;
  const lines = (source ?? '').replace(/\r\n?/g, '\n').split('\n');
  const inline = extended ? parseChatInline : parseInline;
  // GFM-style cells: optional outer pipes, «\|» is a literal pipe.
  const cells = (line: string) => line.trim().replace(/^\|/, '').replace(/(?<!\\)\|$/, '').split(/(?<!\\)\|/)
    .map(cell => cell.trim().replace(/\\\|/g, '|'));
  for (let index = 0; index < lines.length; index++) {
    const raw = lines[index];
    const line = raw.trimEnd();
    const heading = extended ? /^(#{1,6})\s+(.+)$/.exec(line) : null;
    if (heading) { blocks.push({ type: 'heading', level: heading[1].length, content: inline(heading[2]) }); current = null; continue; }
    if (extended && line.includes('|') && index + 1 < lines.length) {
      const headers = cells(line), separators = cells(lines[index + 1]);
      if (headers.length <= 12 && headers.length === separators.length && separators.every(cell => /^:?-+:?$/.test(cell))) {
        const rows: RichLine[][] = []; index++;
        while (index + 1 < lines.length && lines[index + 1].includes('|') && rows.length < 100) {
          // Short rows are padded and extra cells dropped (GFM), instead of leaking raw «|» lines as text.
          const row = cells(lines[index + 1]).slice(0, headers.length);
          while (row.length < headers.length) row.push('');
          rows.push(row.map(cell => inline(cell))); index++;
        }
        blocks.push({ type: 'table', headers: headers.map(cell => inline(cell)), rows }); current = null; continue;
      }
    }
    const bullet = BULLET.exec(line), numbered = bullet ? null : NUMBERED.exec(line);
    if (!line.trim()) { current = null; continue; }
    // Chat answers: thematic breaks («---», «***») and empty bullets («-») separate blocks; never a stray dash.
    if (extended && /^\s*(?:-(?:\s*-){2,}|\*(?:\s*\*){2,}|_(?:\s*_){2,}|[-*•–—])\s*$/.test(line)) { current = null; continue; }
    if (bullet) {
      if (current?.type !== 'ul') blocks.push(current = { type: 'ul', items: [] });
      current.items.push(inline(bullet[1]));
    } else if (numbered) {
      if (current?.type !== 'ol') blocks.push(current = { type: 'ol', start: Number(numbered[1]), items: [] });
      current.items.push(inline(numbered[2]));
    } else {
      if (current?.type !== 'p') blocks.push(current = { type: 'p', lines: [] });
      current.lines.push(inline(line.trim()));
    }
  }
  return blocks;
}

/** Plain-text version for short previews (cards): markers removed, whitespace collapsed. */
export function richTextToPlain(source: string | null | undefined): string {
  return parseRichText(source).flatMap(block => block.type === 'p' ? block.lines
    : block.type === 'heading' ? [block.content] : block.type === 'table' ? [...block.headers, ...block.rows.flat()] : block.items)
    .map(line => line.map(segment => segment.text).join('')).join(' ').replace(/\s+/g, ' ').trim();
}
