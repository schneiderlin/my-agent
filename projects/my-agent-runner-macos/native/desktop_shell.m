#import <Cocoa/Cocoa.h>
#import <UserNotifications/UserNotifications.h>
#import <WebKit/WebKit.h>
#import <objc/runtime.h>

typedef void (*desktop_callback)(void);
typedef void (*desktop_notification_permission_callback)(int permission);
typedef void (*desktop_notification_activation_callback)(const char *thread_id);

void desktop_show_main_window(void);
void desktop_refresh_notification_permission(void);
static NSString *pending_backup;
static desktop_callback backup_open;

@interface MyAgentApplicationDelegate : NSObject <NSApplicationDelegate>
@property(nonatomic, strong) id previousDelegate;
@end

@implementation MyAgentApplicationDelegate
- (BOOL)application:(NSApplication *)sender openFile:(NSString *)path {
  (void)sender;
  if (backup_open == NULL || ![path.pathExtension.lowercaseString isEqualToString:@"mabackup"]) return NO;
  pending_backup = [path copy];
  backup_open();
  return YES;
}

- (BOOL)applicationShouldHandleReopen:(NSApplication *)sender
                    hasVisibleWindows:(BOOL)hasVisibleWindows {
  (void)sender;
  (void)hasVisibleWindows;
  desktop_show_main_window();
  return YES;
}

- (BOOL)applicationShouldTerminateAfterLastWindowClosed:(NSApplication *)sender {
  (void)sender;
  return NO;
}

- (void)applicationDidBecomeActive:(NSNotification *)notification {
  if ([self.previousDelegate respondsToSelector:@selector(applicationDidBecomeActive:)]) {
    [self.previousDelegate applicationDidBecomeActive:notification];
  }
  desktop_refresh_notification_permission();
}

- (BOOL)respondsToSelector:(SEL)selector {
  return [super respondsToSelector:selector] ||
      [self.previousDelegate respondsToSelector:selector];
}

- (id)forwardingTargetForSelector:(SEL)selector {
  if ([self.previousDelegate respondsToSelector:selector]) {
    return self.previousDelegate;
  }
  return [super forwardingTargetForSelector:selector];
}
@end

static desktop_callback extensions_callback;
static NSMenuItem *extensions_item;

@interface MyAgentTrayTarget : NSObject
@property(nonatomic, assign) desktop_callback openCallback;
@property(nonatomic, assign) desktop_callback quitCallback;
- (void)openWindow:(id)sender;
- (void)quitApplication:(id)sender;
@end

@implementation MyAgentTrayTarget
- (void)manageExtensions:(id)sender {
  (void)sender;
  if (extensions_callback) extensions_callback();
}

- (void)openWindow:(id)sender {
  (void)sender;
  if (self.openCallback != NULL) {
    self.openCallback();
  }
}

- (void)quitApplication:(id)sender {
  (void)sender;
  if (self.quitCallback != NULL) {
    self.quitCallback();
  }
}
@end

@interface MyAgentWindowDelegate : NSObject <NSWindowDelegate>
@end

@implementation MyAgentWindowDelegate
- (BOOL)windowShouldClose:(NSWindow *)sender {
  [sender orderOut:nil];
  return NO;
}
@end

static NSMutableSet<NSWindow *> *auxiliary_windows = nil;
static const void *auxiliary_window_delegate_key =
    &auxiliary_window_delegate_key;

@interface MyAgentAuxiliaryWindowDelegate : NSObject <NSWindowDelegate>
@end

@implementation MyAgentAuxiliaryWindowDelegate
- (void)windowWillClose:(NSNotification *)notification {
  [auxiliary_windows removeObject:notification.object];
}
@end

@interface MyAgentNotificationDelegate : NSObject <UNUserNotificationCenterDelegate>
@property(nonatomic, assign) desktop_notification_activation_callback activationCallback;
@end

@implementation MyAgentNotificationDelegate
- (void)userNotificationCenter:(UNUserNotificationCenter *)center
    didReceiveNotificationResponse:(UNNotificationResponse *)response
             withCompletionHandler:(void (^)(void))completionHandler {
  (void)center;
  NSString *thread_id = response.notification.request.content.userInfo[@"thread-id"];
  desktop_show_main_window();
  if (self.activationCallback != NULL && [thread_id isKindOfClass:[NSString class]]) {
    self.activationCallback(thread_id.UTF8String);
  }
  completionHandler();
}
@end

