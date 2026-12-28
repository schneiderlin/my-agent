#import <AVFoundation/AVFoundation.h>
#import <MediaPlayer/MediaPlayer.h>
#include <math.h>

typedef void (*MusicStateCallback)(const char *);

// Queue, player, and callbacks are confined to the main thread and outlive
// the WebView document. Queue entries are resolved by the Runner, not JS.
static AVAudioPlayer *player;
static AVPlayer *streamPlayer;
static BOOL streamPlaying, streamFailed;
static id streamEndObserver, streamErrorObserver;
static NSArray<NSDictionary *> *queue;
static NSUInteger trackIndex;
static BOOL ended;
static unsigned long long sequence;
static MusicStateCallback stateCallback;

@interface MusicDelegate : NSObject <AVAudioPlayerDelegate>
@end

static NSString *trackString(NSDictionary *track, NSString *key) {
  id value = track[key];
  return [value isKindOfClass:NSString.class] ? value : nil;
}

static BOOL liveStream(void) {
  return streamPlayer && [queue[trackIndex][@"live?"] boolValue];
}

static double seconds(CMTime time) {
  double value = CMTimeGetSeconds(time);
  return isfinite(value) ? fmax(0, value) : 0;
}

static double duration(void) {
  return streamPlayer ? seconds(streamPlayer.currentItem.duration) : player.duration;
}

static BOOL playing(void) {
  return streamPlayer ? streamPlaying && !streamFailed : player.isPlaying;
}

static double position(void) {
  if (ended && !streamFailed) return duration();
  return streamPlayer ? seconds(streamPlayer.currentTime) : player.currentTime;
}

static void updateNowPlaying(void);

const char *desktop_music_state(void) {
  if (!player && !streamPlayer) return "null";
  // Item load failures can happen before a did-fail-to-play-to-end notification.
  if (streamPlayer.currentItem.status == AVPlayerItemStatusFailed && !streamFailed) {
    streamFailed = ended = YES;
    streamPlaying = NO;
    updateNowPlaying();
  }
  NSDictionary *track = queue[trackIndex];
  NSMutableDictionary *state = [@{@"track-id": trackString(track, @"id") ?: @"",
                                  @"playing?": @(playing()), @"position-ms": @(llround(position() * 1000)),
                                  @"duration-ms": @(llround(duration() * 1000)), @"sequence": @(++sequence)} mutableCopy];
  if (streamPlayer) {
    state[@"title"] = trackString(track, @"title");
    state[@"artist"] = trackString(track, @"artist");
    state[@"failed?"] = @(streamFailed);
    if (liveStream()) state[@"live?"] = @YES;
  }
  static NSString *json;
  json = [[NSString alloc] initWithData:[NSJSONSerialization dataWithJSONObject:state options:0 error:NULL]
                              encoding:NSUTF8StringEncoding];
  return json.UTF8String;
}

void desktop_music_set_state_callback(MusicStateCallback callback) {
  stateCallback = callback;
}

static void pushState(void) {
  if (stateCallback) stateCallback(desktop_music_state());
}

static void updateNowPlaying(void) {
  MPRemoteCommandCenter *commands = MPRemoteCommandCenter.sharedCommandCenter;
  MPNowPlayingInfoCenter *center = MPNowPlayingInfoCenter.defaultCenter;
  commands.playCommand.enabled = commands.pauseCommand.enabled = commands.togglePlayPauseCommand.enabled = !ended;
  if (ended) {
    center.playbackState = MPNowPlayingPlaybackStateStopped;
    center.nowPlayingInfo = nil;
    return;
  }
  NSDictionary *track = queue[trackIndex];
  NSMutableDictionary *info = [@{
    MPMediaItemPropertyTitle: trackString(track, @"title") ?: @"",
    MPMediaItemPropertyArtist: trackString(track, @"artist") ?: @"",
    MPMediaItemPropertyAlbumTitle: trackString(track, @"album") ?: @"",
    MPNowPlayingInfoPropertyPlaybackRate: playing() ? @1 : @0
  } mutableCopy];
  if (liveStream()) {
    info[MPNowPlayingInfoPropertyIsLiveStream] = @YES;
  } else {
    info[MPMediaItemPropertyPlaybackDuration] = @(duration());
    info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = @(position());
  }
  center.nowPlayingInfo = info;
  center.playbackState = playing() ? MPNowPlayingPlaybackStatePlaying : MPNowPlayingPlaybackStatePaused;
}

static BOOL startTrack(NSArray<NSDictionary *> *tracks, NSUInteger index);

enum { MusicPause, MusicResume, MusicSeek, MusicToggle };

int desktop_music_control(int control, double positionMs) {
  if ((!player && !streamPlayer) || (streamPlayer && streamFailed)) return 0;
  if (control == MusicToggle) control = playing() ? MusicPause : MusicResume;
  switch (control) {
    case MusicPause:
      [player pause];
      [streamPlayer pause];
      if (liveStream()) [streamPlayer replaceCurrentItemWithPlayerItem:nil];
      streamPlaying = NO;
      break;
    case MusicResume:
      // Reopen a live stream instead of resuming from an old buffer.
      if (liveStream()) return streamPlaying || startTrack(queue, trackIndex);
      if (streamPlayer) {
        if (ended) [streamPlayer seekToTime:kCMTimeZero];
        [streamPlayer play];
        streamPlaying = YES;
      } else {
        if (ended || player.currentTime >= player.duration) player.currentTime = 0;
        if (![player play]) return 0;
      }
      ended = NO;
      break;
    case MusicSeek:
      if (liveStream() || !isfinite(positionMs)) return 0;
      double target = fmin(duration(), fmax(0, positionMs / 1000));
      if (streamPlayer) {
        if (duration() <= 0) return 0;
        AVPlayer *seekingPlayer = streamPlayer;
        [seekingPlayer seekToTime:CMTimeMakeWithSeconds(target, 1000)
                 toleranceBefore:kCMTimeZero toleranceAfter:kCMTimeZero completionHandler:^(BOOL finished) {
          dispatch_async(dispatch_get_main_queue(), ^{
            if (finished && streamPlayer == seekingPlayer) {
              updateNowPlaying();
              pushState();
            }
          });
        }];
      } else {
        player.currentTime = target;
      }
      ended = NO;
      break;
    default: return 0;
  }
  updateNowPlaying();
  return 1;
}

