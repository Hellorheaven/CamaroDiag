'use strict';
const crypto = require('node:crypto');

// GCM can produce unauthenticated bytes from update(). Keep them private and
// clear temporary buffers even if final() rejects the authentication tag.
function decryptGcm(key, nonce, aad, ciphertext, tag) {
  let first, last;
  try {
    const cipher = crypto.createDecipheriv('aes-256-gcm', key, nonce);
    cipher.setAAD(aad);
    cipher.setAuthTag(tag);
    first = cipher.update(ciphertext);
    last = cipher.final();
    return Buffer.concat([first, last]);
  } finally {
    first?.fill(0);
    last?.fill(0);
  }
}
module.exports = {decryptGcm};
