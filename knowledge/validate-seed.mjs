// Development-only, dependency-free structure check. Does not verify truth,
// source availability, redistribution rights, physical qualification or AI behavior.
import { readFileSync } from 'node:fs';
import { strict as assert } from 'node:assert';
const data = JSON.parse(readFileSync(new URL('./seed/automotive-reference-v1.json', import.meta.url), 'utf8'));
const nonempty = value => typeof value === 'string' && value.trim().length > 0;
const dated = value => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value) &&
    Number.isFinite(Date.parse(value)) && new Date(value).toISOString().slice(0,10) === value;
const identifier = value => nonempty(value) && /^[a-z0-9][a-z0-9.-]*$/.test(value);
const bilingual = value => value && nonempty(value.fr) && nonempty(value.en);
const unique = (rows, label) => {
    const ids = rows.map(row => row.id);
    assert.ok(ids.every(identifier), 'Invalid ' + label + ' ID');
    assert.equal(new Set(ids).size, ids.length, 'Duplicate ' + label + ' ID');
    return new Set(ids);
};
assert.equal(data.schema, 'camarodiag-knowledge-seed-v1');
assert.ok(Number.isInteger(data.revision) && data.revision > 0 && dated(data.reviewed_on));
assert.ok(nonempty(data.purpose) && nonempty(data.distribution));
assert.ok(Array.isArray(data.sources) && data.sources.length > 0 && Array.isArray(data.entries) && data.entries.length > 0);
const sources = unique(data.sources, 'source');
unique(data.entries, 'entry');
for (const source of data.sources) {
    for (const field of ['title','publisher','kind','rights']) assert.ok(nonempty(source[field]), source.id + ':' + field);
    assert.ok(dated(source.reviewed_on), source.id + ': reviewed_on');
    const url = new URL(source.url);
    assert.equal(url.protocol, 'https:', source.id);
    assert.ok(!url.username && !url.password, source.id + ': credentials not allowed');
}
const used = new Set();
for (const entry of data.entries) {
    assert.ok(nonempty(entry.topic) && entry.scope && !Array.isArray(entry.scope) && typeof entry.scope === 'object' &&
        Object.keys(entry.scope).length > 0, entry.id + ': missing scope');
    const { year_from, year_to } = entry.scope;
    if (year_from !== undefined || year_to !== undefined) {
        assert.ok(Number.isInteger(year_from) && Number.isInteger(year_to) &&
            year_from >= 1886 && year_to <= 2100 && year_from <= year_to, entry.id + ': invalid model year scope');
    }
    assert.ok(Array.isArray(entry.keywords) && entry.keywords.length > 0 &&
        entry.keywords.every(nonempty), entry.id + ': missing keywords');
    assert.ok(bilingual(entry.summary) && bilingual(entry.limitations), entry.id + ': missing bilingual text');
    assert.equal(entry.evidence_status, 'documented_reference', entry.id);
    assert.equal(entry.vehicle_verified, false, entry.id);
    assert.equal(entry.execution_authorized, false, entry.id);
    assert.ok(Array.isArray(entry.references) && entry.references.length > 0, entry.id + ': no citations');
    for (const ref of entry.references) {
        assert.ok(sources.has(ref.source_id) && nonempty(ref.locator), entry.id + ': dangling citation');
        used.add(ref.source_id);
    }
    // A public knowledge record must not contain a complete vehicle identifier.
    // Technical identifiers and single-character VIN engine codes remain allowed.
    assert.ok(!/\b[A-HJ-NPR-Z0-9]{17}\b/.test(JSON.stringify(entry)), entry.id + ': possible full VIN');
}
assert.equal(used.size, sources.size, 'Unused source');
console.log('Structure OK: ' + data.entries.length + ' records, ' + data.sources.length + ' cited sources, revision ' + data.revision);
