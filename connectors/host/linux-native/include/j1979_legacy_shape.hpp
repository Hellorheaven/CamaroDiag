#pragma once
#include "j1979_legacy.hpp"
namespace cd::legacy {
enum class ApplicationShape {invalid,negative,positive,raw};
// Historical archive admission preserves the original structural contract.
ApplicationShape pid_shape(Bytes request,Bytes response);
// New acquisition and its transcript replay require semantic readiness.
ApplicationShape current_pid_shape(Bytes request,Bytes response);
}
