Import("env")

from pathlib import Path
import re

project_dir = Path(env["PROJECT_DIR"]).resolve()
repository_root = project_dir.parents[2]
properties_path = repository_root / "version.properties"
properties = {}

for line in properties_path.read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        key, value = line.split("=", 1)
        properties[key.strip()] = value.strip()

prefix = properties.get("VERSION_PREFIX", "")
patch = properties.get("VERSION_PATCH", "")
if not re.fullmatch(r"[0-9]+\.[0-9]+", prefix) or not re.fullmatch(r"(0|[1-9][0-9]*)", patch):
    raise RuntimeError("Invalid VERSION_PREFIX or VERSION_PATCH in repository version.properties")

version = f"{prefix}.{patch}"
header = project_dir / "src" / "cd_release_version.generated.h"
header.write_text(
    "#pragma once\n#define CD_RELEASE_VERSION \"" + version + "\"\n",
    encoding="utf-8",
)
print(f"CamaroDiag ESP32-S3 product version: {version}")
