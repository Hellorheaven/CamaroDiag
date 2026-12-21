#pragma once

// PlatformIO generates cd_release_version.generated.h from the repository's
// version.properties for every local and release firmware build. Native host
// fixtures use this checked-in fallback, which is guarded by the version audit.
#if defined(__has_include)
#if __has_include("cd_release_version.generated.h")
#include "cd_release_version.generated.h"
#endif
#endif

#ifndef CD_RELEASE_VERSION
#define CD_RELEASE_VERSION "2.1.2"
#endif
