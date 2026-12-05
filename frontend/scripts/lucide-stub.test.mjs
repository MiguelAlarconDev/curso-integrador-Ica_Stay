// Guards the Lucide test stub (src/testing/lucide-angular.stub.ts) against hiding integration errors.
// Unit tests map @lucide/angular to the stub, so a misspelled or removed icon would still compile there.
// This check compares, by name, the icons the app imports, the stub and the real package. Run: npm run test:lucide
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { createRequire } from 'node:module';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const real = readFileSync(createRequire(import.meta.url).resolve('@lucide/angular'), 'utf8');
const stub = readFileSync(join(root, 'src/testing/lucide-angular.stub.ts'), 'utf8');

function sources(dir) {
  return readdirSync(dir).flatMap(name => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) return sources(path);
    return name.endsWith('.ts') && !name.endsWith('.spec.ts') ? [path] : [];
  });
}

const used = new Set(sources(join(root, 'src/app')).flatMap(path => {
  const imports = readFileSync(path, 'utf8').matchAll(/import\s*\{([^}]*)\}\s*from\s*'@lucide\/angular'/g);
  return [...imports].flatMap(match => match[1].split(',').map(name => name.trim()).filter(Boolean));
}));
const stubbed = new Set([...stub.matchAll(/export class (Lucide\w+)/g)].map(match => match[1]));
// The package declares each icon as `var LucideX = class LucideX extends LucideIconBase`.
const exported = name => real.includes(`class ${name} extends`);

test('every icon imported by the app exists in the real @lucide/angular package', () => {
  assert.deepEqual([...used].filter(name => !exported(name)), []);
});

test('every icon imported by the app is stubbed with the matching selector', () => {
  const missing = [...used].filter(name => !stubbed.has(name)
    || !stub.includes(`selector: 'svg[lucide${name.slice('Lucide'.length)}]'`));
  assert.deepEqual(missing, []);
});

test('the stub does not declare icons that the real package lacks', () => {
  assert.deepEqual([...stubbed].filter(name => !exported(name)), []);
});
