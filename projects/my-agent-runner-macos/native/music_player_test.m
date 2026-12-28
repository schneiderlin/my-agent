#import <AVFoundation/AVFoundation.h>
#import <MediaPlayer/MediaPlayer.h>

int desktop_music_play_queue(const char *tracksJSON);
int desktop_music_control(int control, double positionMs);
const char *desktop_music_state(void);
void desktop_music_set_state_callback(void (*callback)(const char *));

static NSMutableArray<NSDictionary *> *notifications;

static NSDictionary *readState(const char *json) {
  NSData *data = [[NSString stringWithUTF8String:json] dataUsingEncoding:NSUTF8StringEncoding];
  return [NSJSONSerialization JSONObjectWithData:data options:NSJSONReadingFragmentsAllowed error:NULL];
}

static void recordState(const char *json) {
  [notifications addObject:readState(json)];
}

static void require(BOOL condition, NSString *message) {
  if (!condition) {
    NSLog(@"FAILED: %@", message);
    exit(1);
  }
}

void test_music_player(void) {
  NSString *directory = [NSTemporaryDirectory() stringByAppendingPathComponent:NSUUID.UUID.UUIDString];
  NSFileManager *files = NSFileManager.defaultManager;
  require([files createDirectoryAtPath:directory withIntermediateDirectories:YES attributes:nil error:NULL],
          @"create a temporary audio fixture directory");
  directory = directory.stringByResolvingSymlinksInPath;
  NSString *path = [directory stringByAppendingPathComponent:@"silence.caf"];
  AVAudioFormat *format = [[AVAudioFormat alloc] initStandardFormatWithSampleRate:16000 channels:1];
  @autoreleasepool {
    AVAudioPCMBuffer *buffer = [[AVAudioPCMBuffer alloc] initWithPCMFormat:format frameCapacity:4800];
    buffer.frameLength = 4800;
    memset(buffer.floatChannelData[0], 0, buffer.frameLength * sizeof(float));
    AVAudioFile *file = [[AVAudioFile alloc] initForWriting:[NSURL fileURLWithPath:path] settings:format.settings error:NULL];
    require([file writeFromBuffer:buffer error:NULL], @"write 300 ms of silent audio");
  }

  @try {
    NSArray *queue = @[@{@"id": @"31", @"path": path, @"title": @"First"},
                       @{@"id": @"18", @"path": [directory stringByAppendingPathComponent:@"removed.caf"]},
                       @{@"id": @"7", @"path": path, @"title": @"Last"}];
    NSData *data = [NSJSONSerialization dataWithJSONObject:queue options:0 error:NULL];
    NSString *json = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
    notifications = [NSMutableArray new];
    desktop_music_set_state_callback(recordState);
    require(desktop_music_play_queue(json.UTF8String), @"start the first queued track");
    require(desktop_music_control(0, 0), @"pause playback");
    require(![readState(desktop_music_state())[@"playing?"] boolValue], @"paused status is visible");
    require(MPRemoteCommandCenter.sharedCommandCenter.togglePlayPauseCommand.enabled,
            @"remote controls remain available while paused");
    [NSRunLoop.currentRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:0.4]];
    require(notifications.count == 0, @"pausing does not advance the queue");
    require(desktop_music_control(1, 0), @"resume the same track");
    NSDate *deadline = [NSDate dateWithTimeIntervalSinceNow:4];
    while (notifications.count < 2 && deadline.timeIntervalSinceNow > 0) {
      [NSRunLoop.currentRunLoop runUntilDate:[NSDate dateWithTimeIntervalSinceNow:0.02]];
    }
    require(notifications.count == 2, @"native playback pushes the transition and the stop without a WebView");
    require([notifications[0][@"track-id"] isEqual:@"7"] && [notifications[0][@"playing?"] boolValue],
            @"natural completion skips the removed file and plays the last track");
    NSDictionary *last = notifications[1];
    require([last[@"track-id"] isEqual:@"7"] && ![last[@"playing?"] boolValue] &&
            [last[@"position-ms"] isEqual:last[@"duration-ms"]], @"the last track stops at the end without wrapping");
    require(!MPRemoteCommandCenter.sharedCommandCenter.togglePlayPauseCommand.enabled,
            @"finished queues release their media controls");
  } @finally {
    desktop_music_set_state_callback(NULL);
    notifications = nil;
    [files removeItemAtPath:directory error:NULL];
  }
}
