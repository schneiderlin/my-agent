#import <Cocoa/Cocoa.h>
#import <WebKit/WebKit.h>

#import "html_snapshot_internal.h"

const char *desktop_render_html_snapshot(const char *html_path, const char *png_path,
                                         int width, int height, double scale,
                                         int extra_delay_ms);

static void require(BOOL condition, NSString *message) {
  if (!condition) {
    NSLog(@"FAILED: %@", message);
    exit(1);
  }
}

@interface FakeSnapshotDriver : NSObject <MyAgentHtmlSnapshotDriver>
@property(nonatomic, assign) BOOL started;
@property(nonatomic, assign) BOOL cancelled;
@property(nonatomic, copy) MyAgentHtmlSnapshotCompletion completion;
- (void)complete:(NSString *)error;
@end

@implementation FakeSnapshotDriver

- (void)startWithCompletion:(MyAgentHtmlSnapshotCompletion)completion {
  self.started = YES;
  self.completion = completion;
}

- (void)cancel {
  // Keep the completion reference so tests can simulate a late WebKit callback.
  self.cancelled = YES;
}

- (void)complete:(NSString *)error {
  MyAgentHtmlSnapshotCompletion completion = self.completion;
  if (completion != nil) {
    completion(error);
  }
}

@end

@interface FakeSnapshotScheduler : NSObject
@property(nonatomic, copy) dispatch_block_t timeoutBlock;
- (MyAgentHtmlSnapshotScheduler)scheduler;
- (void)fireTimeout;
@end

@implementation FakeSnapshotScheduler

- (MyAgentHtmlSnapshotScheduler)scheduler {
  return ^(NSTimeInterval timeoutSeconds, dispatch_block_t block) {
    (void)timeoutSeconds;
    self.timeoutBlock = block;
  };
}

- (void)fireTimeout {
  dispatch_block_t block = self.timeoutBlock;
  if (block != nil) {
    block();
  }
}

@end

static void test_stalled_driver_is_completed_by_watchdog(void) {
  FakeSnapshotDriver *driver = [FakeSnapshotDriver new];
  FakeSnapshotScheduler *scheduler = [FakeSnapshotScheduler new];
  __block int completionCount = 0;
  __block NSString *completionError = nil;
  MyAgentHtmlSnapshotSession *session =
      [[MyAgentHtmlSnapshotSession alloc] initWithDriver:driver
          scheduler:scheduler.scheduler
          completion:^(NSString *error) {
            completionCount += 1;
            completionError = error;
          }];

  [session start];
  require(driver.started, @"snapshot session starts its driver");
  require(scheduler.timeoutBlock != nil, @"snapshot session schedules its watchdog at start");
  require(completionCount == 0, @"stalled driver begins pending");

  [scheduler fireTimeout];
  require(completionCount == 1, @"watchdog completes a stalled snapshot");
  require(completionError != nil, @"watchdog completion is a timeout error");
  require(driver.cancelled, @"watchdog cancels the driver");

  [driver complete:nil];
  [scheduler fireTimeout];
  require(completionCount == 1, @"late callbacks cannot complete a snapshot twice");
}

static void test_success_ignores_late_watchdog(void) {
  FakeSnapshotDriver *driver = [FakeSnapshotDriver new];
  FakeSnapshotScheduler *scheduler = [FakeSnapshotScheduler new];
  __block int completionCount = 0;
  __block NSString *completionError = @"not completed";
  MyAgentHtmlSnapshotSession *session =
      [[MyAgentHtmlSnapshotSession alloc] initWithDriver:driver
          scheduler:scheduler.scheduler
          completion:^(NSString *error) {
            completionCount += 1;
            completionError = error;
          }];

  [session start];
  [driver complete:nil];
  require(completionCount == 1, @"driver success completes the snapshot");
  require(completionError == nil, @"driver success preserves its successful result");
  require(driver.cancelled, @"successful completion releases the driver");

  [scheduler fireTimeout];
  require(completionCount == 1, @"late watchdog cannot overwrite a successful result");
  require(completionError == nil, @"successful result remains unchanged");
}

static void test_real_webkit_snapshot(void) {
  require(desktop_render_html_snapshot("/nonexistent/poster.html", "poster.png",
                                       1080, 1920, 2.0, 0) != NULL,
          @"missing HTML file reports an error");
  NSString *snapshotDir = [NSTemporaryDirectory()
      stringByAppendingPathComponent:@"my-agent-html-snapshot-test"];
  [[NSFileManager defaultManager] createDirectoryAtPath:snapshotDir
                            withIntermediateDirectories:YES
                                             attributes:nil
                                                  error:nil];
  NSString *htmlPath = [snapshotDir stringByAppendingPathComponent:@"poster.html"];
  [@"<!doctype html><html><head><meta charset='utf-8'><style>"
    @"body{margin:0;width:1080px;height:1920px;"
    @"background:linear-gradient(#1a2a6c,#b21f1f);color:#fff;"
    @"font-family:'PingFang SC',sans-serif;display:flex;align-items:center;"
    @"justify-content:center;font-size:96px;font-weight:bold}</style></head>"
    @"<body>\u6d77\u62a5\u9884\u89c8</body></html>"
      writeToFile:htmlPath atomically:YES encoding:NSUTF8StringEncoding error:nil];
  NSString *pngPath = [snapshotDir stringByAppendingPathComponent:@"poster.png"];
  __block int snapshotStatus = -1;
  __block NSString *snapshotError = nil;
  [NSThread detachNewThreadWithBlock:^{
    const char *error = desktop_render_html_snapshot(
        htmlPath.UTF8String, pngPath.UTF8String, 1080, 1920, 2.0, 0);
    if (error != NULL) {
      snapshotError = [NSString stringWithUTF8String:error];
    }
    snapshotStatus = error == NULL ? 0 : 1;
  }];
  while (snapshotStatus < 0) {
    [[NSRunLoop currentRunLoop] runMode:NSDefaultRunLoopMode
                             beforeDate:[NSDate dateWithTimeIntervalSinceNow:0.05]];
  }
  require(snapshotStatus == 0,
          [NSString stringWithFormat:@"HTML snapshot renders: %@", snapshotError]);
  NSData *pngData = [NSData dataWithContentsOfFile:pngPath];
  NSBitmapImageRep *snapshotRep = [NSBitmapImageRep imageRepWithData:pngData];
  require(snapshotRep != nil, @"snapshot output is a decodable image");
  require(snapshotRep.pixelsWide == 2160 && snapshotRep.pixelsHigh == 3840,
          @"snapshot respects width/height at 2x scale");
  require(pngData.length > 20000, @"snapshot is not a blank image");
}

void test_html_snapshots(void) {
  test_stalled_driver_is_completed_by_watchdog();
  test_success_ignores_late_watchdog();
  test_real_webkit_snapshot();
}
