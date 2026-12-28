#include <windows.h>
#include <shellapi.h>
#include <shlobj.h>
#include <commctrl.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <deque>
#include <io.h>
#include <fcntl.h>
#include <mutex>
#include <string>
#include <system_error>
#include <thread>
#include <utility>
#include <wrl.h>
#include <shlwapi.h>
#include <WebView2.h>
#include <WebView2EnvironmentOptions.h>
#include <winrt/base.h>
#include <winrt/Windows.Foundation.h>
#include <winrt/Windows.Data.Xml.Dom.h>
#include <winrt/Windows.UI.Notifications.h>

#define API extern "C" __declspec(dllexport)
using Callback = void (__cdecl *)(void);
static HWND main_window, tray_window;
static Callback on_open, on_quit;
static Callback on_extensions;
API void desktop_set_extensions(Callback callback) { on_extensions = callback; }
static NOTIFYICONDATAW icon{};
static UINT taskbar_created, test_message, open_message, notification_thread_message;
static bool testing, tray_present;
static HANDLE log_file = INVALID_HANDLE_VALUE;
static constexpr UINT tray_message = WM_APP + 1;
static constexpr ULONG_PTR backup_message = 0x4d414231;
static std::wstring pending_backup;
static constexpr UINT open_command = 1001, quit_command = 1002;
// The process, Start Menu shortcut and Toast notifier must share one identity.
static constexpr wchar_t app_user_model_id[] = L"com.zihao.my-agent-runner";

static void log_line(const char *text) {
  DWORD written = 0;
  if (log_file != INVALID_HANDLE_VALUE)
    WriteFile(log_file, text, static_cast<DWORD>(strlen(text)), &written, nullptr);
}

static void log_value(const char *prefix, long value) {
  char line[128];
  sprintf_s(line, "%s%ld\n", prefix, value);
  log_line(line);
}

static std::wstring wide(const char *s) {
  if (!s) return {};
  int size = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, s, -1, nullptr, 0);
  if (!size) return {};
  std::wstring result(size, 0);
  MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, s, -1, result.data(), size);
  result.pop_back();
  return result;
}

static const char *utf8(const std::wstring &s) {
  static thread_local std::string result;
  int size = WideCharToMultiByte(CP_UTF8, 0, s.c_str(), -1, nullptr, 0, nullptr, nullptr);
  result.resize(size);
  WideCharToMultiByte(CP_UTF8, 0, s.c_str(), -1, result.data(), size, nullptr, nullptr);
  return result.c_str();
}

static std::wstring app_directory() {
  wchar_t override_path[32768]{};
  // Isolate packaged startup tests without enabling preview-only window messages.
  DWORD override_size = (testing || GetEnvironmentVariableW(L"MY_AGENT_RUNNER_TEST", nullptr, 0)) ? GetEnvironmentVariableW(
      L"MY_AGENT_RUNNER_TEST_APP_DATA", override_path, 32768) : 0;
  if (override_size && override_size < 32768) {
    CreateDirectoryW(override_path, nullptr);
    return override_path;
  }
  PWSTR local = nullptr;
  if (FAILED(SHGetKnownFolderPath(FOLDERID_LocalAppData, KF_FLAG_CREATE, nullptr, &local))) return {};
  std::wstring path = std::wstring(local) + L"\\My Agent Runner";
  CoTaskMemFree(local);
  CreateDirectoryW(path.c_str(), nullptr);
  return path;
}

static std::wstring log_directory() {
  auto path = app_directory() + L"\\Logs";
  CreateDirectoryW(path.c_str(), nullptr);
  return path;
}

