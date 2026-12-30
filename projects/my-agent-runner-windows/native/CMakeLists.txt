cmake_minimum_required(VERSION 3.20)
project(my_agent_runner_desktop LANGUAGES CXX RC)

include("${CMAKE_CURRENT_LIST_DIR}/desktop-webview.cmake")

# Settings the shipped shell and its native capability suite must share.
function(configure_desktop_shell target)
  target_compile_features(${target} PRIVATE cxx_std_17)
  target_compile_definitions(${target} PRIVATE UNICODE _UNICODE WIN32_LEAN_AND_MEAN NOMINMAX)
  target_compile_options(${target} PRIVATE /W4 /utf-8)
  # WindowsApp resolves the WinRT activation entry points behind the Toast adapter.
  target_link_libraries(${target} PRIVATE shell32 user32 ole32 comctl32 shlwapi WindowsApp webview2)
endfunction()

add_library(desktop_shell SHARED desktop_shell.cpp)
configure_desktop_shell(desktop_shell)

# Native capability suite, run by test-desktop-shell.ps1. The host is compiled
# into the test executable so the suite drives the same C entry points Jolt calls.
add_executable(desktop_shell_test desktop_shell.cpp desktop_shell_test.cpp)
configure_desktop_shell(desktop_shell_test)
