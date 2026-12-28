#import <Cocoa/Cocoa.h>
#import <WebKit/WebKit.h>

#import "html_snapshot_internal.h"

// ---------------------------------------------------------------------------
// HTML snapshot lifecycle
// ---------------------------------------------------------------------------

static NSTimeInterval const html_snapshot_timeout_seconds = 30.0;

// The active set retains sessions while WebKit owns only weak delegate/block
// references. A session removes itself when it finishes.
static NSMutableSet *active_html_snapshots = nil;
static NSString *html_snapshot_error = nil;

@implementation MyAgentHtmlSnapshotSession {
  id<MyAgentHtmlSnapshotDriver> _driver;
  MyAgentHtmlSnapshotScheduler _scheduler;
  MyAgentHtmlSnapshotCompletion _completion;
  BOOL _finished;
}

- (instancetype)initWithDriver:(id<MyAgentHtmlSnapshotDriver>)driver
                     scheduler:(MyAgentHtmlSnapshotScheduler)scheduler
                    completion:(MyAgentHtmlSnapshotCompletion)completion {
  self = [super init];
  if (self) {
    _driver = driver;
    _scheduler = [scheduler copy];
    _completion = [completion copy];
  }
  return self;
}

- (void)start {
  __weak MyAgentHtmlSnapshotSession *weakSelf = self;

  // This watchdog belongs to the whole operation, not to a readiness polling
  // loop. It must fire even when navigation, JavaScript evaluation, or capture
  // never invokes its callback.
  _scheduler(html_snapshot_timeout_seconds, ^{
    [weakSelf finish:@"HTML snapshot timed out"];
  });
  [_driver startWithCompletion:^(NSString *error) {
    [weakSelf finish:error];
  }];
}

- (void)finish:(NSString *)error {
  if (_finished) {
    return;
  }
  _finished = YES;

  MyAgentHtmlSnapshotCompletion completion = _completion;
  _completion = nil;
  [_driver cancel];
  _driver = nil;
  [active_html_snapshots removeObject:self];
  completion(error);
}

@end

// ---------------------------------------------------------------------------
// WebKit driver
// ---------------------------------------------------------------------------

@interface MyAgentWebKitSnapshotDriver : NSObject <MyAgentHtmlSnapshotDriver, WKNavigationDelegate>
@property(nonatomic, strong) NSURL *htmlURL;
@property(nonatomic, copy) NSString *pngPath;
@property(nonatomic, assign) NSInteger width;
@property(nonatomic, assign) NSInteger height;
@property(nonatomic, assign) NSInteger extraDelayMs;
@property(nonatomic, assign) double scale;
@property(nonatomic, strong) WKWebView *webView;
@property(nonatomic, strong) NSWindow *window;
@property(nonatomic, copy) MyAgentHtmlSnapshotCompletion completion;
- (instancetype)initWithHTMLURL:(NSURL *)url
                        pngPath:(NSString *)pngPath
                          width:(NSInteger)width
                         height:(NSInteger)height
                          scale:(double)scale
                   extraDelayMs:(NSInteger)extraDelayMs;
@end

@implementation MyAgentWebKitSnapshotDriver

- (instancetype)initWithHTMLURL:(NSURL *)url
                        pngPath:(NSString *)pngPath
                          width:(NSInteger)width
                         height:(NSInteger)height
                          scale:(double)scale
                   extraDelayMs:(NSInteger)extraDelayMs {
  self = [super init];
  if (self) {
    _htmlURL = url;
    _pngPath = pngPath;
    _width = width;
    _height = height;
    _scale = scale;
    _extraDelayMs = extraDelayMs;
  }
  return self;
}

- (void)startWithCompletion:(MyAgentHtmlSnapshotCompletion)completion {
  self.completion = completion;

  WKWebViewConfiguration *configuration = [WKWebViewConfiguration new];
  // Allow XHR/fetch from file:// pages.
  [configuration.preferences setValue:@YES forKey:@"allowFileAccessFromFileURLs"];

  WKWebView *webView = [[WKWebView alloc] initWithFrame:NSMakeRect(0, 0, self.width, self.height)
                                          configuration:configuration];
  webView.navigationDelegate = self;
  self.webView = webView;

  // Offscreen real window: participates in backing store so
  // backingScaleFactor is reliable, but never visible on screen.
  NSWindow *window = [[NSWindow alloc] initWithContentRect:NSMakeRect(0, 0, self.width, self.height)
                                                 styleMask:NSWindowStyleMaskBorderless
                                                   backing:NSBackingStoreBuffered
                                                     defer:NO];
  window.releasedWhenClosed = NO;
  [window setFrameOrigin:NSMakePoint(-20000, -20000)];
  window.contentView = webView;
  [window orderBack:nil];
  self.window = window;

  // Directory-level read access so sibling images/CSS/fonts load.
  [webView loadFileURL:self.htmlURL
      allowingReadAccessToURL:[self.htmlURL URLByDeletingLastPathComponent]];
}