@interface MyAgentWebViewUIDelegate : NSObject <WKUIDelegate>
@property(nonatomic, strong) id<WKUIDelegate> previousDelegate;
@end

@implementation MyAgentWebViewUIDelegate
- (BOOL)respondsToSelector:(SEL)selector {
  return [super respondsToSelector:selector] ||
      [self.previousDelegate respondsToSelector:selector];
}

- (id)forwardingTargetForSelector:(SEL)selector {
  if ([self.previousDelegate respondsToSelector:selector]) {
    return self.previousDelegate;
  }
  return [super forwardingTargetForSelector:selector];
}

- (WKWebView *)webView:(WKWebView *)webView
    createWebViewWithConfiguration:(WKWebViewConfiguration *)configuration
               forNavigationAction:(WKNavigationAction *)navigationAction
                    windowFeatures:(WKWindowFeatures *)windowFeatures {
  (void)webView;
  (void)windowFeatures;
  if (navigationAction.targetFrame != nil || navigationAction.request.URL == nil) {
    if ([self.previousDelegate respondsToSelector:_cmd]) {
      return [self.previousDelegate webView:webView
             createWebViewWithConfiguration:configuration
                        forNavigationAction:navigationAction
                             windowFeatures:windowFeatures];
    }
    return nil;
  }

  WKWebView *child_webview =
      [[WKWebView alloc] initWithFrame:NSMakeRect(0, 0, 900, 700)
                         configuration:configuration];
  NSWindow *child_window = [[NSWindow alloc]
      initWithContentRect:NSMakeRect(0, 0, 900, 700)
                styleMask:NSWindowStyleMaskTitled |
                          NSWindowStyleMaskClosable |
                          NSWindowStyleMaskMiniaturizable |
                          NSWindowStyleMaskResizable
                  backing:NSBackingStoreBuffered
                    defer:NO];
  child_window.title = @"My Agent Runner Preview";
  child_window.releasedWhenClosed = NO;
  child_window.contentView = child_webview;
  MyAgentAuxiliaryWindowDelegate *delegate =
      [MyAgentAuxiliaryWindowDelegate new];
  child_window.delegate = delegate;
  objc_setAssociatedObject(child_window, auxiliary_window_delegate_key,
                           delegate, OBJC_ASSOCIATION_RETAIN_NONATOMIC);
  if (auxiliary_windows == nil) {
    auxiliary_windows = [NSMutableSet set];
  }
  [auxiliary_windows addObject:child_window];
  [child_window center];
  [child_window makeKeyAndOrderFront:nil];
  [child_webview loadRequest:navigationAction.request];
  return child_webview;
}

- (void)webView:(WKWebView *)webView
    runJavaScriptAlertPanelWithMessage:(NSString *)message
                      initiatedByFrame:(WKFrameInfo *)frame
                     completionHandler:(void (^)(void))completionHandler {
  (void)frame;
  NSAlert *alert = [NSAlert new];
  alert.messageText = message ?: @"";
  [alert addButtonWithTitle:@"OK"];
  if (webView.window != nil) {
    [alert beginSheetModalForWindow:webView.window
                  completionHandler:^(__unused NSModalResponse response) {
                    completionHandler();
                  }];
  } else {
    [alert runModal];
    completionHandler();
  }
}

- (void)webView:(WKWebView *)webView
    runJavaScriptConfirmPanelWithMessage:(NSString *)message
                        initiatedByFrame:(WKFrameInfo *)frame
                       completionHandler:(void (^)(BOOL result))completionHandler {
  (void)frame;
  NSAlert *alert = [NSAlert new];
  alert.messageText = message ?: @"";
  [alert addButtonWithTitle:@"OK"];
  [alert addButtonWithTitle:@"Cancel"];
  if (webView.window != nil) {
    [alert beginSheetModalForWindow:webView.window
                  completionHandler:^(NSModalResponse response) {
                    completionHandler(response == NSAlertFirstButtonReturn);
                  }];
  } else {
    completionHandler([alert runModal] == NSAlertFirstButtonReturn);
  }
}

