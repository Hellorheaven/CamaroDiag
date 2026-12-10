# Windows-only experimental lab DLL; opt-in build, not a release asset.
if(NOT WIN32 OR NOT MSVC)
  message(FATAL_ERROR "Virtual PassThru requires an MSVC Windows x86/x64 build")
endif()
if(NOT CMAKE_SIZEOF_VOID_P EQUAL 4 AND NOT CMAKE_SIZEOF_VOID_P EQUAL 8)
  message(FATAL_ERROR "Unsupported Windows pointer size")
endif()
if(CMAKE_GENERATOR_PLATFORM AND NOT CMAKE_GENERATOR_PLATFORM MATCHES "^(Win32|x64)$")
  message(FATAL_ERROR "Only Win32 and x64 targets are supported")
endif()
add_library(CamaroDiagVirtualPassThru SHARED virtual_passthru.cpp cdpt_rpc.cpp)
target_compile_definitions(CamaroDiagVirtualPassThru PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX _WIN32_WINNT=0x0601 _CRT_SECURE_NO_WARNINGS)
target_link_libraries(CamaroDiagVirtualPassThru PRIVATE ws2_32)
# Export undecorated 04.04 names even on x86 stdcall. No vendor DLL names.
set(exports
  PassThruOpen:8 PassThruClose:4 PassThruConnect:20 PassThruDisconnect:4
  PassThruReadMsgs:16 PassThruWriteMsgs:16 PassThruStartMsgFilter:24
  PassThruStopMsgFilter:8 PassThruIoctl:16 PassThruReadVersion:16
  PassThruGetLastError:4 PassThruStartPeriodicMsg:16
  PassThruStopPeriodicMsg:8 PassThruSetProgrammingVoltage:12)
set(def "LIBRARY CamaroDiagVirtualPassThru\nEXPORTS\n")
foreach(entry IN LISTS exports)
  string(REPLACE ":" ";" pair "${entry}")
  list(GET pair 0 symbol)
  list(GET pair 1 bytes)
  if(CMAKE_SIZEOF_VOID_P EQUAL 4)
    string(APPEND def "  ${symbol}=_${symbol}@${bytes}\n")
  else()
    string(APPEND def "  ${symbol}\n")
  endif()
endforeach()
file(GENERATE OUTPUT "${CMAKE_CURRENT_BINARY_DIR}/virtual_passthru.def" CONTENT "${def}")
target_sources(CamaroDiagVirtualPassThru PRIVATE "${CMAKE_CURRENT_BINARY_DIR}/virtual_passthru.def")

if(BUILD_TESTING)
  add_executable(simulator_virtual_passthru_tests virtual_passthru_tests.cpp)
  target_compile_definitions(simulator_virtual_passthru_tests PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX _WIN32_WINNT=0x0601)
  target_link_libraries(simulator_virtual_passthru_tests PRIVATE simulator_core ws2_32)
  add_dependencies(simulator_virtual_passthru_tests CamaroDiagVirtualPassThru)
  add_test(NAME simulator_virtual_passthru COMMAND simulator_virtual_passthru_tests "$<TARGET_FILE:CamaroDiagVirtualPassThru>")
  set_tests_properties(simulator_virtual_passthru PROPERTIES TIMEOUT 60)
endif()
