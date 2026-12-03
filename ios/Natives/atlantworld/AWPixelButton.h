#import <UIKit/UIKit.h>

/**
 * AtlantWorld pixel-art touch buttons (same artwork as the Android PixelButtonStyle):
 * a translucent grey tile with a dark outline, cut corners and a darker bottom edge.
 * A control named "@id" shows that 12x12 icon, "#text" shows the text on the tile.
 */
@interface AWPixelButton : NSObject
+ (BOOL)isStyled:(NSString *)name;
/// Title the button should show: "" for icons, the text without "#" otherwise.
+ (NSString *)labelForName:(NSString *)name;
/// Orange tile for buttons whose layout colour is orange (F, Команды).
+ (BOOL)isAccent:(int)argb;
+ (UIColor *)textColorAccent:(BOOL)accent;
+ (UIImage *)imageForName:(NSString *)name size:(CGSize)size pressed:(BOOL)pressed accent:(BOOL)accent;
@end
