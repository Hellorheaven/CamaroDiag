// Prepare an independent repository without network access or credentials.
// Usage: node knowledge/distribution/prepare-repository.mjs /path/to/NEW-directory
// The destination must not exist. No git push, key generation or release.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { resolve, join, relative, isAbsolute, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';

const arg = process.argv[2];
if (!arg || process.argv.length !== 3) {
    throw new Error('Usage: node knowledge/distribution/prepare-repository.mjs NEW-directory');
}
const here = fileURLToPath(new URL('.', import.meta.url));
const project = resolve(here, '../..');
const target = resolve(arg);
const inside = relative(project, target);
if (inside === '' || (!isAbsolute(inside) && inside !== '..' && !inside.startsWith('..' + sep))) {
    throw new Error('Choose a new directory outside the CamaroDiag checkout');
}
execFileSync(process.execPath, [join(project, 'knowledge/validate-seed.mjs')], {stdio:'inherit'});
const seed = readFileSync(join(project, 'knowledge/seed/automotive-reference-v1.json'));
const corpus = JSON.parse(seed.toString('utf8'));
const copied = new Map([
    ['seed/automotive-reference-v1.json', seed],
    ['validate-seed.mjs', readFileSync(join(project, 'knowledge/validate-seed.mjs'))],
    ['CONTRIBUTING.md', readFileSync(join(here, 'CONTRIBUTING.md'))],
    ['.github/pull_request_template.md', readFileSync(join(here, 'PULL_REQUEST_TEMPLATE.md'))],
    ['distribution/README.md', readFileSync(join(here, 'README.md'))],
    ['distribution/manifest-contract.json', readFileSync(join(here, 'manifest-contract.json'))],
    ['distribution/prepare-release.mjs', readFileSync(join(here, 'prepare-release.mjs'))],
    ['distribution/verify-release.mjs', readFileSync(join(here, 'verify-release.mjs'))],
    ['README.md', '# CamaroDiag-Knowledge\n\nIndependent FR/EN automotive knowledge corpus for CamaroDiag AI.\n\nSee [seed](seed/automotive-reference-v1.json), [contribution rules](CONTRIBUTING.md) and [distribution contract](distribution/README.md).\n\nInitial preparation only. No signed release or client integration is implied. Review sources, applicability and rights before public distribution. Never upload private vehicle observations or keys.\n\nValidate locally: `node validate-seed.mjs`.\n'],
    ['migration-receipt.json', JSON.stringify({
        schema:'camarodiag-knowledge-migration-receipt-v1',
        origin:'Hellorheaven/CamaroDiag/knowledge/seed/automotive-reference-v1.json',
        revision:corpus.revision, entries:corpus.entries.length, sources:corpus.sources.length,
        sha256:createHash('sha256').update(seed).digest('hex'),
        signed_release:false
    },null,2)+'\n']
]);
mkdirSync(target); // Deliberately refuse an existing destination.
for (const [path, bytes] of copied) {
    const output = join(target,path);
    mkdirSync(resolve(output,'..'),{recursive:true});
    writeFileSync(output,bytes,{flag:'wx'});
}
execFileSync(process.execPath,[join(target,'validate-seed.mjs')],{stdio:'inherit'});
console.log('Prepared ' + copied.size + ' files; no repository pushed or release signed.');