- (void)webView:(WKWebView *)webView
    runJavaScriptTextInputPanelWithPrompt:(NSString *)prompt
                              defaultText:(NSString *)defaultText
                         initiatedByFrame:(WKFrameInfo *)frame
                        completionHandler:(void (^)(NSString * _Nullable result))completionHandler {
  (void)frame;
  NSAlert *alert = [NSAlert new];
  alert.messageText = prompt ?: @"";
  [alert addButtonWithTitle:@"OK"];
  [alert addButtonWithTitle:@"Cancel"];
  NSTextField *input = [[NSTextField alloc] initWithFrame:NSMakeRect(0, 0, 320, 24)];
  input.stringValue = defaultText ?: @"";
  alert.accessoryView = input;
  if (webView.window != nil) {
    [alert beginSheetModalForWindow:webView.window
                  completionHandler:^(NSModalResponse response) {
                    completionHandler(response == NSAlertFirstButtonReturn
                        ? input.stringValue
                        : nil);
                  }];
  } else {
    completionHandler([alert runModal] == NSAlertFirstButtonReturn
        ? input.stringValue
        : nil);
  }
}
@end

static NSStatusItem *status_item = nil;
static MyAgentTrayTarget *tray_target = nil;
static MyAgentWindowDelegate *window_delegate = nil;
static MyAgentApplicationDelegate *application_delegate = nil;
static MyAgentNotificationDelegate *notification_delegate = nil;
static MyAgentWebViewUIDelegate *webview_ui_delegate = nil;
static id previous_application_delegate = nil;
static id previous_window_delegate = nil;
static id<UNUserNotificationCenterDelegate> previous_notification_delegate = nil;
static id<WKUIDelegate> previous_webview_ui_delegate = nil;
static NSMenu *previous_main_menu = nil;
static NSWindow *main_window = nil;
static WKWebView *main_webview = nil;
static NSString *returned_string = nil;
static desktop_notification_permission_callback notification_permission_callback = NULL;
static int notification_permission = 0;
static NSString *test_notification_thread_id = nil;

static void on_main_sync(dispatch_block_t block);

static int permission_value(UNAuthorizationStatus status) {
  switch (status) {
  case UNAuthorizationStatusNotDetermined: return 1;
  case UNAuthorizationStatusDenied: return 2;
  case UNAuthorizationStatusAuthorized:
  case UNAuthorizationStatusProvisional: return 3;
  default: return 0;
  }
}

static void publish_notification_permission(int permission) {
  notification_permission = permission;
  if (notification_permission_callback != NULL) {
    notification_permission_callback(permission);
  }
}

