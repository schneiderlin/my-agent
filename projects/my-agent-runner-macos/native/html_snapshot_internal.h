#import <Foundation/Foundation.h>

// Internal test seam for the snapshot lifecycle. Production uses a WebKit
// driver and a dispatch_after scheduler; native tests supply deterministic
// fakes without changing the public desktop_render_html_snapshot C API.
typedef void (^MyAgentHtmlSnapshotCompletion)(NSString *error);
typedef void (^MyAgentHtmlSnapshotScheduler)(NSTimeInterval timeoutSeconds,
                                             dispatch_block_t block);

@protocol MyAgentHtmlSnapshotDriver <NSObject>
- (void)startWithCompletion:(MyAgentHtmlSnapshotCompletion)completion;
- (void)cancel;
@end

@interface MyAgentHtmlSnapshotSession : NSObject
- (instancetype)initWithDriver:(id<MyAgentHtmlSnapshotDriver>)driver
                     scheduler:(MyAgentHtmlSnapshotScheduler)scheduler
                    completion:(MyAgentHtmlSnapshotCompletion)completion;
- (void)start;
- (void)finish:(NSString *)error;
@end
