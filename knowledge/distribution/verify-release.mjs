// Offline release verifier. Trust key comes from outside the release.
import { readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { createHash, createPublicKey, verify } from 'node:crypto';
import { strict as assert } from 'node:assert';
export function verifyRelease(dir, trustedPublicKeyPem, trustedKeyId, minimumSequence=0) {
    assert.ok(Number.isSafeInteger(minimumSequence) && minimumSequence>=0);
    const bounded=(name,max)=>{
        const file=join(dir,name);
        assert.ok(statSync(file).size<=max,'Oversized release file: '+name);
        const bytes=readFileSync(file);
        assert.ok(bytes.length<=max,'Oversized release file: '+name);
        return bytes;
    };
    const manifestBytes=bounded('manifest.json',65536);
    const sigText=bounded('manifest.sig',128).toString('ascii').trim();
    assert.match(sigText,/^[A-Za-z0-9+/]{86}==$/);
    const signature=Buffer.from(sigText,'base64');
    assert.equal(signature.length,64);
    assert.equal(signature.toString('base64'),sigText);
    const key=createPublicKey(trustedPublicKeyPem);
    assert.equal(key.asymmetricKeyType,'ed25519');
    assert.ok(verify(null,manifestBytes,key,signature),'Invalid manifest signature');
    const manifest=JSON.parse(manifestBytes.toString('utf8'));
    assert.equal(manifest.schema,'camarodiag-knowledge-manifest-v1');
    assert.equal(manifest.key_id,trustedKeyId);
    assert.ok(Number.isSafeInteger(manifest.sequence) && manifest.sequence>minimumSequence,'Rollback or unchanged release');
    assert.match(manifest.release_tag,/^v[0-9]+\.[0-9]+\.[0-9]+$/);
    assert.ok(typeof manifest.published_at==='string' && Number.isFinite(Date.parse(manifest.published_at)));
    assert.ok(Array.isArray(manifest.artifacts) && manifest.artifacts.length===1);
    const a=manifest.artifacts[0];
    assert.equal(a.name,'automotive-reference-v1.json');
    assert.equal(a.schema,'camarodiag-knowledge-seed-v1');
    assert.ok(Number.isSafeInteger(a.revision)&&a.revision>0);
    assert.ok(Number.isSafeInteger(a.size_bytes)&&a.size_bytes>0&&a.size_bytes<=16*1024*1024);
    assert.match(a.sha256,/^[a-f0-9]{64}$/);
    const corpus=bounded(a.name,a.size_bytes);
    assert.equal(corpus.length,a.size_bytes);
    assert.equal(createHash('sha256').update(corpus).digest('hex'),a.sha256);
    const parsed=JSON.parse(corpus.toString('utf8'));
    assert.equal(parsed.schema,a.schema);
    assert.equal(parsed.revision,a.revision);
    // Factual review, complete schema validation and client import are separate.
    return {manifest,corpus};
}