API void desktop_initialize(int test) {
  testing = test != 0;
  // Windows requires this during initial startup, before the app presents UI.
  // The shortcut registration identifies the installed app to the Shell; this
  // call gives the running unpackaged process that same identity.
  HRESULT app_id_result = SetCurrentProcessExplicitAppUserModelID(app_user_model_id);
  SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
  auto profile = app_directory() + L"\\WebView2";
  SetEnvironmentVariableW(L"WEBVIEW2_USER_DATA_FOLDER", profile.c_str());
  auto path = log_directory() + L"\\runner.log";
  WIN32_FILE_ATTRIBUTE_DATA attributes{};
  if (GetFileAttributesExW(path.c_str(), GetFileExInfoStandard, &attributes) &&
      (attributes.nFileSizeHigh || attributes.nFileSizeLow > 5 * 1024 * 1024)) {
    MoveFileExW(path.c_str(), (path + L".1").c_str(), MOVEFILE_REPLACE_EXISTING);
  }
  log_file = CreateFileW(path.c_str(), FILE_APPEND_DATA,
                        FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE,
                        nullptr, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
  if (log_file != INVALID_HANDLE_VALUE) {
    SetStdHandle(STD_OUTPUT_HANDLE, log_file);
    SetStdHandle(STD_ERROR_HANDLE, log_file);
    // Jolt's MinGW launcher uses msvcrt, not this DLL's MSVC/UCRT FILE objects.
    auto crt = GetModuleHandleW(L"msvcrt.dll");
    auto open_handle = reinterpret_cast<int (__cdecl *)(intptr_t, int)>(GetProcAddress(crt, "_open_osfhandle"));
    auto dup = reinterpret_cast<int (__cdecl *)(int, int)>(GetProcAddress(crt, "_dup2"));
    auto close = reinterpret_cast<int (__cdecl *)(int)>(GetProcAddress(crt, "_close"));
    HANDLE copy = nullptr;
    if (open_handle && dup && close && DuplicateHandle(GetCurrentProcess(), log_file,
        GetCurrentProcess(), &copy, 0, FALSE, DUPLICATE_SAME_ACCESS)) {
      int fd = open_handle(reinterpret_cast<intptr_t>(copy), _O_APPEND | _O_BINARY);
      if (fd >= 0) { dup(fd, 1); dup(fd, 2); close(fd); }
      else CloseHandle(copy);
    }
  }
  log_line("\n[desktop] Windows host starting\n");
  log_value("[desktop] notifications process-aumid-hresult=", app_id_result);
}

static std::wstring executable_directory() {
  wchar_t path[32768];
  DWORD length = GetModuleFileNameW(nullptr, path, ARRAYSIZE(path));
  if (!length || length == ARRAYSIZE(path)) return {};
  std::wstring directory(path, length);
  return directory.substr(0, directory.find_last_of(L"\\/"));
}

static HICON app_icon(int size) {
  auto image = LoadImageW(GetModuleHandleW(nullptr), MAKEINTRESOURCEW(1), IMAGE_ICON, size, size, 0);
  if (!image) {
    auto directory = executable_directory();
    if (!directory.empty())
      image = LoadImageW(nullptr, (directory + L"\\AppIcon.ico").c_str(), IMAGE_ICON, size, size, LR_LOADFROMFILE);
  }
  return static_cast<HICON>(image);
}

static HICON large_icon;

static HICON small_icon() {
  if (!icon.hIcon) icon.hIcon = app_icon(GetSystemMetrics(SM_CXSMICON));
  if (!icon.hIcon) icon.hIcon = CopyIcon(LoadIconW(nullptr, IDI_APPLICATION));
  return icon.hIcon;
}

static bool add_icon() {
  tray_present = Shell_NotifyIconW(NIM_ADD, &icon) != FALSE;
  if (tray_present) {
    icon.uVersion = NOTIFYICON_VERSION_4;
    Shell_NotifyIconW(NIM_SETVERSION, &icon);
  }
  return tray_present;
}

API void desktop_show_main_window() {
  if (!main_window) return;
  // A hidden window may belong to a monitor that has since been unplugged.
  RECT rect{};
  GetWindowRect(main_window, &rect);
  MONITORINFO monitor{sizeof(monitor)};
  GetMonitorInfoW(MonitorFromRect(&rect, MONITOR_DEFAULTTONEAREST), &monitor);
  const auto &area = monitor.rcWork;
  LONG width = std::min(rect.right - rect.left, area.right - area.left);
  LONG height = std::min(rect.bottom - rect.top, area.bottom - area.top);
  LONG x = std::max(area.left, std::min(rect.left, area.right - width));
  LONG y = std::max(area.top, std::min(rect.top, area.bottom - height));
  SetWindowPos(main_window, nullptr, x, y, width, height, SWP_NOZORDER | SWP_NOACTIVATE);
  ShowWindow(main_window, IsIconic(main_window) ? SW_RESTORE : SW_SHOW);
  SetForegroundWindow(main_window);
}

static BOOL CALLBACK find_existing_tray(HWND window, LPARAM context) {
  DWORD process_id = 0;
  GetWindowThreadProcessId(window, &process_id);
  if (process_id == GetCurrentProcessId()) return TRUE;
  wchar_t class_name[64]{};
  if (GetClassNameW(window, class_name, 64) &&
      wcscmp(class_name, L"MyAgentRunnerTray") == 0) {
    *reinterpret_cast<HWND *>(context) = window;
    return FALSE;
  }
  return TRUE;
}

API int desktop_forward_backup(const char *path) {
  HWND existing = nullptr;
  EnumWindows(find_existing_tray, reinterpret_cast<LPARAM>(&existing));
  if (!existing) return 0;
  DWORD pid = 0;
  GetWindowThreadProcessId(existing, &pid);
  HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
  if (!process) return 0;
  wchar_t remote[32768], self[32768];
  DWORD size = ARRAYSIZE(remote);
  bool same = QueryFullProcessImageNameW(process, 0, remote, &size) &&
              GetModuleFileNameW(nullptr, self, ARRAYSIZE(self)) && !_wcsicmp(remote, self);
  CloseHandle(process);
  if (!same) return 0;
  auto value = wide(path);
  COPYDATASTRUCT data{backup_message, static_cast<DWORD>(value.size() * sizeof(wchar_t)), value.data()};
  DWORD_PTR result = 0;
  return SendMessageTimeoutW(existing, WM_COPYDATA, 0, reinterpret_cast<LPARAM>(&data),
                             SMTO_ABORTIFHUNG | SMTO_BLOCK, 2000, &result) && result ? 1 : 0;
}

API const char *desktop_take_backup() {
  return utf8(std::exchange(pending_backup, std::wstring{}));
}

API int desktop_activate_existing() {
  HWND existing = nullptr;
  EnumWindows(find_existing_tray, reinterpret_cast<LPARAM>(&existing));
  if (!existing) return 0;
  UINT message = RegisterWindowMessageW(L"MyAgentRunner.Open");
  if (!message) return 0;
  DWORD_PTR result = 0;
  return SendMessageTimeoutW(existing, message, 0, 0,
                             SMTO_ABORTIFHUNG | SMTO_BLOCK, 1000, &result) ? 1 : 0;
}

static LRESULT CALLBACK main_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp,
                                   UINT_PTR id, DWORD_PTR) {
  if (msg == WM_CLOSE && tray_present) {
    ShowWindow(hwnd, SW_HIDE);
    return 0;
  }
  if (msg == WM_DPICHANGED) {
    auto rect = reinterpret_cast<RECT *>(lp);
    SetWindowPos(hwnd, nullptr, rect->left, rect->top, rect->right - rect->left,
                 rect->bottom - rect->top, SWP_NOZORDER | SWP_NOACTIVATE);
  }
  if (msg == WM_NCDESTROY) RemoveWindowSubclass(hwnd, main_proc, id);
  if (msg == notification_thread_message) {
    desktop_show_main_window();
    return 0;
  }
  return DefSubclassProc(hwnd, msg, wp, lp);
}

API void desktop_set_main_window(void *window) {
  main_window = static_cast<HWND>(window);
  SetWindowSubclass(main_window, main_proc, 1, 0);
  if (!large_icon) large_icon = app_icon(GetSystemMetrics(SM_CXICON));
  SendMessageW(main_window, WM_SETICON, ICON_BIG, reinterpret_cast<LPARAM>(large_icon));
  SendMessageW(main_window, WM_SETICON, ICON_SMALL, reinterpret_cast<LPARAM>(small_icon()));
}

static void command(UINT id) {
  if (id == open_command && on_open) on_open();
  if (id == 1003 && on_extensions) on_extensions();
  if (id == quit_command && on_quit) on_quit();
}