- (void)cancel {
  self.completion = nil;
  self.webView.navigationDelegate = nil;
  [self.window orderOut:nil];
  self.window.contentView = nil;
  self.window = nil;
  self.webView = nil;
}

- (void)complete:(NSString *)error {
  MyAgentHtmlSnapshotCompletion completion = self.completion;
  if (completion != nil) {
    completion(error);
  }
}

- (void)failWithError:(NSError *)error prefix:(NSString *)prefix {
  NSString *message = error.localizedDescription ?: @"unknown error";
  [self complete:[NSString stringWithFormat:@"%@: %@", prefix, message]];
}

- (void)webView:(WKWebView *)webView didFinishNavigation:(WKNavigation *)navigation {
  (void)webView;
  (void)navigation;
  [self pollReady];
}

- (void)webView:(WKWebView *)webView didFailNavigation:(WKNavigation *)navigation
      withError:(NSError *)error {
  (void)webView;
  (void)navigation;
  [self failWithError:error prefix:@"HTML navigation failed"];
}

- (void)webView:(WKWebView *)webView didFailProvisionalNavigation:(WKNavigation *)navigation
      withError:(NSError *)error {
  (void)webView;
  (void)navigation;
  [self failWithError:error prefix:@"HTML load failed"];
}

- (void)pollReady {
  if (self.webView == nil) {
    return;
  }
  // didFinishNavigation is not enough: images and fonts may still be in
  // flight. evaluateJavaScript does not await returned promises on current
  // WebKit, so poll a synchronous boolean expression instead.
  NSString *readyExpression =
      @"(document.readyState === 'complete')"
      @" && (document.fonts ? document.fonts.status === 'loaded' : true)"
      @" && Array.from(document.images).every(i => i.complete)";
  __weak MyAgentWebKitSnapshotDriver *weakSelf = self;
  [self.webView evaluateJavaScript:readyExpression
                 completionHandler:^(id result, NSError *error) {
    MyAgentWebKitSnapshotDriver *strongSelf = weakSelf;
    if (strongSelf == nil || strongSelf.webView == nil) {
      return;
    }
    if (error != nil) {
      [strongSelf failWithError:error prefix:@"HTML readiness check failed"];
      return;
    }
    if ([result isKindOfClass:[NSNumber class]] && [result boolValue]) {
      dispatch_after(
          dispatch_time(DISPATCH_TIME_NOW, strongSelf.extraDelayMs * NSEC_PER_MSEC),
          dispatch_get_main_queue(), ^{
            [strongSelf takeSnapshot];
          });
    } else {
      dispatch_after(dispatch_time(DISPATCH_TIME_NOW, 50 * NSEC_PER_MSEC),
                     dispatch_get_main_queue(), ^{
                       [strongSelf pollReady];
                     });
    }
  }];
}

- (void)takeSnapshot {
  if (self.webView == nil) {
    return;
  }
  WKSnapshotConfiguration *configuration = [WKSnapshotConfiguration new];
  CGFloat width = self.webView.frame.size.width;
  CGFloat height = self.webView.frame.size.height;
  configuration.rect = NSMakeRect(0, 0, width, height);
  // snapshotWidth is in points, not pixels: final pixel width is
  // snapshotWidth * window.backingScaleFactor.
  CGFloat backing = self.window.backingScaleFactor;
  if (backing <= 0) {
    backing = 1;
  }
  configuration.snapshotWidth = @(width * self.scale / backing);
  __weak MyAgentWebKitSnapshotDriver *weakSelf = self;
  [self.webView takeSnapshotWithConfiguration:configuration
                            completionHandler:^(NSImage *image, NSError *error) {
    MyAgentWebKitSnapshotDriver *strongSelf = weakSelf;
    if (strongSelf == nil) {
      return;
    }
    if (error != nil || image == nil) {
      [strongSelf failWithError:error prefix:@"HTML snapshot capture failed"];
      return;
    }
    [strongSelf writePNG:image];
  }];
}

