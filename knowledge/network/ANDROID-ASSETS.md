# Android technical asset library

The owner Knowledge screen exposes documentary ECU references from the existing
corpus, with make/model/model-year/fuel and kind filters. It resolves variant
IDs, canonical reference/binding IDs and unique object metadata, rejects broken
links, and never claims programming compatibility. References with no documented
vehicle variant are not included in this vehicle browser. Private imports can
be browsed but cannot trigger remote downloads. A reference can exist without
an available binary. Source identifiers and calibration ID/CVN pairs remain
visible. Unknown fuels are not inferred.

For an explicitly selected binding in the signed remote corpus, the owner can
choose a local file through Android's document picker. The sync client resolves
the binding again from its account-scoped verified cache, checks the current
signed manifest and requests the authorized key from Firebase. A newer release
requires refresh and reselection; unsupported old object keys fail closed. It
requests only the encrypted public GitHub asset ID with a bounded download and
allowlisted HTTPS redirect, no token or local filename/data. SHA-256, HKDF and
AES-GCM match the publisher wire format; the plaintext digest is independently
checked. Only aggregate byte/range/size differences are returned. The operation
never writes to an ECU or publishes an observation. Decrypted bytes and keys
are transient; no persistent binary cache on Android in this first version.
The mobile operation is bounded to 16 MiB per file (desktop: 64 MiB).

Tests: cross-language synthetic ciphertext fixture, browsing and comparison;
additional Android JUnit fixture covers publisher catalogue parsing and detached
binding rejection. No real binary, account credential or API key in fixtures.
Local pure JVM smoke checks passed; Android Gradle/Compose, JSON parser tests,
Firebase and actual GitHub downloads require the full build and deployment
qualification. No new infrastructure or branch; no corpus publication.