void desktop_refresh_notification_permission(void) {
  if (notification_permission_callback == NULL) return;
  NSString *test_permission = NSProcessInfo.processInfo.environment[
      @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"];
  if (test_permission != nil) {
    publish_notification_permission([test_permission isEqualToString:@"granted"] ? 3 :
                                    [test_permission isEqualToString:@"denied"] ? 2 : 1);
    return;
  }
  [[UNUserNotificationCenter currentNotificationCenter]
      getNotificationSettingsWithCompletionHandler:^(UNNotificationSettings *settings) {
    publish_notification_permission(permission_value(settings.authorizationStatus));
  }];
}

void desktop_notifications_init(
    desktop_notification_permission_callback on_permission,
    desktop_notification_activation_callback on_activation) {
  notification_permission_callback = on_permission;
  notification_delegate = [MyAgentNotificationDelegate new];
  notification_delegate.activationCallback = on_activation;
  if (NSProcessInfo.processInfo.environment[
          @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"] == nil) {
    UNUserNotificationCenter *center = [UNUserNotificationCenter currentNotificationCenter];
    previous_notification_delegate = center.delegate;
    center.delegate = notification_delegate;
  }
  desktop_refresh_notification_permission();
}

void desktop_request_notification_permission(void) {
  if (NSProcessInfo.processInfo.environment[
          @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"] != nil) {
    publish_notification_permission(notification_permission);
    return;
  }
  [[UNUserNotificationCenter currentNotificationCenter]
      requestAuthorizationWithOptions:(UNAuthorizationOptionAlert |
                                       UNAuthorizationOptionSound)
                  completionHandler:^(BOOL granted, NSError *error) {
    if (error != nil) {
      NSLog(@"My Agent Runner notification authorization failed (%@:%ld): %@",
            error.domain, (long)error.code, error.localizedDescription);
      publish_notification_permission(0);
      return;
    }
    publish_notification_permission(granted ? 3 : 2);
  }];
}

int desktop_open_notification_settings(void) {
  NSString *bundle_identifier = NSBundle.mainBundle.bundleIdentifier;
  if (bundle_identifier.length == 0) return 0;
  NSString *escaped_identifier = [bundle_identifier
      stringByAddingPercentEncodingWithAllowedCharacters:
          NSCharacterSet.URLQueryAllowedCharacterSet];
  NSURL *target = [NSURL URLWithString:[NSString stringWithFormat:
      @"x-apple.systempreferences:com.apple.Notifications-Settings.extension?id=%@",
      escaped_identifier]];
  if (target == nil) return 0;
  __block int opened = 0;
  on_main_sync(^{
    opened = [[NSWorkspace sharedWorkspace] openURL:target] ? 1 : 0;
  });
  return opened;
}

static BOOL runner_is_foreground(void) {
  if (NSProcessInfo.processInfo.environment[
          @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"] != nil) {
    return main_window.visible;
  }
  return main_window.visible && NSApp.active;
}

int desktop_show_notification(const char *title, const char *message,
                              const char *thread_id, const char *identifier) {
  if (notification_permission != 3 || title == NULL || thread_id == NULL ||
      runner_is_foreground()) return 0;
  NSString *title_value = [NSString stringWithUTF8String:title];
  NSString *message_value = message == NULL ? @"" : [NSString stringWithUTF8String:message];
  NSString *thread_value = [NSString stringWithUTF8String:thread_id];
  NSString *identifier_value = identifier == NULL
      ? [NSUUID UUID].UUIDString : [NSString stringWithUTF8String:identifier];
  if (title_value == nil || message_value == nil || thread_value == nil ||
      identifier_value == nil) return 0;

  if (NSProcessInfo.processInfo.environment[
          @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"] != nil) {
    test_notification_thread_id = thread_value;
    return 1;
  }
  UNMutableNotificationContent *content = [UNMutableNotificationContent new];
  content.title = title_value;
  content.body = message_value;
  content.sound = UNNotificationSound.defaultSound;
  content.userInfo = @{ @"thread-id": thread_value };
  UNNotificationRequest *request =
      [UNNotificationRequest requestWithIdentifier:identifier_value
                                           content:content
                                           trigger:nil];
  [[UNUserNotificationCenter currentNotificationCenter]
      addNotificationRequest:request withCompletionHandler:^(NSError *error) {
    if (error != nil) {
      NSLog(@"My Agent Runner notification delivery failed (%@:%ld): %@",
            error.domain, (long)error.code, error.localizedDescription);
    }
  }];
  return 1;
}

const char *desktop_test_last_notification_thread_id(void) {
  return test_notification_thread_id.UTF8String;
}

void desktop_test_activate_notification(void) {
  if (notification_delegate.activationCallback != NULL &&
      test_notification_thread_id != nil) {
    notification_delegate.activationCallback(test_notification_thread_id.UTF8String);
  }
}

static void on_main_sync(dispatch_block_t block) {
  if ([NSThread isMainThread]) {
    block();
  } else {
    dispatch_sync(dispatch_get_main_queue(), block);
  }
}

static NSMenuItem *standard_menu_item(NSString *title, SEL action,
                                      NSString *key_equivalent) {
  return [[NSMenuItem alloc] initWithTitle:title
                                    action:action
                             keyEquivalent:key_equivalent];
}

static void install_application_menu(void) {
  previous_main_menu = NSApp.mainMenu;
  NSMenu *main_menu = [NSMenu new];

  NSMenuItem *application_item = standard_menu_item(@"My Agent Runner", nil, @"");
  NSMenu *application_menu = [[NSMenu alloc] initWithTitle:@"My Agent Runner"];
  NSMenuItem *quit_item = standard_menu_item(@"Quit My Agent Runner",
      @selector(quitApplication:), @"q");
  quit_item.target = tray_target;
  [application_menu addItem:quit_item];
  application_item.submenu = application_menu;
  [main_menu addItem:application_item];

  NSMenuItem *edit_item = standard_menu_item(@"Edit", nil, @"");
  NSMenu *edit_menu = [[NSMenu alloc] initWithTitle:@"Edit"];
  [edit_menu addItem:standard_menu_item(@"Undo", @selector(undo:), @"z")];
  NSMenuItem *redo_item = standard_menu_item(@"Redo", @selector(redo:), @"z");
  redo_item.keyEquivalentModifierMask = NSEventModifierFlagCommand |
      NSEventModifierFlagShift;
  [edit_menu addItem:redo_item];
  [edit_menu addItem:[NSMenuItem separatorItem]];
  [edit_menu addItem:standard_menu_item(@"Cut", @selector(cut:), @"x")];
  [edit_menu addItem:standard_menu_item(@"Copy", @selector(copy:), @"c")];
  [edit_menu addItem:standard_menu_item(@"Paste", @selector(paste:), @"v")];
  [edit_menu addItem:standard_menu_item(@"Select All", @selector(selectAll:), @"a")];
  edit_item.submenu = edit_menu;
  [main_menu addItem:edit_item];

  NSApp.mainMenu = main_menu;
}

static void install_application_delegate(void) {
  previous_application_delegate = NSApp.delegate;
  application_delegate = [MyAgentApplicationDelegate new];
  application_delegate.previousDelegate = previous_application_delegate;
  NSApp.delegate = application_delegate;
}

int desktop_tray_init(desktop_callback on_open, desktop_callback on_quit) {
  __block int result = -1;
  on_main_sync(^{
    [NSApplication sharedApplication];
    tray_target = [MyAgentTrayTarget new];
    tray_target.openCallback = on_open;
    tray_target.quitCallback = on_quit;
    backup_open = on_open;
    install_application_delegate();
    install_application_menu();

    status_item = [[NSStatusBar systemStatusBar]
        statusItemWithLength:NSVariableStatusItemLength];
    status_item.button.title = @"MA";
    status_item.button.toolTip = @"My Agent Runner";

    NSMenu *menu = [NSMenu new];
    NSMenuItem *open_item =
        [[NSMenuItem alloc] initWithTitle:@"Open My Agent Runner"
                                   action:@selector(openWindow:)
                            keyEquivalent:@""];
    open_item.target = tray_target;
    [menu addItem:open_item];
    extensions_item = standard_menu_item(@"本机组件…", @selector(manageExtensions:), @"");
    extensions_item.target = tray_target;
    extensions_item.hidden = extensions_callback == NULL;
    [menu addItem:extensions_item];
    [menu addItem:[NSMenuItem separatorItem]];
    NSMenuItem *quit_item =
        [[NSMenuItem alloc] initWithTitle:@"Quit My Agent Runner"
                                   action:@selector(quitApplication:)
                            keyEquivalent:@"q"];
    quit_item.target = tray_target;
    [menu addItem:quit_item];
    status_item.menu = menu;
    result = status_item == nil ? -1 : 0;
  });
  return result;
}

void desktop_set_main_window(void *window) {
  on_main_sync(^{
    main_window = (__bridge NSWindow *)window;
    previous_window_delegate = main_window.delegate;
    window_delegate = [MyAgentWindowDelegate new];
    main_window.delegate = window_delegate;
  });
}

void desktop_install_webview_dialogs(void *browser_controller) {
  on_main_sync(^{
    WKWebView *webview = (__bridge WKWebView *)browser_controller;
    if (webview == nil ||
        (main_webview == webview && webview.UIDelegate == webview_ui_delegate)) {
      return;
    }
    if (main_webview != nil && main_webview.UIDelegate == webview_ui_delegate) {
      main_webview.UIDelegate = previous_webview_ui_delegate;
    }
    main_webview = webview;
    previous_webview_ui_delegate = webview.UIDelegate;
    webview_ui_delegate = [MyAgentWebViewUIDelegate new];
    webview_ui_delegate.previousDelegate = previous_webview_ui_delegate;
    webview.UIDelegate = webview_ui_delegate;
  });
}

// WKWebView keeps WebKit's default "Backspace walks back in history" handler for
// non-editable focus. No browser does this any more — Blink removed it in Chrome
// 52 — so the same press means nothing in the browser and a history navigation in
// this window: because the app's route links are real `href`s, one stray Backspace
// lands on whichever document the reader left behind, settings typically.
//
// WebKit suppresses that default for a keydown the page already prevented, so a
// document-start guard that prevents Backspace outside editable content closes the
// hole and leaves text editing alone. Web and native hosts other than this window
// need nothing: their engines have no such default.
//
// The editable test reads `composedPath` first because the composer's editor is a
// contenteditable inside a custom element's shadow root, where `event.target` is
// retargeted to the host.
static NSString *const backspace_guard_source =
    @"(function () {"
     "  function editable(event) {"
     "    var path = (event.composedPath && event.composedPath()) || [];"
     "    for (var i = 0; i < path.length; i++) {"
     "      var node = path[i];"
     "      if (!node || node.nodeType !== 1) continue;"
     "      var tag = (node.tagName || '').toLowerCase();"
     "      if (tag === 'input' || tag === 'textarea' || tag === 'select' ||"
     "          node.isContentEditable) return true;"
     "    }"
     "    var active = document.activeElement;"
     "    while (active && active.shadowRoot && active.shadowRoot.activeElement) {"
     "      active = active.shadowRoot.activeElement;"
     "    }"
     "    return !!active && (active.isContentEditable ||"
     "      /^(input|textarea|select)$/i.test(active.tagName || ''));"
     "  }"
     "  window.addEventListener('keydown', function (event) {"
     "    if (event.key !== 'Backspace' && event.keyCode !== 8) return;"
     "    if (event.defaultPrevented || editable(event)) return;"
     "    event.preventDefault();"
     "  }, true);"
     "})();";

void desktop_install_backspace_guard(void *browser_controller) {
  on_main_sync(^{
    WKWebView *webview = (__bridge WKWebView *)browser_controller;
    if (webview == nil) {
      return;
    }
    WKUserContentController *controller = webview.configuration.userContentController;
    if (controller == nil) {
      return;
    }
    for (WKUserScript *script in controller.userScripts) {
      if ([script.source isEqualToString:backspace_guard_source]) {
        return;
      }
    }
    // A user script added after the WebView exists still reaches every later
    // document, which is why the shell installs this before its first load.
    [controller addUserScript:[[WKUserScript alloc]
                                  initWithSource:backspace_guard_source
                                   injectionTime:WKUserScriptInjectionTimeAtDocumentStart
                                forMainFrameOnly:NO]];
  });
}

void desktop_show_main_window(void) {
  on_main_sync(^{
    [main_window makeKeyAndOrderFront:nil];
    [NSApp activateIgnoringOtherApps:YES];
  });
}

void desktop_hide_main_window(void) {
  on_main_sync(^{
    [main_window orderOut:nil];
  });
}

const char *desktop_choose_directory(void) {
  on_main_sync(^{
    NSOpenPanel *panel = [NSOpenPanel openPanel];
    panel.canChooseFiles = NO;
    panel.canChooseDirectories = YES;
    panel.allowsMultipleSelection = NO;
    panel.canCreateDirectories = YES;
    returned_string = [panel runModal] == NSModalResponseOK
        ? panel.URL.path
        : nil;
  });
  return returned_string == nil ? NULL : returned_string.UTF8String;
}

const char *desktop_take_backup(void) {
  returned_string = pending_backup ?: @"";
  pending_backup = nil;
  return returned_string.UTF8String;
}

void desktop_set_extensions(desktop_callback callback) {
  dispatch_async(dispatch_get_main_queue(), ^{
    if (!tray_target) return;
    extensions_callback = callback;
    extensions_item.hidden = callback == NULL;
  });
}

int desktop_extension_menu(const char *choices) {
  NSAlert *alert = [NSAlert new];
  alert.messageText = @"本机组件";
  NSPopUpButton *actions = [[NSPopUpButton alloc] initWithFrame:NSMakeRect(0, 0, 280, 26) pullsDown:NO];
  [actions addItemsWithTitles:[[NSString stringWithUTF8String:choices] componentsSeparatedByString:@"\n"]];
  alert.accessoryView = actions;
  [alert addButtonWithTitle:@"继续"];
  [alert addButtonWithTitle:@"取消"];
  return [alert runModal] == NSAlertFirstButtonReturn ? (int)actions.indexOfSelectedItem + 1 : 0;
}

int desktop_confirm_extension(const char *message) {
  __block int confirmed = 0;
  NSString *text = [NSString stringWithUTF8String:message];
  on_main_sync(^{
    NSAlert *alert = [NSAlert new];
    alert.messageText = @"本机组件";
    alert.informativeText = text;
    [alert addButtonWithTitle:@"取消"];
    [alert addButtonWithTitle:@"确认"];
    confirmed = [alert runModal] == NSAlertSecondButtonReturn;
  });
  return confirmed;
}

int desktop_confirm_import(const char *path) {
  NSAlert *alert = [NSAlert new];
  alert.messageText = @"确认导入 My Agent 数据？";
  alert.informativeText = [NSString stringWithFormat:
      @"仅导入管理员私下发给你的迁移包。文件可能含明文 API Key。\n\n将备份并覆盖本地会话、模型、Agent 和偏好设置。云端数据不变。\n\n%@",
      [NSString stringWithUTF8String:path]];
  [alert addButtonWithTitle:@"取消"];
  [alert addButtonWithTitle:@"确认导入"];
  return [alert runModal] == NSAlertSecondButtonReturn;
}

int desktop_confirm_source(const char *path) {
  __block int confirmed = 0;
  NSString *folder = [NSString stringWithUTF8String:path];
  on_main_sync(^{
    NSAlert *alert = [NSAlert new];
    alert.messageText = @"Allow definition lookup?";
    alert.informativeText = [NSString stringWithFormat:
        @"Runner can read Java and Clojure source, including unchanged files and historical versions, in this folder for this session:\n\n%@", folder];
    [alert addButtonWithTitle:@"Cancel"];
    [alert addButtonWithTitle:@"Allow"];
    confirmed = [alert runModal] == NSAlertSecondButtonReturn;
  });
  return confirmed;
}

int desktop_confirm_remove(const char *path) {
  __block int confirmed = 0;
  NSString *folder = path == NULL ? @"this folder" :
      [NSString stringWithUTF8String:path].lastPathComponent;
  on_main_sync(^{
    NSAlert *alert = [NSAlert new];
    alert.messageText = @"Remove starting folder?";
    alert.informativeText = [NSString stringWithFormat:
        @"%@ will no longer appear as a shortcut. No files will be deleted.", folder];
    [alert addButtonWithTitle:@"Remove"];
    [alert addButtonWithTitle:@"Cancel"];
    confirmed = [alert runModal] == NSAlertFirstButtonReturn ? 1 : 0;
  });
  return confirmed;
}

int desktop_copy_text(const char *text) {
  if (text == NULL) {
    return 0;
  }
  NSString *value = [NSString stringWithUTF8String:text];
  __block int copied = 0;
  on_main_sync(^{
    NSPasteboard *pasteboard = [NSPasteboard generalPasteboard];
    [pasteboard clearContents];
    copied = [pasteboard setString:value forType:NSPasteboardTypeString] ? 1 : 0;
  });
  return copied;
}

int desktop_open_url(const char *url) {
  if (url == NULL) {
    return 0;
  }
  NSString *value = [NSString stringWithUTF8String:url];
  NSURL *target = [NSURL URLWithString:value];
  if (!target || !([target.scheme isEqualToString:@"https"] ||
                   [target.scheme isEqualToString:@"http"])) return 0;
  __block int opened = 0;
  on_main_sync(^{
    opened = [[NSWorkspace sharedWorkspace] openURL:target] ? 1 : 0;
  });
  return opened;
}

int desktop_open_path(const char *path) {
  if (path == NULL) {
    return 0;
  }
  NSString *value = [NSString stringWithUTF8String:path];
  if (value == nil || ![value isAbsolutePath]) {
    return 0;
  }
  __block int opened = 0;
  on_main_sync(^{
    opened = [[NSWorkspace sharedWorkspace]
        openURL:[NSURL fileURLWithPath:value]] ? 1 : 0;
  });
  return opened;
}

/* Shows the file in its folder instead of launching the application macOS
   associates with it, so a type nobody vetted never runs on a click. */
int desktop_reveal_path(const char *path) {
  if (path == NULL) {
    return 0;
  }
  NSString *value = [NSString stringWithUTF8String:path];
  if (value == nil || ![value isAbsolutePath]) {
    return 0;
  }
  __block int revealed = 0;
  on_main_sync(^{
    if ([[NSFileManager defaultManager] fileExistsAtPath:value]) {
      [[NSWorkspace sharedWorkspace]
          activateFileViewerSelectingURLs:@[ [NSURL fileURLWithPath:value] ]];
      revealed = 1;
    }
  });
  return revealed;
}

void desktop_open_log_directory(void) {
  on_main_sync(^{
    NSURL *logs = [[[NSFileManager defaultManager]
        URLsForDirectory:NSLibraryDirectory
               inDomains:NSUserDomainMask].firstObject
        URLByAppendingPathComponent:@"Logs/My Agent Runner"
                     isDirectory:YES];
    [[NSFileManager defaultManager] createDirectoryAtURL:logs
                              withIntermediateDirectories:YES
                                               attributes:nil
                                                    error:nil];
    [[NSWorkspace sharedWorkspace] openURL:logs];
  });
}

void desktop_show_message(const char *title, const char *message) {
  NSString *title_value = title == NULL ? @"My Agent Runner" :
      [NSString stringWithUTF8String:title];
  NSString *message_value = message == NULL ? @"" :
      [NSString stringWithUTF8String:message];
  on_main_sync(^{
    NSAlert *alert = [NSAlert new];
    alert.messageText = title_value;
    alert.informativeText = message_value;
    [alert addButtonWithTitle:@"OK"];
    [alert runModal];
  });
}

const char *desktop_resources_path(void) {
  returned_string = [NSBundle mainBundle].resourcePath;
  return returned_string == nil ? NULL : returned_string.UTF8String;
}

const char *desktop_computer_name(void) {
  returned_string = [NSHost currentHost].localizedName;
  return returned_string == nil ? NULL : returned_string.UTF8String;
}

void desktop_tray_dispose(void) {
  on_main_sync(^{
    backup_open = NULL;
    pending_backup = nil;
    for (NSWindow *window in auxiliary_windows.allObjects) {
      [window close];
    }
    [auxiliary_windows removeAllObjects];
    auxiliary_windows = nil;
    if (main_webview != nil && main_webview.UIDelegate == webview_ui_delegate) {
      main_webview.UIDelegate = previous_webview_ui_delegate;
    }
    if (NSApp.delegate == application_delegate) {
      NSApp.delegate = previous_application_delegate;
    }
    if (main_window != nil) {
      main_window.delegate = previous_window_delegate;
    }
    if (status_item != nil) {
      [[NSStatusBar systemStatusBar] removeStatusItem:status_item];
    }
    if (NSProcessInfo.processInfo.environment[
            @"MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION"] == nil) {
      UNUserNotificationCenter *center = [UNUserNotificationCenter currentNotificationCenter];
      if (center.delegate == notification_delegate) {
        center.delegate = previous_notification_delegate;
      }
    }
    status_item = nil;
    extensions_callback = NULL;
    extensions_item = nil;
    tray_target = nil;
    window_delegate = nil;
    application_delegate.previousDelegate = nil;
    application_delegate = nil;
    notification_delegate.activationCallback = NULL;
    notification_delegate = nil;
    webview_ui_delegate.previousDelegate = nil;
    webview_ui_delegate = nil;
    previous_application_delegate = nil;
    previous_window_delegate = nil;
    previous_notification_delegate = nil;
    previous_webview_ui_delegate = nil;
    NSApp.mainMenu = previous_main_menu;
    previous_main_menu = nil;
    main_window = nil;
    main_webview = nil;
    notification_permission_callback = NULL;
    notification_permission = 0;
    test_notification_thread_id = nil;
  });
}

int desktop_tray_present(void) {
  return status_item != nil && status_item.button != nil && status_item.menu != nil;
}

int desktop_main_window_visible(void) {
  return main_window != nil && main_window.visible;
}
