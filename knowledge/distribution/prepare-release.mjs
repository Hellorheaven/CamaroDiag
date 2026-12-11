// Offline release candidate builder; never publishes or uploads anything.
// Run in the standalone knowledge repository after human source/rights review.
// Usage: node distribution/prepare-release.mjs NEW-output-directory sequence vX.Y.Z key-id
// No signature is fabricated. Sign manifest.json separately using the trusted
// Ed25519 publication key, outside Git, then verify before uploading.
import { readFileSync, mkdirSync, writeFileSync } from 'node:fs';
import { resolve, join, relative, isAbsolute, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
const [output, sequenceText, tag, keyId] = process.argv.slice(2);
if (process.argv.length !== 6 || !output || !/^[1-9][0-9]*$/.test(sequenceText) ||
    !/^v[0-9]+\.[0-9]+\.[0-9]+$/.test(tag) || !/^[a-zA-Z0-9._-]{1,80}$/.test(keyId)) {
    throw new Error('Usage: node distribution/prepare-release.mjs NEW-output-directory sequence vX.Y.Z key-id');
}
const sequence = Number(sequenceText);
if (!Number.isSafeInteger(sequence)) throw new Error('Invalid release sequence');
const root = fileURLToPath(new URL('../', import.meta.url));
const target = resolve(output);
const inside = relative(root,target);
if (inside === '' || (!isAbsolute(inside) && inside !== '..' && !inside.startsWith('..'+sep))) {
    throw new Error('Release output must be outside the knowledge repository');
}
execFileSync(process.execPath,[join(root,'validate-seed.mjs')],{stdio:'inherit'});
const name = 'automotive-reference-v1.json';
const bytes = readFileSync(join(root,'seed',name));
if (bytes.length > 16*1024*1024) throw new Error('Corpus exceeds 16 MiB release limit');
const corpus = JSON.parse(bytes.toString('utf8'));
const manifest = {
    schema:'camarodiag-knowledge-manifest-v1',
    sequence, release_tag:tag, published_at:new Date().toISOString(), key_id:keyId,
    artifacts:[{name,sha256:createHash('sha256').update(bytes).digest('hex'),
        size_bytes:bytes.length,schema:corpus.schema,revision:corpus.revision}]
};
mkdirSync(target);
writeFileSync(join(target,name),bytes,{flag:'wx'});
writeFileSync(join(target,'manifest.json'),JSON.stringify(manifest,null,2)+'\n',{flag:'wx'});
console.log('Unsigned release candidate created. Not publishable without independent review, trusted signature and verification.');