static LRESULT CALLBACK tray_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) {
  if (msg == WM_COPYDATA) {
    auto data = reinterpret_cast<const COPYDATASTRUCT *>(lp);
    if (!data || data->dwData != backup_message || !data->lpData || !data->cbData ||
        data->cbData > 65534 || data->cbData % sizeof(wchar_t) || !pending_backup.empty()) return FALSE;
    std::wstring path(static_cast<const wchar_t *>(data->lpData), data->cbData / sizeof(wchar_t));
    if (path.find(L'\0') != std::wstring::npos || _wcsicmp(PathFindExtensionW(path.c_str()), L".mabackup")) return FALSE;
    pending_backup = std::move(path);
    return PostMessageW(hwnd, WM_COMMAND, open_command, 0);
  }
  if (msg == open_message) {
    // A second process sends this synchronously with a short timeout. Keep the
    // entire activation native instead of entering a foreign runtime callback.
    desktop_show_main_window();
    return 0;
  }
  if (msg == taskbar_created) {
    // Must be a top-level window: HWND_MESSAGE does not receive Explorer broadcasts.
    tray_present = false;
    bool added = add_icon();
    log_line(added ? "[desktop] TaskbarCreated tray-restored=1\n" : "[desktop] TaskbarCreated tray-restored=0\n");
    if (!added) desktop_show_main_window();
    return 0;
  }
  if (testing && msg == test_message) {
    switch (wp) {
    case 1: SendMessageW(main_window, WM_CLOSE, 0, 0); break;
    case 2: SendMessageW(hwnd, WM_COMMAND, open_command, 0); break;
    case 3:
      Shell_NotifyIconW(NIM_DELETE, &icon);
      SendMessageW(hwnd, taskbar_created, 0, 0);
      break;
    case 4: SendMessageW(hwnd, WM_COMMAND, quit_command, 0); break;
    case 5: {
      SetWindowPos(main_window, nullptr, 50000, 50000, 0, 0, SWP_NOSIZE | SWP_NOZORDER);
      command(open_command);
      RECT rect{};
      GetWindowRect(main_window, &rect);
      MONITORINFO monitor{sizeof(monitor)};
      GetMonitorInfoW(MonitorFromWindow(main_window, MONITOR_DEFAULTTONEAREST), &monitor);
      if (rect.left < monitor.rcWork.left || rect.top < monitor.rcWork.top ||
          rect.right > monitor.rcWork.right || rect.bottom > monitor.rcWork.bottom) return -1;
      break;
    }
    case 6: return GetAwarenessFromDpiAwarenessContext(GetWindowDpiAwarenessContext(main_window));
    }
    return (tray_present ? 2 : 0) | (IsWindowVisible(main_window) ? 1 : 0);
  }
  if (msg == WM_COMMAND) { command(LOWORD(wp)); return 0; }
  if (msg == tray_message) {
    if (LOWORD(lp) == WM_CONTEXTMENU) {
      POINT point{};
      GetCursorPos(&point);
      HMENU menu = CreatePopupMenu();
      AppendMenuW(menu, MF_STRING, open_command, (std::wstring(L"Open ") + icon.szTip).c_str());
      if (on_extensions) AppendMenuW(menu, MF_STRING, 1003, L"组件与插件…");
      AppendMenuW(menu, MF_SEPARATOR, 0, nullptr);
      AppendMenuW(menu, MF_STRING, quit_command, L"Quit");
      SetForegroundWindow(hwnd);
      UINT selected = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_RIGHTBUTTON,
                                     point.x, point.y, 0, hwnd, nullptr);
      DestroyMenu(menu);
      PostMessageW(hwnd, WM_NULL, 0, 0);
      command(selected);
    } else if (LOWORD(lp) == NIN_SELECT || LOWORD(lp) == WM_LBUTTONDBLCLK) {
      command(open_command);
    }
    return 0;
  }
  return DefWindowProcW(hwnd, msg, wp, lp);
}

API int desktop_tray_init(Callback open, Callback quit) {
  on_open = open; on_quit = quit;
  taskbar_created = RegisterWindowMessageW(L"TaskbarCreated");
  open_message = RegisterWindowMessageW(L"MyAgentRunner.Open");
  if (testing) test_message = RegisterWindowMessageW(L"MyAgentRunner.Test");
  WNDCLASSW wc{};
  wc.hInstance = GetModuleHandleW(nullptr);
  wc.lpfnWndProc = tray_proc;
  wc.lpszClassName = L"MyAgentRunnerTray";
  RegisterClassW(&wc);
  auto directory = executable_directory();
  bool desktop = !directory.empty() && PathFileExistsW((directory + L"\\resources\\server\\my-agent-server.exe").c_str());
  wcscpy_s(icon.szTip, desktop ? L"My Agent Desktop" : L"My Agent Runner");
  tray_window = CreateWindowExW(WS_EX_TOOLWINDOW, wc.lpszClassName, icon.szTip,
                               WS_POPUP, 0, 0, 0, 0, nullptr, nullptr, wc.hInstance, nullptr);
  if (!tray_window) return 1;
  icon.cbSize = sizeof(icon);
  icon.hWnd = tray_window; icon.uID = 1;
  icon.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP | NIF_SHOWTIP;
  icon.uCallbackMessage = tray_message;
  small_icon();
  return add_icon() ? 0 : 1;
}

API int desktop_extension_menu(const char *choices) {
  HMENU menu = CreatePopupMenu();
  auto labels = wide(choices);
  UINT id = 1;
  for (size_t i = 0; i < labels.size();) {
    auto end = labels.find(L'\n', i);
    AppendMenuW(menu, MF_STRING, id++, labels.substr(i, end - i).c_str());
    if (end == std::wstring::npos) break;
    i = end + 1;
  }
  POINT pt{};
  GetCursorPos(&pt);
  SetForegroundWindow(tray_window);
  UINT selected = TrackPopupMenu(menu, TPM_RETURNCMD | TPM_RIGHTBUTTON, pt.x, pt.y, 0, tray_window, nullptr);
  DestroyMenu(menu);
  return selected;
}

API int desktop_confirm_extension(const char *message) {
  return MessageBoxW(main_window, wide(message).c_str(), L"组件与插件",
                     MB_YESNO | MB_DEFBUTTON2 | MB_ICONWARNING) == IDYES;
}

static const char *choose_path(bool folder) {
  IFileOpenDialog *dialog = nullptr;
  if (FAILED(CoCreateInstance(CLSID_FileOpenDialog, nullptr, CLSCTX_INPROC_SERVER,
                              IID_PPV_ARGS(&dialog)))) return nullptr;
  DWORD options = 0;
  dialog->GetOptions(&options);
  dialog->SetOptions(options | (folder ? FOS_PICKFOLDERS : FOS_FILEMUSTEXIST) | FOS_FORCEFILESYSTEM | FOS_PATHMUSTEXIST);
  const COMDLG_FILTERSPEC zip{L"Runner plugin (*.zip)", L"*.zip"};
  if (!folder) dialog->SetFileTypes(1, &zip);
  const char *result = nullptr;
  if (SUCCEEDED(dialog->Show(main_window))) {
    IShellItem *item = nullptr;
    if (SUCCEEDED(dialog->GetResult(&item))) {
      PWSTR path = nullptr;
      if (SUCCEEDED(item->GetDisplayName(SIGDN_FILESYSPATH, &path))) {
        result = utf8(path);
        CoTaskMemFree(path);
      }
      item->Release();
    }
  }
  dialog->Release();
  return result;
}

API const char *desktop_choose_directory() { return choose_path(true); }
API const char *desktop_choose_plugin() { return choose_path(false); }

API int desktop_confirm_import(const char *path) {
  auto message = L"仅导入管理员私下发给你的迁移包。文件可能含明文 API Key。\n\n"
                 L"将备份并覆盖本地会话、模型、Agent 和偏好设置。云端数据不变。\n\n" + wide(path);
  return MessageBoxW(main_window, message.c_str(), L"确认导入 My Agent 数据？",
                     MB_YESNO | MB_DEFBUTTON2 | MB_ICONWARNING) == IDYES ? 1 : 0;
}

