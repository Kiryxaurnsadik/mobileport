#import <Foundation/Foundation.h>

/**
 * AtlantWorld Mobile (unofficial port), iOS side.
 * Downloads the same client files the AtlantWorld PC launcher uses
 * (launcher.atlantworld.com/meta/manifest) into one game folder and keeps
 * an "AtlantWorld" profile pointing at it. It does not use the PC launcher's launch token.
 */
@interface AWInstaller : NSObject

/// Profile name in launcher_profiles.json.
+ (NSString *)profileName;

/// Creates the AtlantWorld profile, controls and defaults on first start, selects it.
+ (void)ensureProfile;

+ (BOOL)isAtlantWorldProfile:(NSString *)profileName;

/// Whether the player has already picked a texture quality.
+ (BOOL)qualityChosen;
+ (NSString *)quality;
+ (void)setQuality:(NSString *)quality;
/// Ordered quality ids and their Russian titles.
+ (NSArray<NSArray<NSString *> *> *)qualityOptions;
/// Lighter video settings written to options.txt on every launch (default on).
@property(class, nonatomic) BOOL liteMode;

/**
 * Brings the game folder up to date with the server manifest. Blocking, call it off the
 * main thread. Archives whose hash did not change are skipped.
 * @return the version id to launch, or nil with *error set.
 */
+ (NSString *)installOrUpdateWithProgress:(void (^)(double fraction, NSString *status))progress
                                    error:(NSError **)error;

/// Opens the chat, types the command (e.g. "/sit") and presses Enter.
+ (void)sendChatCommand:(NSString *)command;

@end
