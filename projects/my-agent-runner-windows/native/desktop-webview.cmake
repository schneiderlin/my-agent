# Synapse scripts/desktop-webview/windows.cmake (MIT). Sync as a single file.
# Include after project() with CMake 3.20+ and the VS 2022 x64 generator.
include_guard(GLOBAL)
include(FetchContent)
if(POLICY CMP0135)
  cmake_policy(SET CMP0135 NEW)
endif()

FetchContent_Declare(webview2_sdk
  URL https://www.nuget.org/api/v2/package/Microsoft.Web.WebView2/1.0.2903.40
  URL_HASH SHA256=ef128016dd1e51c59178c827ed5b8aa3322c57afa8675d930f8109505542ad74)
FetchContent_MakeAvailable(webview2_sdk)
add_library(webview2 INTERFACE)
target_include_directories(webview2 INTERFACE "${webview2_sdk_SOURCE_DIR}/build/native/include")
target_link_libraries(webview2 INTERFACE "${webview2_sdk_SOURCE_DIR}/build/native/x64/WebView2LoaderStatic.lib")

# Native hosts can test their own shell against the SDK without fetching webview.
option(DESKTOP_WEBVIEW_BUILD_DLL "Build and stage the WebView C ABI" OFF)
if(NOT DESKTOP_WEBVIEW_BUILD_DLL)
  return()
endif()

# Use only the C ABI source, not the upstream build and its separate SDK loader.
FetchContent_Declare(desktop_webview
  GIT_REPOSITORY https://github.com/webview/webview.git
  GIT_TAG 3ab4b5d722438fc8a13e6ca830c5e2372d19a01d
  GIT_SUBMODULES ""
  SOURCE_SUBDIR core/src)
FetchContent_MakeAvailable(desktop_webview)
add_library(webview SHARED "${desktop_webview_SOURCE_DIR}/core/src/webview.cc")
target_include_directories(webview PRIVATE "${desktop_webview_SOURCE_DIR}/core/include")
target_compile_features(webview PRIVATE cxx_std_17)
target_compile_options(webview PRIVATE /utf-8)
target_compile_definitions(webview PRIVATE WEBVIEW_BUILD_SHARED
  WEBVIEW_MSWEBVIEW2_BUILTIN_IMPL=0 WEBVIEW_MSWEBVIEW2_EXPLICIT_LINK=0)
target_link_libraries(webview PRIVATE webview2)

# Consumers stage this component into their own package, never from _deps paths.
install(FILES "$<TARGET_FILE:webview>" DESTINATION . COMPONENT desktop-webview)
install(FILES "${desktop_webview_SOURCE_DIR}/LICENSE" DESTINATION licenses
  RENAME webview-LICENSE COMPONENT desktop-webview)
install(FILES "${webview2_sdk_SOURCE_DIR}/LICENSE.txt" DESTINATION licenses/webview2
  COMPONENT desktop-webview)
