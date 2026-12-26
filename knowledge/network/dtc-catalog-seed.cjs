"use strict";
// Trusted maintenance helper. Decrypts an opt-in catalog export in memory.
// Publication must use the existing authenticated Knowledge release pipeline.
const crypto = require("node:crypto");
const {isDeepStrictEqual} = require("node:util");
const {keyBytes} = require("./queue-envelope-codec.cjs");
const header = Buffer.from("CDDT1", "ascii");
const label = Buffer.from("camarodiag-dtc-catalog-export-v1", "utf8");
const sourceId = "camarodiag-dtc-catalog-v1";
const max = 32 * 1024 * 1024;

function openCatalog(bytes, master) {
  if (!Buffer.isBuffer(master) || master.length !== 32 || !Buffer.isBuffer(bytes) ||
      bytes.length < 34 || bytes.length > max + 33 || !bytes.subarray(0, 5).equals(header))
    throw Error("invalid_catalog_envelope");
  const key = Buffer.from(crypto.hkdfSync("sha256", master, Buffer.alloc(32), label, 32));
  let plain;
  try {
    const cipher = crypto.createDecipheriv("aes-256-gcm", key, bytes.subarray(5, 17));
    cipher.setAAD(header);
    cipher.setAuthTag(bytes.subarray(-16));
    plain = Buffer.concat([cipher.update(bytes.subarray(17, -16)), cipher.final()]);
    return JSON.parse(new TextDecoder("utf-8", {fatal:true}).decode(plain));
  } catch {
    throw Error("invalid_catalog_envelope");
  } finally { key.fill(0); plain?.fill(0); }
}

function mergeCatalog(seed, bytes, master) {
  const imported = openCatalog(bytes, master);
  if (!seed || seed.schema !== "camarodiag-knowledge-seed-v1" ||
      imported.schema !== seed.schema || !Number.isSafeInteger(seed.revision) ||
      seed.revision < 1 || !Array.isArray(seed.sources) || !Array.isArray(seed.entries) ||
      !Array.isArray(imported.sources) || imported.sources.length !== 1 ||
      imported.sources[0].id !== sourceId || !Array.isArray(imported.entries) ||
      !imported.entries.length) throw Error("invalid_catalog_seed");
  const source = imported.sources[0];
  const sources = [...seed.sources], entries = [...seed.entries];
  const sourceMap = new Map(sources.map(s => [s.id, s]));
  const entryMap = new Map(entries.map(e => [e.id, e]));
  if (sourceMap.size !== sources.length || entryMap.size !== entries.length)
    throw Error("duplicate_seed_id");
  const priorSource = sourceMap.get(sourceId);
  if (priorSource && !isDeepStrictEqual(priorSource, source)) throw Error("source_conflict");
  if (!priorSource) { sources.push(source); sourceMap.set(sourceId, source); }
  let added = 0;
  const seen = new Set();
  for (const row of imported.entries) {
    if (!row || typeof row.id !== "string" ||
        !/^dtc-detail\.v1\.[a-z0-9]+\.\d{4}\.[pbcu][0-3][0-9a-f]{3}\.(explanation|monitor)$/.test(row.id) ||
        seen.has(row.id) || row.verification !== "bundled_catalog" ||
        row.vehicle_verified !== false || row.execution_authorized !== false ||
        !Array.isArray(row.references) || !row.references.some(r => r.source_id === sourceId) ||
        (row.id.endsWith(".explanation") ? !row.dtc_detail : !row.dtc_monitor))
      throw Error("invalid_catalog_record");
    seen.add(row.id);
    const previous = entryMap.get(row.id);
    if (previous && !isDeepStrictEqual(previous, row)) throw Error("record_conflict");
    if (!previous) { entries.push(row); entryMap.set(row.id, row); added++; }
  }
  if (sources.length > 5000 || entries.length > 10000 || seed.revision >= 2147483647 && added)
    throw Error("seed_limit");
  return {seed: {...seed, revision: seed.revision + (added ? 1 : 0), sources, entries}, added};
}

if (require.main === module) {
  let master;
  try {
    if (process.argv.length !== 3) throw Error("usage");
    master = keyBytes(process.env.KNOWLEDGE_QUEUE_KEY);
    const bytes = require("node:fs").readFileSync(process.argv[2]);
    const seed = openCatalog(bytes, master);
    console.log(JSON.stringify({status:"catalog_verified", records:seed.entries.length}));
  } catch { console.error("Catalog verification failed."); process.exitCode = 1; }
  finally { master?.fill(0); }
}
module.exports = {openCatalog, mergeCatalog};
