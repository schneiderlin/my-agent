#import <Cocoa/Cocoa.h>
#import <UserNotifications/UserNotifications.h>
#import <WebKit/WebKit.h>

typedef void (*desktop_callback)(void);
typedef void (*desktop_notification_permission_callback)(int permission);
typedef void (*desktop_notification_activation_callback)(const char *thread_id);

int desktop_tray_init(desktop_callback on_open, desktop_callback on_quit);
void desktop_set_main_window(void *window);
void desktop_install_webview_dialogs(void *browser_controller);
void desktop_install_backspace_guard(void *browser_controller);
void desktop_hide_main_window(void);
void desktop_tray_dispose(void);
int desktop_main_window_visible(void);
void desktop_notifications_init(desktop_notification_permission_callback on_permission,
                                desktop_notification_activation_callback on_activation);
void desktop_request_notification_permission(void);
int desktop_show_notification(const char *title, const char *message,
                              const char *thread_id, const char *identifier);
const char *desktop_test_last_notification_thread_id(void);
void test_html_snapshots(void);
void test_music_player(void);
void desktop_test_activate_notification(void);

static int observed_permission = -1;
static NSString *activated_thread_id = nil;

static void permission_changed(int permission) {
  observed_permission = permission;
}

static void notification_activated(const char *thread_id) {
  activated_thread_id = thread_id == NULL ? nil : [NSString stringWithUTF8String:thread_id];
}

static void require(BOOL condition, NSString *message) {
  if (!condition) {
    NSLog(@"FAILED: %@", message);
    exit(1);
  }
}

@interface PreviousApplicationDelegate : NSObject <NSApplicationDelegate>
@property(nonatomic, strong) NSMenu *dockMenu;
@end

@implementation PreviousApplicationDelegate
- (NSMenu *)applicationDockMenu:(NSApplication *)sender {
  (void)sender;
  return self.dockMenu;
}
@end

@interface PreviousWebViewUIDelegate : NSObject <WKUIDelegate>
@end

@implementation PreviousWebViewUIDelegate
- (void)webView:(WKWebView *)webView
    runOpenPanelWithParameters:(WKOpenPanelParameters *)parameters
              initiatedByFrame:(WKFrameInfo *)frame
             completionHandler:(void (^)(NSArray<NSURL *> *URLs))completionHandler {
  (void)webView;
  (void)parameters;
  (void)frame;
  completionHandler(nil);
}
@end

@interface TestNavigationAction : NSObject
@property(nonatomic, strong) NSURLRequest *request;
@property(nonatomic, strong) WKFrameInfo *targetFrame;
@end

@implementation TestNavigationAction
@end

static void pump_run_loop(NSTimeInterval seconds) {
  NSDate *deadline = [NSDate dateWithTimeIntervalSinceNow:seconds];
  while ([deadline timeIntervalSinceNow] > 0) {
    [[NSRunLoop currentRunLoop] runMode:NSDefaultRunLoopMode
                             beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.02]];
  }
}

static BOOL wait_until(BOOL (^condition)(void)) {
  NSDate *deadline = [NSDate dateWithTimeIntervalSinceNow:5.0];
  while (!condition()) {
    if ([deadline timeIntervalSinceNow] <= 0) {
      return NO;
    }
    [[NSRunLoop currentRunLoop] runMode:NSDefaultRunLoopMode
                             beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.02]];
  }
  return YES;
}

static NSString *evaluate(WKWebView *webview, NSString *script) {
  __block NSString *result = nil;
  __block BOOL done = NO;
  [webview evaluateJavaScript:script
            completionHandler:^(id value, NSError *error) {
              result = error != nil ? [error localizedDescription] : [value description];
              done = YES;
            }];
  wait_until(^BOOL {
    return done;
  });
  return result;
}

static BOOL wait_until_loaded(WKWebView *webview) {
  return wait_until(^BOOL {
    return !webview.isLoading && webview.title.length > 0;
  });
}

static void send_backspace(NSWindow *window) {
  NSEvent *key_down = [NSEvent
      keyEventWithType:NSEventTypeKeyDown
              location:NSZeroPoint
         modifierFlags:0
             timestamp:0
          windowNumber:window.windowNumber
               context:nil
            characters:[NSString stringWithFormat:@"%C", (unichar)0x7f]
charactersIgnoringModifiers:[NSString stringWithFormat:@"%C", (unichar)0x7f]
              isARepeat:NO
                keyCode:51];
  [window makeKeyAndOrderFront:nil];
  [window sendEvent:key_down];
  pump_run_loop(0.4);
}

