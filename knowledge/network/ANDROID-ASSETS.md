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

### Multi-candidate local analysis

In the ECU library choose **Compare candidate references automatically** and
select a single local capture. The signed catalogue is searched again from
that capture and the selected documentary scope; at most 12 deduplicated
candidate objects are fetched sequentially. An exact catalogue digest hit
does not initiate a candidate search. No local digest, URI, filename or
capture is uploaded. Android retains its 16 MiB per-image limit.

Results distinguish successfully compared references, unavailable objects,
and unequal sizes. Equal-size firmware and calibration groups are ranked
separately by positional differing-byte counts, including ties. No ECU
compatibility or file origin follows from this ranking. For individual
reference region/table analysis use the existing explicit single-reference
comparison. The local chat receives only aggregate counts, minimum
distances and documentary source IDs; model synthesis remains disabled for
attached file evidence.

Desktop equivalents (same signed release and key configuration as
asset-identify):

```sh
node knowledge-cli.cjs asset-compare-candidates <package-directory> <local-file> <vehicle.json> <minimum-sequence>
node knowledge-cli.cjs asset-candidates-chat-live <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
node knowledge-cli.cjs asset-candidates-chat-gui <package-directory> <local-file> <chat-scope.json> <minimum-sequence>
```

The desktop limit remains 64 MiB per image. The chat scope contains
`{vehicle,language}`; supported languages are `fr` and `en`.
The ranking covers only successfully downloaded shortlisted references,
not the entire catalogue. It never authorizes publishing or programming.
