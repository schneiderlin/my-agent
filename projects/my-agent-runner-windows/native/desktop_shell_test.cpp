// Native capability suite for the Windows desktop shell notification adapter.
//
// Mirrors projects/my-agent-runner-macos/native/desktop_shell_test.m: the host is
// compiled into this executable, so the suite drives the same C entry points the
// Jolt host calls and asserts what the Clojure callbacks would observe.
//
// The suite never touches the real notification platform. The
// MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION override pins the host state, and
// delivery records its Thread instead of showing a Toast.
#include <windows.h>
#include <shobjidl.h>

#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cwchar>
#include <string>

typedef void(__cdecl *desktop_callback)(void);
typedef void(__cdecl *desktop_notification_permission_callback)(int permission);
typedef void(__cdecl *desktop_notification_activation_callback)(const char *thread_id);

// The host exports these with C linkage (API is extern "C"), so the suite must
// declare them the same way.
extern "C" {
void desktop_initialize(int test);
void desktop_set_main_window(void *window);
int desktop_tray_init(desktop_callback on_open, desktop_callback on_quit);
void desktop_tray_dispose(void);
void desktop_notifications_init(desktop_notification_permission_callback on_permission,
                                desktop_notification_activation_callback on_activation);
void desktop_request_notification_permission(void);
int desktop_show_notification(const char *title, const char *message,
                              const char *thread_id, const char *identifier);
const char *desktop_test_last_notification_thread_id(void);
void desktop_test_activate_notification(void);
}

static std::atomic<int> observed_permission{-1};
static std::string activated_thread_id;

static void permission_changed(int permission) {
  observed_permission = permission;
}

static void notification_activated(const char *thread_id) {
  activated_thread_id = thread_id == nullptr ? "" : thread_id;
}

static void require(bool condition, const char *message) {
  if (!condition) {
    std::printf("FAILED: %s\n", message);
    std::exit(1);
  }
  std::printf("ok: %s\n", message);
}

static void set_test_permission(const wchar_t *value) {
  _wputenv_s(L"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION", value);
}

// The host publishes permission from its own thread, so the suite waits for the
// callback instead of assuming it ran before the call returned.
static int await_permission(int expected) {
  for (int attempt = 0; attempt < 500 && observed_permission != expected; ++attempt) {
    Sleep(10);
  }
  return observed_permission;
}

static LRESULT CALLBACK test_window_proc(HWND window, UINT message, WPARAM wparam,
                                         LPARAM lparam) {
  return DefWindowProcW(window, message, wparam, lparam);
}

static HWND create_hidden_window() {
  static const wchar_t *class_name = L"MyAgentRunnerDesktopShellTest";
  HINSTANCE instance = GetModuleHandleW(nullptr);
  WNDCLASSW window_class{};
  window_class.lpfnWndProc = test_window_proc;
  window_class.hInstance = instance;
  window_class.lpszClassName = class_name;
  RegisterClassW(&window_class);
  return CreateWindowExW(0, class_name, L"My Agent Runner test", WS_OVERLAPPEDWINDOW,
                         CW_USEDEFAULT, CW_USEDEFAULT, 640, 480, nullptr, nullptr,
                         instance, nullptr);
}

// Notification activation raises the window through a posted message, which only
// runs while this thread pumps its queue.
static void pump_until_visible(HWND window) {
  for (int attempt = 0; attempt < 200; ++attempt) {
    MSG message{};
    while (PeekMessageW(&message, nullptr, 0, 0, PM_REMOVE)) {
      TranslateMessage(&message);
      DispatchMessageW(&message);
    }
    if (IsWindowVisible(window)) return;
    Sleep(10);
  }
}

int main() {
  // Output must survive a crash and a redirected stdout, so keep it unbuffered.
  std::setvbuf(stdout, nullptr, _IONBF, 0);

  // Production calls this before constructing WebView. Keep the same ordering:
  // Windows requires an explicit process AUMID before an unpackaged app shows UI.
  desktop_initialize(1);
  PWSTR process_app_id = nullptr;
  HRESULT app_id_result = GetCurrentProcessExplicitAppUserModelID(&process_app_id);
  require(SUCCEEDED(app_id_result) && process_app_id != nullptr &&
              std::wcscmp(process_app_id, L"com.zihao.my-agent-runner") == 0,
          "startup assigns the Runner AppUserModelID to the native process");
  CoTaskMemFree(process_app_id);

  HWND window = create_hidden_window();
  require(window != nullptr, "suite creates a host window");
  desktop_set_main_window(window);

  set_test_permission(L"granted");
  desktop_notifications_init(permission_changed, notification_activated);
  require(await_permission(3) == 3, "granted permission is projected to the host");

  require(desktop_show_notification("Build complete", "Ready to review", "thread-42",
                                    "thread-42:7") == 1,
          "hidden Runner delivers an authorized notification");
  const char *delivered = desktop_test_last_notification_thread_id();
  require(delivered != nullptr && std::strcmp(delivered, "thread-42") == 0,
          "delivered notification keeps its Thread identity");

  desktop_test_activate_notification();
  require(activated_thread_id == "thread-42",
          "activation reports the Thread to the host");
  pump_until_visible(window);
  require(IsWindowVisible(window), "activation raises the existing window");

  require(desktop_show_notification("Visible", "No alert", "thread-visible",
                                    "thread-visible:1") == 0,
          "a visible Runner suppresses its own notification");
  ShowWindow(window, SW_HIDE);
  require(desktop_show_notification("Hidden", "Alert", "thread-hidden",
                                    "thread-hidden:1") == 1,
          "hiding the window allows delivery again");

  require(desktop_show_notification("No thread", "body", nullptr, "x:1") == 0,
          "a notification without a Thread is rejected");
  require(desktop_show_notification(nullptr, "body", "thread-9", "thread-9:1") == 0,
          "a notification without a title is rejected");

  observed_permission = -1;
  set_test_permission(L"denied");
  desktop_request_notification_permission();
  require(await_permission(2) == 2, "a request reflects denied permission");
  require(desktop_show_notification("Denied", "body", "thread-denied",
                                    "thread-denied:1") == 0,
          "denied permission blocks delivery");

  observed_permission = -1;
  set_test_permission(L"undetermined");
  desktop_request_notification_permission();
  require(await_permission(1) == 1,
          "an unresolved permission is reported as not determined");
  require(desktop_show_notification("Pending", "body", "thread-pending",
                                    "thread-pending:1") == 0,
          "not-determined permission blocks delivery");

  desktop_tray_dispose();
  require(desktop_show_notification("Stopped", "body", "thread-stopped",
                                    "thread-stopped:1") == 0,
          "dispose stops the notification adapter");

  observed_permission = -1;
  set_test_permission(L"granted");
  desktop_notifications_init(permission_changed, notification_activated);
  require(await_permission(3) == 3, "re-initialization re-projects permission");
  require(desktop_show_notification("Re-armed", "body", "thread-rearmed",
                                    "thread-rearmed:1") == 1,
          "re-initialization re-arms delivery");

  desktop_tray_dispose();
  DestroyWindow(window);
  std::printf("desktop shell notification suite passed\n");
  return 0;
}
