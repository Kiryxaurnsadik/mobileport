#import <UIKit/UIKit.h>

/**
 * AtlantWorld loading screen shown over the game until Minecraft is ready: AtlantWorld
 * screenshots that slowly pan and change, the logo, tips, and the loading step read from the
 * game log. Covers the black window and the vanilla loading screen.
 */
@interface AWLoadingOverlay : UIView
/// Shows the overlay in view; covered views stay invisible until loading ends.
+ (void)attachTo:(UIView *)view covering:(NSArray<UIView *> *)covered;
/// Feeds one chunk of game log output (any thread).
+ (void)feedLog:(const char *)text;
@end