// The Runner's window must not answer Backspace with a history step; the browser
// the app is normally read in does not, and inside this window that step lands on
// the document behind the reader. WebKit's own default is what this guard removes,
// so the test drives a real key press instead of a synthetic DOM event.
static void test_backspace_guard(void) {
  NSString *directory = [NSTemporaryDirectory()
      stringByAppendingPathComponent:@"my-agent-runner-backspace-guard"];
  [[NSFileManager defaultManager] createDirectoryAtPath:directory
                            withIntermediateDirectories:YES
                                             attributes:nil
                                                  error:NULL];
  NSString *chat_path = [directory stringByAppendingPathComponent:@"chat.html"];
  NSString *settings_path = [directory stringByAppendingPathComponent:@"settings.html"];
  [@"<!doctype html><title>chat</title><p>conversation</p>"
      writeToFile:chat_path atomically:YES encoding:NSUTF8StringEncoding error:NULL];
  [@"<!doctype html><title>settings</title><input id='field' value='abc'>"
   @"<div id='note' contenteditable>hi</div>"
      writeToFile:settings_path atomically:YES encoding:NSUTF8StringEncoding error:NULL];

  NSWindow *window = [[NSWindow alloc]
      initWithContentRect:NSMakeRect(0, 0, 480, 360)
                styleMask:NSWindowStyleMaskBorderless
                  backing:NSBackingStoreBuffered
                    defer:NO];
  window.releasedWhenClosed = NO;
  WKWebView *webview = [[WKWebView alloc] initWithFrame:window.contentLayoutRect];
  window.contentView = webview;
  [window makeKeyAndOrderFront:nil];

  desktop_install_backspace_guard((__bridge void *)webview);
  desktop_install_backspace_guard((__bridge void *)webview);
  require(webview.configuration.userContentController.userScripts.count == 1,
          @"backspace guard installs one document-start script");

  NSURL *access = [NSURL fileURLWithPath:directory isDirectory:YES];
  [webview loadFileURL:[NSURL fileURLWithPath:chat_path] allowingReadAccessToURL:access];
  require(wait_until_loaded(webview), @"backspace guard: conversation document loads");
  require([webview.title isEqualToString:@"chat"], @"backspace guard: starts on chat");

  [webview loadFileURL:[NSURL fileURLWithPath:settings_path] allowingReadAccessToURL:access];
  require(wait_until_loaded(webview), @"backspace guard: settings document loads");
  require([webview.title isEqualToString:@"settings"],
          @"backspace guard: settings document replaces chat");

  send_backspace(window);
  require([webview.title isEqualToString:@"settings"],
          @"backspace guard: Backspace over the page does not walk back in history");

  evaluate(webview, @"(() => { const field = document.getElementById('field');"
                    "field.focus(); field.setSelectionRange(3, 3); return 'focused'; })()");
  send_backspace(window);
  require([[evaluate(webview, @"document.getElementById('field').value")
               stringByAppendingString:@"|"]
              isEqualToString:@"ab|"],
          @"backspace guard: Backspace still edits a text field");
  require([webview.title isEqualToString:@"settings"],
          @"backspace guard: editing a text field does not navigate");

  evaluate(webview, @"(() => { const note = document.getElementById('note');"
                    "note.focus(); getSelection().collapse(note.firstChild, 2);"
                    "return 'focused'; })()");
  send_backspace(window);
  require([[evaluate(webview, @"document.getElementById('note').textContent")
               stringByAppendingString:@"|"]
              isEqualToString:@"h|"],
          @"backspace guard: Backspace still edits editable content");
  require([webview.title isEqualToString:@"settings"],
          @"backspace guard: editing content does not navigate");

  [window close];
  [[NSFileManager defaultManager] removeItemAtPath:directory error:NULL];
}