API int desktop_confirm_source(const char *path) {
  auto message = L"Allow Runner to read Java and Clojure source, including unchanged files and historical versions, in this folder for this session?\n\n" + wide(path);
  return MessageBoxW(main_window, message.c_str(), L"Allow definition lookup?",
                     MB_YESNO | MB_DEFBUTTON2 | MB_ICONQUESTION) == IDYES ? 1 : 0;
}

API int desktop_confirm_remove(const char *path) {
  auto message = L"Remove this starting folder from Runner?\n\n" + wide(path) +
                 L"\n\nFiles on disk will not be deleted.";
  return MessageBoxW(main_window, message.c_str(), L"Remove starting folder",
                     MB_YESNO | MB_DEFBUTTON2 | MB_ICONQUESTION) == IDYES ? 1 : 0;
}

API int desktop_copy_text(const char *text) {
  if (!text || !OpenClipboard(main_window)) return 0;
  auto value = wide(text);
  SIZE_T bytes = (value.size() + 1) * sizeof(wchar_t);
  HGLOBAL data = GlobalAlloc(GMEM_MOVEABLE, bytes);
  bool copied = false;
  if (data) {
    void *target = GlobalLock(data);
    if (target) {
      memcpy(target, value.c_str(), bytes);
      GlobalUnlock(data);
      copied = EmptyClipboard() && SetClipboardData(CF_UNICODETEXT, data);
    }
    if (!copied) GlobalFree(data);
  }
  CloseClipboard();
  return copied ? 1 : 0;
}

API int desktop_open_url(const char *url) {
  auto value = wide(url);
  // Do not let web content invoke arbitrary ShellExecute protocols or executables.
  if (value.rfind(L"https://", 0) != 0 && value.rfind(L"http://", 0) != 0) return 0;
  auto result = reinterpret_cast<INT_PTR>(
      ShellExecuteW(main_window, L"open", value.c_str(), nullptr, nullptr, SW_SHOWNORMAL));
  if (result <= 32) {
    char message[96];
    // Shell error codes are safe; URLs may contain an authorization secret.
    sprintf_s(message, "[desktop-login] browser-open shell-error=%lld\n", static_cast<long long>(result));
    log_line(message);
    return 0;
  }
  log_line("[desktop-login] browser-open success=1\n");
  return 1;
}

API int desktop_open_path(const char *path) {
  auto value = wide(path);
  bool drive_path = value.size() >= 3 && value[1] == L':' &&
      (value[2] == L'\\' || value[2] == L'/');
  bool unc_path = value.rfind(L"\\\\", 0) == 0;
  if (!drive_path && !unc_path) return 0;
  auto result = reinterpret_cast<INT_PTR>(
      ShellExecuteW(main_window, L"open", value.c_str(), nullptr, nullptr, SW_SHOWNORMAL));
  return result > 32 ? 1 : 0;
}

// Selects the file in Explorer instead of launching the program Windows
// associates with it, so a type nobody vetted never runs on a click.
API int desktop_reveal_path(const char *path) {
  auto value = wide(path);
  bool drive_path = value.size() >= 3 && value[1] == L':' &&
      (value[2] == L'\\' || value[2] == L'/');
  bool unc_path = value.rfind(L"\\\\", 0) == 0;
  if (!drive_path && !unc_path) return 0;
  auto arguments = std::wstring(L"/select,\"") + value + L"\"";
  auto result = reinterpret_cast<INT_PTR>(
      ShellExecuteW(main_window, L"open", L"explorer.exe", arguments.c_str(),
                    nullptr, SW_SHOWNORMAL));
  return result > 32 ? 1 : 0;
}

API void desktop_open_log_directory() {
  auto path = log_directory();
  ShellExecuteW(main_window, L"open", path.c_str(), nullptr, nullptr, SW_SHOWNORMAL);
}

API void desktop_show_message(const char *title, const char *message) {
  auto t = wide(title), m = wide(message);
  MessageBoxW(main_window, m.c_str(), t.c_str(), MB_OK | MB_ICONINFORMATION);
}

API const char *desktop_resources_path() {
  auto directory = executable_directory();
  return directory.empty() ? nullptr : utf8(directory + L"\\resources");
}

API const char *desktop_computer_name() {
  wchar_t name[MAX_COMPUTERNAME_LENGTH + 1];
  DWORD length = ARRAYSIZE(name);
  return GetComputerNameW(name, &length) ? utf8(std::wstring(name, length)) : nullptr;
}

namespace notifications {
void shutdown();
}

API void desktop_tray_dispose() {
  notifications::shutdown();
  Shell_NotifyIconW(NIM_DELETE, &icon);
  tray_present = false;
  if (main_window) RemoveWindowSubclass(main_window, main_proc, 1);
  if (tray_window) DestroyWindow(tray_window);
  if (icon.hIcon) DestroyIcon(icon.hIcon);
  if (large_icon) DestroyIcon(large_icon);
  icon.hIcon = large_icon = nullptr;
  tray_window = main_window = nullptr;
  on_open = on_quit = nullptr;
  log_line("[desktop] tray-disposed clean-exit\n");
}

// ---------------------------------------------------------------------------
// System notifications (Windows Toast adapter).
//
// macOS parity lives in projects/my-agent-runner-macos/native/desktop_shell.m.
// Windows has no per-app permission prompt, so these entry points map onto the
// Windows model instead of copying UNUserNotificationCenter:
//   * the installer registers the AppUserModelId under
//     HKCU\Software\Classes\AppUserModelId\<aumid> with DisplayName, IconUri and
//     ShowInSettings; an app without that registration reports "unavailable"
//     instead of pretending the user denied it;
//   * "permission" is the ToastNotifier setting the user owns in
//     Settings > System > Notifications, so "requesting" only re-reads it;
//   * a delivered Toast carries its Thread id in the launch arguments, and
//     selecting it brings the existing window forward and reports the Thread.
// WinRT object lifetimes live on one MTA worker thread so the Jolt caller never
// blocks and the Activated handler is never delivered to an unpumped STA.
// ---------------------------------------------------------------------------
namespace notifications {

using permission_callback = void(__cdecl *)(int);
using activation_callback = void(__cdecl *)(const char *thread_id);
using toast = winrt::Windows::UI::Notifications::ToastNotification;

constexpr wchar_t toast_group[] = L"my-agent-runner";
constexpr wchar_t notification_settings_uri[] = L"ms-settings:notifications";
constexpr wchar_t test_permission_variable[] =
    L"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION";
constexpr long element_not_found = static_cast<long>(0x80070490u);

// The macOS host projects authorization as 1/2/3 and reserves 0 for "this host
// cannot deliver notifications", so the shared Clojure side keeps one mapping.
enum permission_value {
  permission_unavailable = 0,
  permission_not_determined = 1,
  permission_denied = 2,
  permission_granted = 3
};

enum class job_kind { refresh, show, stop };

struct job {
  job_kind kind = job_kind::refresh;
  std::wstring title;
  std::wstring body;
  std::wstring thread_id;
  std::wstring identity;
};

// A Toast must stay referenced while the user can still select it: dropping the
// object drops its Activated handler. Selection replaces same-Turn notifications,
// so the bound only guards against unbounded growth.
struct live_toasts {
  std::deque<std::pair<std::wstring, toast>> items;