static void registerRemoteCommands(void) {
  static dispatch_once_t once;
  dispatch_once(&once, ^{
    MPRemoteCommandCenter *center = MPRemoteCommandCenter.sharedCommandCenter;
    NSArray<MPRemoteCommand *> *commands = @[center.pauseCommand, center.playCommand, center.togglePlayPauseCommand];
    const int controls[] = {MusicPause, MusicResume, MusicToggle};
    for (NSUInteger i = 0; i < commands.count; i++) {
      int control = controls[i];
      [commands[i] addTargetWithHandler:^MPRemoteCommandHandlerStatus(MPRemoteCommandEvent *event) {
        (void)event;
        dispatch_async(dispatch_get_main_queue(), ^{
          if (!ended && desktop_music_control(control, 0)) pushState();
        });
        return MPRemoteCommandHandlerStatusSuccess;
      }];
    }
  });
}

static void stopStream(void) {
  if (!streamPlayer) return;
  [streamPlayer pause];
  [NSNotificationCenter.defaultCenter removeObserver:streamEndObserver];
  [NSNotificationCenter.defaultCenter removeObserver:streamErrorObserver];
  streamEndObserver = streamErrorObserver = nil;
  streamPlayer = nil;
  streamPlaying = streamFailed = NO;
}

static BOOL startStream(NSArray<NSDictionary *> *tracks, NSUInteger index, NSURL *url) {
  [player stop];
  player = nil;
  stopStream();
  AVPlayerItem *item = [AVPlayerItem playerItemWithURL:url];
  streamPlayer = [AVPlayer playerWithPlayerItem:item];
  queue = tracks;
  trackIndex = index;
  ended = NO;
  streamPlaying = YES;
  void (^finished)(NSNotification *) = ^(NSNotification *notification) {
    // Dispatch asynchronously and ignore notifications from a replaced item.
    dispatch_async(dispatch_get_main_queue(), ^{
      if (notification.object != streamPlayer.currentItem) return;
      streamFailed = liveStream() || [notification.name isEqualToString:AVPlayerItemFailedToPlayToEndTimeNotification];
      streamPlaying = NO;
      ended = YES;
      updateNowPlaying();
      pushState();
    });
  };
  NSNotificationCenter *center = NSNotificationCenter.defaultCenter;
  streamEndObserver = [center addObserverForName:AVPlayerItemDidPlayToEndTimeNotification object:item queue:nil usingBlock:finished];
  streamErrorObserver = [center addObserverForName:AVPlayerItemFailedToPlayToEndTimeNotification object:item queue:nil usingBlock:finished];
  [streamPlayer play];
  registerRemoteCommands();
  updateNowPlaying();
  return YES;
}

static BOOL startTrack(NSArray<NSDictionary *> *tracks, NSUInteger index) {
  NSString *stream = trackString(tracks[index], @"stream-url");
  if (stream) {
    NSURL *url = [NSURL URLWithString:stream];
    NSString *host = url.host;
    BOOL allowed = [tracks[index][@"live?"] boolValue]
        ? [host isEqualToString:@"stream.srg-ssr.ch"] || [host isEqualToString:@"kexp.streamguys1.com"]
        : [host isEqualToString:@"api.audius.co"];
    return [url.scheme isEqualToString:@"https"] && allowed && startStream(tracks, index, url);
  }
  NSString *file = trackString(tracks[index], @"path");
  // A queued path might have been replaced with a symlink since it was validated.
  if (!file || ![file isEqualToString:file.stringByResolvingSymlinksInPath]) return NO;
  AVAudioPlayer *next = [[AVAudioPlayer alloc] initWithContentsOfURL:[NSURL fileURLWithPath:file] error:NULL];
  if (![next play]) return NO;
  static MusicDelegate *delegate;
  if (!delegate) delegate = [MusicDelegate new];
  next.delegate = delegate;
  stopStream();
  [player stop];
  player = next;
  queue = tracks;
  trackIndex = index;
  ended = NO;
  registerRemoteCommands();
  updateNowPlaying();
  return YES;
}

int desktop_music_play_queue(const char *tracksJSON) {
  NSData *data = [[NSString stringWithUTF8String:tracksJSON] dataUsingEncoding:NSUTF8StringEncoding];
  NSArray *tracks = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:NULL] : nil;
  return tracks.count > 0 && startTrack(tracks, 0);
}

@implementation MusicDelegate
- (void)audioPlayerDidFinishPlaying:(AVAudioPlayer *)finished successfully:(BOOL)success {
  if (!NSThread.isMainThread) {
    dispatch_async(dispatch_get_main_queue(), ^{ [self audioPlayerDidFinishPlaying:finished successfully:success]; });
    return;
  }
  if (finished != player) return;
  for (NSUInteger i = trackIndex + 1; i < queue.count; i++) {
    if (startTrack(queue, i)) {
      pushState();
      return;
    }
  }
  ended = YES;
  updateNowPlaying();
  pushState();
}
@end
