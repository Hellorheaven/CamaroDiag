"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const {openCatalog, mergeCatalog} = require("./dtc-catalog-seed.cjs");
const master = Buffer.alloc(32, 7);
function seal(seed) {
  const key = Buffer.from(crypto.hkdfSync("sha256", master, Buffer.alloc(32),
    "camarodiag-dtc-catalog-export-v1", 32));
  const nonce = crypto.randomBytes(12), header = Buffer.from("CDDT1");
  try {
    const cipher = crypto.createCipheriv("aes-256-gcm", key, nonce);
    cipher.setAAD(header);
    return Buffer.concat([header, nonce, cipher.update(JSON.stringify(seed)), cipher.final(), cipher.getAuthTag()]);
  } finally { key.fill(0); }
}
const source = {id:"camarodiag-dtc-catalog-v1"};
const row = {id:"dtc-detail.v1.lfx.2012.p0010.explanation", verification:"bundled_catalog",
  vehicle_verified:false, execution_authorized:false, references:[{source_id:source.id}], dtc_detail:{schema:"dtc-detail-v1"}};
const imported = {schema:"camarodiag-knowledge-seed-v1", revision:1, sources:[source], entries:[row]};
test("authenticated import is idempotent and preserves existing records", () => {
  const bytes = seal(imported);
  assert.deepEqual(openCatalog(bytes, master), imported);
  const old = {...imported, sources:[], entries:[{id:"existing"}]};
  const result = mergeCatalog(old, bytes, master);
  assert.equal(result.added, 1);
  assert.equal(result.seed.revision, 2);
  assert.deepEqual(result.seed.entries[0], old.entries[0]);
  assert.equal(mergeCatalog(result.seed, bytes, master).added, 0);
  assert.equal(old.entries.length, 1);
});
test("tampering and conflicting records are rejected", () => {
  const bytes = seal(imported);
  bytes[bytes.length - 1] ^= 1;
  assert.throws(() => openCatalog(bytes, master));
  const conflicting = {...imported, entries:[{...row, dtc_detail:{schema:"different"}}]};
  assert.throws(() => mergeCatalog(conflicting, seal(imported), master), /record_conflict/);
});