  void keep(const std::wstring &key, const toast &notification) {
    for (auto item = items.begin(); item != items.end(); ++item) {
      if (item->first == key) {
        items.erase(item);
        break;
      }
    }
    items.emplace_back(key, notification);
    while (items.size() > 16) items.pop_front();
  }
};

static std::mutex queue_mutex;
static std::condition_variable queue_ready;
static std::deque<job> queue;
// The worker is detached and reports completion through worker_finished. A
// joinable std::thread in static storage terminates the process (~thread) if
// anything exits without disposing the shell, which would turn an orderly exit
// into a crash.
static std::condition_variable worker_finished;
static bool worker_running;
static bool worker_done = true;
static permission_callback on_permission;
static activation_callback on_activation;
static std::atomic<int> permission{permission_unavailable};
static std::mutex state_mutex;
static std::wstring last_thread_id;  // test hook: last delivered Thread
static unsigned long unkeyed_toasts;

static std::wstring escape(const std::wstring &text) {
  std::wstring result;
  result.reserve(text.size());
  for (wchar_t character : text) {
    switch (character) {
    case L'&': result += L"&amp;"; break;
    case L'<': result += L"&lt;"; break;
    case L'>': result += L"&gt;"; break;
    case L'"': result += L"&quot;"; break;
    case L'\'': result += L"&apos;"; break;
    default: result += character;
    }
  }
  return result;
}

// Windows caps a Tag at 16 characters, so an arbitrary Thread/Turn identity is
// folded into a stable hash. Replacing a Tag replaces that Turn's earlier Toast,
// which is the macOS request-identifier behaviour.
static std::wstring tag_for(const std::wstring &identity) {
  uint64_t hash = 1469598103934665603ULL;
  for (wchar_t character : identity) {
    hash ^= static_cast<uint64_t>(character);
    hash *= 1099511628211ULL;
  }
  wchar_t buffer[17]{};
  swprintf_s(buffer, L"%016llx", static_cast<unsigned long long>(hash));
  return buffer;
}

// activationType=foreground keeps selection in this process. launch carries the
// Thread id for a future out-of-process activator; the Activated handler bound in
// deliver() is what reports the Thread today.
static std::wstring toast_xml(const job &work) {
  return L"<toast activationType=\"foreground\" launch=\"" + escape(work.thread_id) +
         L"\"><visual><binding template=\"ToastGeneric\"><text>" + escape(work.title) +
         L"</text><text>" + escape(work.body) + L"</text></binding></visual></toast>";
}

// Tests must not depend on the user's notification settings or pop real toasts,
// so the harness pins the host state through the environment like macOS does.
static bool test_override(std::wstring *mode) {
  wchar_t buffer[64]{};
  DWORD length = GetEnvironmentVariableW(test_permission_variable, buffer, 64);
  if (!length || length >= 64) return false;
  *mode = std::wstring(buffer, length);
  return true;
}

// A newly installed sender has no per-app Windows notification setting until it
// delivers its first Toast. CreateToastNotifier succeeds in that state, but the
// Setting getter returns ERROR_NOT_FOUND. That means no user denial exists yet,
// not that the installed AUMID is unavailable; allowing the first delivery lets
// Windows create the sender setting that later probes can read.
static int probe_permission() {
  std::wstring mode;
  if (test_override(&mode)) {
    if (mode == L"granted") return permission_granted;
    if (mode == L"denied") return permission_denied;
    return permission_not_determined;
  }
  winrt::Windows::UI::Notifications::ToastNotifier notifier{nullptr};
  try {
    notifier =
        winrt::Windows::UI::Notifications::ToastNotificationManager::CreateToastNotifier(
            winrt::hstring(app_user_model_id));
  } catch (winrt::hresult_error const &error) {
    if (error.code().value == element_not_found) {
      log_line("[desktop] notifications aumid-registered=0\n");
    } else {
      log_value("[desktop] notifications probe-failed hresult=", error.code().value);
    }
    return permission_unavailable;
  }
  try {
    switch (notifier.Setting()) {
    case winrt::Windows::UI::Notifications::NotificationSetting::Enabled:
      return permission_granted;
    case winrt::Windows::UI::Notifications::NotificationSetting::DisabledForApplication:
    case winrt::Windows::UI::Notifications::NotificationSetting::DisabledForUser:
    case winrt::Windows::UI::Notifications::NotificationSetting::DisabledByGroupPolicy:
      return permission_denied;
    default:
      return permission_unavailable;
    }
  } catch (winrt::hresult_error const &error) {
    if (error.code().value == element_not_found) {
      log_line("[desktop] notifications sender-settings=absent permission=granted\n");
      return permission_granted;
    }
    log_value("[desktop] notifications setting-failed hresult=", error.code().value);
    return permission_unavailable;
  }
}

// The macOS host suppresses delivery while its window is visible and active;
// the Windows equivalent is a visible window owned by a foreground process.
// Tests cannot take the real foreground, so the harness pins the window state
// through the same environment override and the visible flag decides (which is
// how the macOS suite drives runner_is_foreground too).
static bool runner_foreground() {
  if (!main_window || !IsWindowVisible(main_window)) return false;
  std::wstring mode;
  if (test_override(&mode)) return true;
  HWND active = GetForegroundWindow();
  if (!active) return false;
  DWORD process_id = 0;
  GetWindowThreadProcessId(active, &process_id);
  return process_id == GetCurrentProcessId();
}

static void publish(int value) {
  permission = value;
  permission_callback callback;
  {
    std::lock_guard<std::mutex> lock(queue_mutex);
    callback = on_permission;
  }
  if (callback) callback(value);
}

static void activate(const std::wstring &thread_id) {
  {
    std::lock_guard<std::mutex> lock(state_mutex);
    last_thread_id = thread_id;
  }
  // Windows does not foreground the app for an in-process Toast activation the
  // way macOS activates the bundle, so raise the existing window from here.
  if (!notification_thread_message) {
    notification_thread_message = RegisterWindowMessageW(L"MyAgentRunner.NotificationThread");
  }
  HWND target = tray_window ? tray_window : main_window;
  if (target) PostMessageW(target, notification_thread_message, 0, 0);
  activation_callback callback;
  {
    std::lock_guard<std::mutex> lock(queue_mutex);
    callback = on_activation;
  }
  if (callback) callback(utf8(thread_id));
}

static void deliver(live_toasts &live, const job &work) {
  std::wstring mode;
  if (test_override(&mode)) {
    std::lock_guard<std::mutex> lock(state_mutex);
    last_thread_id = work.thread_id;
    return;
  }
  try {
    winrt::Windows::Data::Xml::Dom::XmlDocument document;
    document.LoadXml(winrt::hstring(toast_xml(work)));
    toast notification(document);
    std::wstring key;
    if (work.identity.empty()) {
      key = L"toast-" + std::to_wstring(++unkeyed_toasts);
    } else {
      key = tag_for(work.identity);
      notification.Tag(winrt::hstring(key));
      notification.Group(winrt::hstring(toast_group));
    }
    const std::wstring thread_id = work.thread_id;
    notification.Activated([thread_id](toast const &,
                                       winrt::Windows::Foundation::IInspectable const &) {
      activate(thread_id);
    });
    live.keep(key, notification);
    winrt::Windows::UI::Notifications::ToastNotificationManager::CreateToastNotifier(
        winrt::hstring(app_user_model_id))
        .Show(notification);
  } catch (winrt::hresult_error const &error) {
    log_value("[desktop] notifications delivery-failed hresult=", error.code().value);
  }
}

static void drain() {
  live_toasts live;
  for (;;) {
    job work;
    {
      std::unique_lock<std::mutex> lock(queue_mutex);
      queue_ready.wait(lock, [] { return !queue.empty(); });
      work = std::move(queue.front());
      queue.pop_front();
    }
    if (work.kind == job_kind::stop) break;
    if (work.kind == job_kind::refresh) {
      publish(probe_permission());
      continue;
    }
    deliver(live, work);
  }
  live.items.clear();
  try {
    winrt::uninit_apartment();
  } catch (winrt::hresult_error const &) {
    // The apartment may already be gone during process teardown.
  }
  {
    std::lock_guard<std::mutex> lock(queue_mutex);
    worker_done = true;
  }
  worker_finished.notify_all();
}

static bool enqueue(job work) {
  std::lock_guard<std::mutex> lock(queue_mutex);
  if (!worker_running) return false;
  queue.push_back(std::move(work));
  queue_ready.notify_one();
  return true;
}

static void start(permission_callback permission_sink, activation_callback activation_sink) {
  bool spawn = false;
  {
    std::lock_guard<std::mutex> lock(queue_mutex);
    on_permission = permission_sink;
    on_activation = activation_sink;
    job refresh;
    queue.push_back(std::move(refresh));
    queue_ready.notify_one();
    spawn = !worker_running;
    if (spawn) {
      worker_running = true;
      worker_done = false;
    }
  }
  if (!spawn) return;
  try {
    std::thread([] {
      try {
        winrt::init_apartment(winrt::apartment_type::multi_threaded);
      } catch (winrt::hresult_error const &error) {
        log_value("[desktop] notifications apartment-failed hresult=", error.code().value);
      }
      drain();
    }).detach();
  } catch (const std::system_error &) {
    // Without a worker the adapter stays unavailable rather than reporting
    // granted while dropping every notification.
    std::lock_guard<std::mutex> lock(queue_mutex);
    worker_running = false;
    worker_done = true;
    worker_finished.notify_all();
    log_line("[desktop] notifications worker-unavailable\n");
  }
}

void refresh() {
  job work;
  enqueue(std::move(work));
}

void shutdown() {
  std::unique_lock<std::mutex> lock(queue_mutex);
  if (!worker_running) return;
  job stop;
  stop.kind = job_kind::stop;
  queue.push_back(std::move(stop));
  queue_ready.notify_one();
  worker_finished.wait(lock, [] { return worker_done; });
  worker_running = false;
  on_permission = nullptr;
  on_activation = nullptr;
  permission = permission_unavailable;
}

static int show(const char *title, const char *message, const char *thread_id,
                const char *identifier) {
  if (!title || !thread_id) return 0;
  if (permission != permission_granted) return 0;
  if (runner_foreground()) return 0;
  job work;
  work.kind = job_kind::show;
  work.title = wide(title);
  work.body = wide(message);
  work.thread_id = wide(thread_id);
  work.identity = wide(identifier);
  if (work.thread_id.empty()) return 0;
  return enqueue(std::move(work)) ? 1 : 0;
}

}  // namespace notifications