- (void)writePNG:(NSImage *)image {
  NSData *tiff = [image TIFFRepresentation];
  NSBitmapImageRep *rep = [NSBitmapImageRep imageRepWithData:tiff];
  NSData *png = [rep representationUsingType:NSBitmapImageFileTypePNG properties:@{}];
  if (png == nil) {
    [self complete:@"HTML snapshot PNG encoding failed"];
    return;
  }
  NSError *error = nil;
  if (![png writeToFile:self.pngPath options:NSDataWritingAtomic error:&error]) {
    [self failWithError:error prefix:@"HTML snapshot write failed"];
    return;
  }
  [self complete:nil];
}

@end

// ---------------------------------------------------------------------------
// Public synchronous C bridge
// ---------------------------------------------------------------------------

static void start_html_snapshot(NSURL *htmlURL,
                                NSString *png,
                                int width,
                                int height,
                                double scale,
                                int extra_delay_ms,
                                MyAgentHtmlSnapshotCompletion completion) {
  [NSApplication sharedApplication];
  if (active_html_snapshots == nil) {
    active_html_snapshots = [NSMutableSet set];
  }
  MyAgentWebKitSnapshotDriver *driver =
      [[MyAgentWebKitSnapshotDriver alloc] initWithHTMLURL:htmlURL
                                                   pngPath:png
                                                     width:width
                                                    height:height
                                                     scale:scale
                                              extraDelayMs:extra_delay_ms];
  MyAgentHtmlSnapshotSession *session =
      [[MyAgentHtmlSnapshotSession alloc] initWithDriver:driver
          scheduler:^(NSTimeInterval timeoutSeconds, dispatch_block_t block) {
            dispatch_after(dispatch_time(DISPATCH_TIME_NOW,
                                         (int64_t)(timeoutSeconds * NSEC_PER_SEC)),
                           dispatch_get_main_queue(), block);
          }
          completion:completion];
  [active_html_snapshots addObject:session];
  [session start];
}

static const char *html_snapshot_fail(NSString *message) {
  html_snapshot_error = message;
  return html_snapshot_error.UTF8String;
}

const char *desktop_render_html_snapshot(const char *html_path,
                                         const char *png_path,
                                         int width,
                                         int height,
                                         double scale,
                                         int extra_delay_ms) {
  if (html_path == NULL || png_path == NULL) {
    return "html_path and png_path are required";
  }
  if (width <= 0 || height <= 0 || width > 8192 || height > 8192) {
    return "width and height must be within 1..8192 points";
  }
  if (!(scale > 0) || scale > 4.0) {
    return "scale must be within (0, 4]";
  }
  if (extra_delay_ms < 0 || extra_delay_ms > 60000) {
    return "extra_delay_ms must be within 0..60000";
  }
  NSString *html = [NSString stringWithUTF8String:html_path];
  NSString *png = [NSString stringWithUTF8String:png_path];
  if (html == nil || png == nil) {
    return "html_path and png_path must be valid UTF-8";
  }
  NSURL *htmlURL = [NSURL fileURLWithPath:[html stringByStandardizingPath]];
  if (![[NSFileManager defaultManager] fileExistsAtPath:htmlURL.path]) {
    return "HTML file does not exist";
  }

  if ([NSThread isMainThread]) {
    // Script/CLI hosts without a running application loop: drive the WebKit
    // callbacks by pumping the run loop directly. The desktop host always
    // calls from a worker thread and never takes this branch.
    __block BOOL finished = NO;
    __block NSString *result = nil;
    start_html_snapshot(htmlURL, png, width, height, scale, extra_delay_ms,
                        ^(NSString *error) {
                          result = error;
                          finished = YES;
                        });
    while (!finished) {
      [[NSRunLoop currentRunLoop] runMode:NSDefaultRunLoopMode
                               beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.05]];
    }
    if (result == nil) {
      return NULL;
    }
    return html_snapshot_fail(result);
  }

  __block NSString *result = @"HTML snapshot did not start";
  dispatch_semaphore_t done = dispatch_semaphore_create(0);
  dispatch_async(dispatch_get_main_queue(), ^{
    start_html_snapshot(htmlURL, png, width, height, scale, extra_delay_ms,
                        ^(NSString *error) {
                          result = error;
                          dispatch_semaphore_signal(done);
                        });
  });
  dispatch_semaphore_wait(done, DISPATCH_TIME_FOREVER);
  if (result == nil) {
    return NULL;
  }
  return html_snapshot_fail(result);
}
