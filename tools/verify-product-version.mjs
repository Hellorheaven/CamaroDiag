import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => fs.readFileSync(path.join(root, relative), "utf8");
const properties = Object.fromEntries(
  read("version.properties")
    .split(/\r?\n/)
    .filter((line) => /^[A-Z_]+=/.test(line))
    .map((line) => {
      const index = line.indexOf("=");
      return [line.slice(0, index), line.slice(index + 1)];
    }),
);
const prefix = properties.VERSION_PREFIX;
const patch = properties.VERSION_PATCH;
if (!/^\d+\.\d+$/.test(prefix ?? "") || !/^(0|[1-9]\d*)$/.test(patch ?? "")) {
  throw new Error("Invalid VERSION_PREFIX or VERSION_PATCH in version.properties");
}
const version = `${prefix}.${patch}`;
const identity = `PONG CamaroDiagConnectors ${version}`;
const failures = [];

const packageJson = JSON.parse(read("functions/package.json"));
if (packageJson.version !== version) {
  failures.push(`functions/package.json has ${packageJson.version}; expected ${version}`);
}

const identityFiles = [
  "connectors/docs/PROTOCOLE.md",
  "connectors/docs/user/flasher-prototype-esp32s3.md",
  "connectors/host/windows-discovery/AsciiDiscovery.cs",
  "connectors/host/windows-discovery/BinaryDiscovery.cs",
  "connectors/host/windows-discovery/SelfTests.cs",
  "pc-bridge/CamaroDiag.J2534Bridge/ConnectorBinaryDiscovery.cs",
  "pc-bridge/CamaroDiag.J2534Bridge/ConnectorDiscoverySelfTests.cs",
  "connectors/host/linux-native/src/connector_discovery.cpp",
  "connectors/host/linux-native/tests/test_connector_discovery.cpp",
  "connectors/host/android/src/main/java/com/camarodiag/connectors/BinaryDiscovery.kt",
  "connectors/host/android/src/test/java/com/camarodiag/connectors/BinaryDiscoveryTest.kt",
  "communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorDiscovery.kt",
  "communication/src/main/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorBinaryDiscovery.kt",
  "communication/src/test/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorDiscoveryTest.kt",
  "communication/src/test/java/com/camarodiag/gen5/data/obd/CamaroDiagConnectorBinaryDiscoveryTest.kt",
];
for (const relative of identityFiles) {
  if (!read(relative).includes(identity)) failures.push(`${relative} does not expect ${identity}`);
}

for (const [relative, marker] of [
  ["connectors/firmware/esp32s3/src/cd_product_version.h", `#define CD_RELEASE_VERSION "${version}"`],
  ["connectors/firmware/esp32s3/src/discovery_session.h", "CD_RELEASE_VERSION"],
  ["connectors/firmware/esp32s3/src/main.cpp", "CD_RELEASE_VERSION"],
  ["connectors/firmware/esp32s3/native-tests/discovery_session_test.cpp", "CD_RELEASE_VERSION"],
  ["connectors/firmware/esp32s3/platformio.ini", "generate_product_version.py"],
  ["connectors/firmware/esp32s3/scripts/generate_product_version.py", "version.properties"],
  [".github/workflows/release-apk.yml", "FIRMWARE_VERSION=%s"],
  [".github/workflows/release-apk.yml", "CamaroDiagConnectors-$variant-$VERSION-firmware.bin"],
  [".github/workflows/release-apk.yml", "PONG CamaroDiagConnectors $VERSION"],
  ["pc-bridge/CamaroDiag.J2534Bridge/BridgeUpdateManager.cs", "tag!=expectedTag"],
  ["pc-bridge/CamaroDiag.J2534Bridge/BridgeSelfTests.cs", `firmwareTag="v"+BridgeUpdateManager.InstalledVersion`],
  ["app/src/main/java/com/camarodiag/gen5/ui/CamaroDiagFirmwareBenchDownloads.kt", `tag == "v" + BuildConfig.VERSION_NAME`],
  ["connectors/host/linux-native/src/linux_release_catalog.cpp", `tag!="v"+version_string(expected)`],
  ["README.md", `CamaroDiagConnectors ${version}`],
  ["Directory.Build.props", "version.properties"],
  ["app/build.gradle.kts", "version.properties"],
  ["connectors/host/linux-native/Makefile", "version.properties"],
  ["connectors/host/linux-native/packaging/build-deb.sh", "version.properties"],
  ["tools/obd-simulator/CMakeLists.txt", "version.properties"],
]) {
  if (!read(relative).includes(marker)) failures.push(`${relative} does not consume canonical version metadata`);
}

if (failures.length) {
  for (const failure of failures) console.error(`ERROR: ${failure}`);
  process.exitCode = 1;
} else {
  console.log(`CamaroDiag product version ${version} is consistent across software metadata and connector identities.`);
}