API void desktop_notifications_init(notifications::permission_callback permission_sink,
                                    notifications::activation_callback activation_sink) {
  notifications::start(permission_sink, activation_sink);
}

API void desktop_request_notification_permission() {
  // Windows owns the decision in Settings > System > Notifications and offers no
  // per-app prompt, so asking the user means re-reading that state.
  notifications::refresh();
}

API int desktop_open_notification_settings() {
  auto result = reinterpret_cast<INT_PTR>(ShellExecuteW(
      main_window, L"open", notifications::notification_settings_uri, nullptr, nullptr,
      SW_SHOWNORMAL));
  return result > 32 ? 1 : 0;
}

API int desktop_show_notification(const char *title, const char *message,
                                  const char *thread_id, const char *identifier) {
  return notifications::show(title, message, thread_id, identifier);
}

// Test hooks mirroring the macOS host so the native suite can assert delivery
// identity and activation without showing a real Toast.
API const char *desktop_test_last_notification_thread_id() {
  std::lock_guard<std::mutex> lock(notifications::state_mutex);
  return notifications::last_thread_id.empty()
             ? nullptr
             : utf8(notifications::last_thread_id);
}

API void desktop_test_activate_notification() {
  std::wstring thread_id;
  {
    std::lock_guard<std::mutex> lock(notifications::state_mutex);
    thread_id = notifications::last_thread_id;
  }
  if (!thread_id.empty()) notifications::activate(thread_id);
}

// ---------------------------------------------------------------------------
// Hidden HTML -> PNG snapshot (render_media "html" machine tool).
// WebView2 port of the macOS WKWebView path; spike evidence:
// .runtime/spikes/html-snapshot-windows/README.md
// ---------------------------------------------------------------------------
namespace html_snapshot {

static thread_local std::string last_error;

static const char *fail(const std::string &message) {
  last_error = message;
  return last_error.c_str();
}

// Pump this thread's message queue until the event is signaled or the deadline
// passes. WebView2 completion handlers arrive as queued messages.
static bool pump_until(HANDLE event, DWORD timeout_ms) {
  ULONGLONG start = GetTickCount64();
  for (;;) {
    DWORD wait = MsgWaitForMultipleObjects(1, &event, FALSE, 100, QS_ALLINPUT);
    if (wait == WAIT_OBJECT_0) return true;
    if (wait == WAIT_FAILED) return false;
    MSG msg{};
    while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
      TranslateMessage(&msg);
      DispatchMessageW(&msg);
    }
    if (GetTickCount64() - start > timeout_ms) return false;
  }
}

