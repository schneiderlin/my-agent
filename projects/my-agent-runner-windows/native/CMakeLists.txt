cmake_minimum_required(VERSION 3.20)
project(my_agent_runner_desktop LANGUAGES CXX RC)

# The main window and hidden snapshots use the same Microsoft SDK loader.
include(FetchContent)
FetchContent_Declare(webview2_sdk
  URL https://www.nuget.org/api/v2/package/Microsoft.Web.WebView2/1.0.2903.40)
FetchContent_MakeAvailable(webview2_sdk)

add_library(webview2 INTERFACE)
target_include_directories(webview2 INTERFACE ${webview2_sdk_SOURCE_DIR}/build/native/include)
target_link_libraries(webview2 INTERFACE ${webview2_sdk_SOURCE_DIR}/build/native/x64/WebView2LoaderStatic.lib)

# Only packaging supplies the pinned webview checkout. Standalone shell tests
# don't need it. Keep the C ABI, but compile out both manual loader paths.
if(WEBVIEW_SOURCE_DIR)
  add_library(webview SHARED "${WEBVIEW_SOURCE_DIR}/core/src/webview.cc")
  target_include_directories(webview PRIVATE "${WEBVIEW_SOURCE_DIR}/core/include")
  target_compile_features(webview PRIVATE cxx_std_17)
  target_compile_options(webview PRIVATE /utf-8)
  target_compile_definitions(webview PRIVATE WEBVIEW_BUILD_SHARED
    WEBVIEW_MSWEBVIEW2_BUILTIN_IMPL=0 WEBVIEW_MSWEBVIEW2_EXPLICIT_LINK=0)
  target_link_libraries(webview PRIVATE webview2)
endif()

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