int main(void) {
  @autoreleasepool {
    setenv("MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION", "granted", 1);
    [NSApplication sharedApplication];
    PreviousApplicationDelegate *previous = [PreviousApplicationDelegate new];
    previous.dockMenu = [NSMenu new];
    NSApp.delegate = previous;

    NSRect frame = NSMakeRect(0, 0, 320, 240);
    NSWindow *window = [[NSWindow alloc]
        initWithContentRect:frame
                  styleMask:NSWindowStyleMaskTitled | NSWindowStyleMaskClosable
                    backing:NSBackingStoreBuffered
                      defer:NO];
    window.releasedWhenClosed = NO;
    desktop_set_main_window((__bridge void *)window);
    desktop_notifications_init(permission_changed, notification_activated);
    require(observed_permission == 3, @"notification permission is projected to host");
    desktop_request_notification_permission();
    require(observed_permission == 3, @"notification permission request reports result");
    [window makeKeyAndOrderFront:nil];
    require(desktop_show_notification("Visible", "No alert", "thread-visible",
                                      "thread-visible:1") == 0,
            @"foreground Runner suppresses its system notification");
    WKWebView *webview = [[WKWebView alloc] initWithFrame:NSZeroRect];
    PreviousWebViewUIDelegate *previous_webview_delegate =
        [PreviousWebViewUIDelegate new];
    webview.UIDelegate = previous_webview_delegate;
    desktop_install_webview_dialogs((__bridge void *)webview);
    require(webview.UIDelegate != previous_webview_delegate,
            @"desktop shell installs WebView dialog delegate");
    require([webview.UIDelegate respondsToSelector:
             @selector(webView:runJavaScriptAlertPanelWithMessage:
                       initiatedByFrame:completionHandler:)],
            @"WebView delegate handles JavaScript alert");
    require([webview.UIDelegate respondsToSelector:
             @selector(webView:runJavaScriptConfirmPanelWithMessage:
                       initiatedByFrame:completionHandler:)],
            @"WebView delegate handles JavaScript confirm");
    require([webview.UIDelegate respondsToSelector:
             @selector(webView:runJavaScriptTextInputPanelWithPrompt:defaultText:
                       initiatedByFrame:completionHandler:)],
            @"WebView delegate handles JavaScript prompt");
    require([webview.UIDelegate respondsToSelector:
             @selector(webView:runOpenPanelWithParameters:
                       initiatedByFrame:completionHandler:)],
            @"unhandled WebView delegate methods forward to webview");
    TestNavigationAction *navigation = [TestNavigationAction new];
    navigation.request = [NSURLRequest requestWithURL:
        [NSURL URLWithString:@"http://127.0.0.1:3465/api/uploads/example/preview"]];
    WKWebViewConfiguration *popup_configuration = [WKWebViewConfiguration new];
    WKWindowFeatures *popup_features = [WKWindowFeatures new];
    WKWebView *popup = [webview.UIDelegate
        webView:webview
        createWebViewWithConfiguration:popup_configuration
        forNavigationAction:(WKNavigationAction *)navigation
        windowFeatures:popup_features];
    require(popup != nil, @"target-blank navigation opens a child WebView");
    require(popup.window != nil, @"child WebView is hosted in a window");
    require(popup.configuration.websiteDataStore ==
                popup_configuration.websiteDataStore,
            @"child WebView preserves the supplied authenticated data store");
    [popup.window close];
    require(desktop_tray_init(NULL, NULL) == 0, @"desktop shell initializes");

    desktop_hide_main_window();
    require(desktop_main_window_visible() == 0, @"main window starts hidden");
    require(desktop_show_notification("Build complete", "Ready to review", "thread-42",
                                      "thread-42:7") == 1,
            @"hidden Runner sends an authorized notification");
    require(strcmp(desktop_test_last_notification_thread_id(), "thread-42") == 0,
            @"notification preserves thread activation identity");
    desktop_test_activate_notification();
    require([activated_thread_id isEqualToString:@"thread-42"],
            @"notification activation returns its thread identity");

    id<NSApplicationDelegate> delegate = NSApp.delegate;
    require([delegate respondsToSelector:
             @selector(applicationShouldHandleReopen:hasVisibleWindows:)],
            @"application delegate handles Dock reopen");
    BOOL handled = [delegate applicationShouldHandleReopen:NSApp
                                         hasVisibleWindows:NO];
    require(handled, @"Dock reopen reports handled");
    require(desktop_main_window_visible() == 1, @"Dock reopen shows main window");
    require([delegate applicationDockMenu:NSApp] == previous.dockMenu,
            @"unhandled delegate methods forward to WebView delegate");

    test_html_snapshots();
    test_backspace_guard();
    test_music_player();

    desktop_tray_dispose();
    require(NSApp.delegate == previous, @"previous application delegate is restored");
    require(webview.UIDelegate == previous_webview_delegate,
            @"previous WebView delegate is restored");
    [window close];
  }
  return 0;
}