static void pump_for(DWORD duration_ms) {
  ULONGLONG start = GetTickCount64();
  MSG msg{};
  while (GetTickCount64() - start < duration_ms) {
    while (PeekMessageW(&msg, nullptr, 0, 0, PM_REMOVE)) {
      TranslateMessage(&msg);
      DispatchMessageW(&msg);
    }
    Sleep(10);
  }
}

struct wait_gate {
  HANDLE event;
  HRESULT hr = E_FAIL;
  wait_gate() : event(CreateEventW(nullptr, TRUE, FALSE, nullptr)) {}
  ~wait_gate() { if (event) CloseHandle(event); }
};

struct controller_guard {
  ICoreWebView2Controller *controller = nullptr;
  ~controller_guard() {
    if (controller) {
      controller->Close();
      controller->Release();
    }
  }
};

static HWND create_host_window() {
  static const wchar_t *class_name = L"MyAgentHtmlSnapshotHost";
  HINSTANCE instance = GetModuleHandleW(nullptr);
  WNDCLASSW wc{};
  if (!GetClassInfoW(instance, class_name, &wc)) {
    wc.lpfnWndProc = DefWindowProcW;
    wc.hInstance = instance;
    wc.lpszClassName = class_name;
    RegisterClassW(&wc);
  }
  // Popup far offscreen, never shown: the controller renders into it without
  // any visible window (spike sampled zero visible frames).
  return CreateWindowExW(0, class_name, L"", WS_POPUP,
                         -30000, -30000, 16, 16,
                         nullptr, nullptr, instance, nullptr);
}

static std::wstring percent_encode_utf8(const std::string &text) {
  std::wstring result;
  static const wchar_t *hex = L"0123456789ABCDEF";
  for (unsigned char c : text) {
    if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') ||
        (c >= '0' && c <= '9') || c == '-' || c == '_' || c == '.' || c == '~') {
      result.push_back(static_cast<wchar_t>(c));
    } else {
      result.push_back(L'%');
      result.push_back(hex[c >> 4]);
      result.push_back(hex[c & 0xF]);
    }
  }
  return result;
}

// ExecuteScript is async; run one round and wait with the message pump.
static HRESULT run_script(ICoreWebView2 *core, const wchar_t *js,
                          std::wstring &result, DWORD timeout_ms) {
  wait_gate gate;
  std::wstring captured;
  auto handler = Microsoft::WRL::Callback<ICoreWebView2ExecuteScriptCompletedHandler>(
      [&](HRESULT hr, LPCWSTR json) -> HRESULT {
        gate.hr = hr;
        if (SUCCEEDED(hr) && json) captured = json;
        SetEvent(gate.event);
        return S_OK;
      });
  HRESULT invoke = core->ExecuteScript(js, handler.Get());
  if (FAILED(invoke)) return invoke;
  if (!pump_until(gate.event, timeout_ms)) return HRESULT_FROM_WIN32(ERROR_TIMEOUT);
  result = captured;
  return gate.hr;
}

