#import <UIKit/UIKit.h>

/**
 * Looks for a newer iOS build in the GitHub releases of Kiryxaurnsadik/mobileport
 * (tags ios-build-N, N = CI run number = CFBundleVersion) and offers to install it through
 * TrollStore, AltStore or SideStore. iOS does not let an app replace itself.
 */
@interface AWUpdateChecker : NSObject
/// quiet = no message when up to date or offline (automatic check at start).
+ (void)checkFrom:(UIViewController *)vc quiet:(BOOL)quiet;
@end