static const char *render_locked(HWND host,
                                 const std::wstring &html_path,
                                 const std::wstring &png_path,
                                 int width, int height, double scale,
                                 int extra_delay_ms) {
  constexpr DWORD timeout_ms = 30000;
  Microsoft::WRL::ComPtr<ICoreWebView2Environment> environment;
  Microsoft::WRL::ComPtr<ICoreWebView2> core;
  controller_guard controller;

  log_line("html-snapshot: render begin\n");
  wait_gate env_gate;
  auto options = Microsoft::WRL::Make<CoreWebView2EnvironmentOptions>();
  auto profile = app_directory() + L"\\WebView2\\snapshots";
  HRESULT started = CreateCoreWebView2EnvironmentWithOptions(
      nullptr, profile.c_str(), options.Get(),
      Microsoft::WRL::Callback<ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler>(
          [&](HRESULT hr, ICoreWebView2Environment *env) -> HRESULT {
            env_gate.hr = hr;
            if (SUCCEEDED(hr) && env) environment = env;
            SetEvent(env_gate.event);
            return S_OK;
          }).Get());
  if (FAILED(started) || !pump_until(env_gate.event, timeout_ms) ||
      FAILED(env_gate.hr) || !environment) {
    return fail("WebView2 environment could not be created (is the WebView2 Runtime installed?)");
  }

  log_line("html-snapshot: environment ready\n");
  wait_gate controller_gate;
  log_line("html-snapshot: creating controller\n");
  started = environment->CreateCoreWebView2Controller(
      host,
      Microsoft::WRL::Callback<ICoreWebView2CreateCoreWebView2ControllerCompletedHandler>(
          [&](HRESULT hr, ICoreWebView2Controller *created) -> HRESULT {
            log_line("html-snapshot: controller callback\n");
            controller_gate.hr = hr;
            // The callback's controller pointer is only borrowed: AddRef to
            // keep it alive past the callback (paired with Release in the
            // guard).
            if (SUCCEEDED(hr) && created) {
              created->AddRef();
              controller.controller = created;
            }
            SetEvent(controller_gate.event);
            return S_OK;
          }).Get());
  log_line("html-snapshot: controller create called, pumping\n");
  bool pumped = !FAILED(started) && pump_until(controller_gate.event, timeout_ms);
  log_line("html-snapshot: controller pump done\n");
  if (FAILED(started) || !pumped ||
      FAILED(controller_gate.hr) || !controller.controller) {
    return fail("WebView2 controller could not be created");
  }
  log_line("html-snapshot: getting core webview\n");
  if (FAILED(controller.controller->get_CoreWebView2(&core)) || !core) {
    return fail("WebView2 controller could not be created");
  }

  // Deterministic pixel math independent of monitor DPI: raw-pixel bounds at
  // the requested rasterization scale (spike: DPR stays 1, output is exact).
  log_line("html-snapshot: controller ready\n");
  Microsoft::WRL::ComPtr<ICoreWebView2Controller3> controller3;
  if (SUCCEEDED(controller.controller->QueryInterface(IID_PPV_ARGS(&controller3))) && controller3) {
    controller3->put_ShouldDetectMonitorScaleChanges(FALSE);
    controller3->put_BoundsMode(COREWEBVIEW2_BOUNDS_MODE_USE_RAW_PIXELS);
    controller3->put_RasterizationScale(scale);
  }
  RECT bounds{0, 0,
              static_cast<LONG>(std::llround(width * scale)),
              static_cast<LONG>(std::llround(height * scale))};
  controller.controller->put_Bounds(bounds);
  controller.controller->put_IsVisible(TRUE);

  // Load through a virtual HTTPS origin so sibling images/CSS/fonts load
  // without file-origin restrictions.
  Microsoft::WRL::ComPtr<ICoreWebView2_3> core3;
  std::wstring directory;
  std::wstring filename = html_path;
  {
    size_t slash = html_path.find_last_of(L"\\/");
    directory = slash == std::wstring::npos ? L"." : html_path.substr(0, slash);
    if (slash != std::wstring::npos) filename = html_path.substr(slash + 1);
    if (FAILED(core->QueryInterface(IID_PPV_ARGS(&core3))) || !core3 ||
        FAILED(core3->SetVirtualHostNameToFolderMapping(
            L"app.local", directory.c_str(),
            COREWEBVIEW2_HOST_RESOURCE_ACCESS_KIND_ALLOW))) {
      return fail("WebView2 virtual host mapping is unavailable");
    }
  }
  std::wstring url = L"https://app.local/" + percent_encode_utf8(utf8(filename));

  wait_gate nav_gate;
  COREWEBVIEW2_WEB_ERROR_STATUS web_error = COREWEBVIEW2_WEB_ERROR_STATUS_UNKNOWN;
  EventRegistrationToken nav_token{};
  core->add_NavigationCompleted(
      Microsoft::WRL::Callback<ICoreWebView2NavigationCompletedEventHandler>(
          [&](ICoreWebView2 *, ICoreWebView2NavigationCompletedEventArgs *args) -> HRESULT {
            BOOL success = FALSE;
            args->get_IsSuccess(&success);
            if (success) {
              nav_gate.hr = S_OK;
            } else {
              args->get_WebErrorStatus(&web_error);
              nav_gate.hr = E_FAIL;
            }
            SetEvent(nav_gate.event);
            return S_OK;
          }).Get(),
      &nav_token);
  log_line("html-snapshot: navigating\n");
  core->Navigate(url.c_str());
  if (!pump_until(nav_gate.event, timeout_ms) || FAILED(nav_gate.hr)) {
    return fail("HTML navigation failed (WebErrorStatus " + std::to_string(web_error) + ")");
  }

  // NavigationCompleted fires before images/fonts settle, and ExecuteScript
  // does not await JS promises, so poll a synchronous readiness expression.
  {
    static const wchar_t *ready_js =
        L"document.readyState === 'complete'"
        L" && (document.fonts ? document.fonts.status === 'loaded' : true)"
        L" && Array.from(document.images).every(i => i.complete)";
    ULONGLONG start = GetTickCount64();
    bool ready = false;
    while (GetTickCount64() - start < timeout_ms) {
      std::wstring result;
      if (SUCCEEDED(run_script(core.Get(), ready_js, result, timeout_ms)) && result == L"true") {
        ready = true;
        break;
      }
      pump_for(50);
    }
    if (!ready) {
      return fail("HTML snapshot timed out waiting for the page to become ready");
    }
    // Two animation frames so the first real paint has happened (best effort:
    // a stalled page still captures below).
    std::wstring ignored;
    run_script(core.Get(),
               L"window.__snapshotPainted=false;"
               L"requestAnimationFrame(() => requestAnimationFrame(() => window.__snapshotPainted=true))",
               ignored, timeout_ms);
    while (GetTickCount64() - start < timeout_ms) {
      std::wstring result;
      if (SUCCEEDED(run_script(core.Get(), L"window.__snapshotPainted === true", result, timeout_ms)) &&
          result == L"true") {
        break;
      }
      pump_for(25);
    }
  }

  log_line("html-snapshot: page ready\n");
  if (extra_delay_ms > 0) {
    pump_for(static_cast<DWORD>(extra_delay_ms));
  }

  Microsoft::WRL::ComPtr<IStream> stream;
  if (FAILED(SHCreateStreamOnFileEx(png_path.c_str(), STGM_CREATE | STGM_WRITE,
                                    FILE_ATTRIBUTE_NORMAL, TRUE, nullptr, &stream))) {
    return fail("HTML snapshot output file could not be created");
  }
  wait_gate capture_gate;
  core->CapturePreview(
      COREWEBVIEW2_CAPTURE_PREVIEW_IMAGE_FORMAT_PNG, stream.Get(),
      Microsoft::WRL::Callback<ICoreWebView2CapturePreviewCompletedHandler>(
          [&](HRESULT hr) -> HRESULT {
            capture_gate.hr = hr;
            SetEvent(capture_gate.event);
            return S_OK;
          }).Get());
  if (!pump_until(capture_gate.event, timeout_ms) || FAILED(capture_gate.hr)) {
    return fail("HTML snapshot capture failed");
  }
  log_line("html-snapshot: captured\n");
  return nullptr;
}

static const char *render(const std::wstring &html_path, const std::wstring &png_path,
                          int width, int height, double scale, int extra_delay_ms) {
  HRESULT com = CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
  if (com == RPC_E_CHANGED_MODE) {
    return fail("HTML snapshot requires an STA worker thread");
  }
  HWND host = create_host_window();
  const char *outcome = host
      ? render_locked(host, html_path, png_path, width, height, scale, extra_delay_ms)
      : fail("HTML snapshot host window could not be created");
  if (host) DestroyWindow(host);
  if (SUCCEEDED(com)) CoUninitialize();
  return outcome;
}

} // namespace html_snapshot

// SEH boundary: converts hard crashes (AV etc.) into an error string so the
// Jolt host sees a tool error instead of dying. Kept free of C++ locals with
// destructors so __try is legal under /EHsc.
static const char *render_guarded(const std::wstring &html,
                                  const std::wstring &png,
                                  int width, int height, double scale,
                                  int extra_delay_ms) {
  __try {
    return html_snapshot::render(html, png, width, height, scale, extra_delay_ms);
  } __except (GetExceptionCode() == EXCEPTION_ACCESS_VIOLATION
                  ? EXCEPTION_EXECUTE_HANDLER
                  : EXCEPTION_CONTINUE_SEARCH) {
    return "HTML snapshot crashed with an access violation";
  }
}

API const char *desktop_render_html_snapshot(const char *html_path,
                                             const char *png_path,
                                             int width,
                                             int height,
                                             double scale,
                                             int extra_delay_ms) {
  if (!html_path || !png_path) return "html_path and png_path are required";
  if (width <= 0 || height <= 0 || width > 8192 || height > 8192) {
    return "width and height must be within 1..8192 points";
  }
  if (!(scale > 0) || scale > 4.0) return "scale must be within (0, 4]";
  if (extra_delay_ms < 0 || extra_delay_ms > 60000) {
    return "extra_delay_ms must be within 0..60000";
  }
  std::wstring html = wide(html_path);
  std::wstring png = wide(png_path);
  if (html.empty() || png.empty()) return "html_path and png_path must be valid UTF-8";
  if (GetFileAttributesW(html.c_str()) == INVALID_FILE_ATTRIBUTES) {
    return "HTML file does not exist";
  }
  return render_guarded(html, png, width, height, scale, extra_delay_ms);
}
