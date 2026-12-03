#import "AWPixelButton.h"

static UIColor *argb(uint32_t c) {
    return [UIColor colorWithRed:((c >> 16) & 0xFF) / 255.0 green:((c >> 8) & 0xFF) / 255.0
        blue:(c & 0xFF) / 255.0 alpha:((c >> 24) & 0xFF) / 255.0];
}

@implementation AWPixelButton

+ (NSDictionary<NSString *, NSString *> *)icons {
    static NSDictionary *icons;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        icons = @{
        @"attack": @"..........##.........###........###........###........###....#...###.....##.###.......####.........##.........####.......##..##.....##..........",
        @"center": @".................##.........####.......######.....########...##########..##########...########.....######.......####.........##.................",
        @"chat": @".............##########.##############........################......################.##########...###.........##..........#.....................",
        @"close": @".............##......##..###....###...###..###.....######.......####........####.......######.....###..###...###....###..##......##.............",
        @"down": @"................####........####........####........####........####.....##########...########.....######.......####.........##.................",
        @"emote": @"..########...#........#.#..##..##..##..##..##..##..........##..........##.#......#.##..#....#..##...####...#.#........#...########..............",
        @"inventory": @".............................................................##..##..##..##..##..##.............................................................",
        @"jump": @".............##########..##########..................##.........####.......######.....########...##########.....####........####........####....",
        @"keyboard": @"........................#############..........##.#.#.#.#..##..........##.#.#.#.#..##..........##..######..##..........#############............",
        @"left": @".................#..........##.........###........#########..##########..##########...#########....###..........##...........#..................",
        @"menu": @".........................##########..##########..............##########..##########..............##########..##########.........................",
        @"mic": @"....####.......######......######......######......######....#.######.#..#..####..#...#......#.....######........##........######...............",
        @"mute": @"#...####.....#.######.....#.#####......#.####.......#.###....#.#.#.##.#..#..#.#...#...#....#.#.....####.#........##..#.....######.#............#",
        @"pause": @"..............###..###....###..###....###..###....###..###....###..###....###..###....###..###....###..###....###..###....###..###..............",
        @"player": @"....####........####........####........####..................########...##########..#.######.#..#.######.#....##..##......##..##......##..##...",
        @"right": @"..................#...........##..........###....#########...##########..##########..#########........###.........##..........#.................",
        @"sneak": @"....####........####........####.....##########...########.....######.......####.........##..................##########..##########.............",
        @"sprint": @".............##...##......##...##......##...##......##...##......##...##.....##...##....##...##....##...##....##...##....##...##................",
        @"up": @".................##.........####.......######.....########...##########.....####........####........####........####........####................",
        @"use": @"................####......##....##....#......#...#...##...#..#..####..#..#..####..#..#...##...#...#......#....##....##......####................",
        @"vehicle": @"..............#######.....#######.....##..........##..........######......######......##..........##..........##..........##....................",
        };
    });
    return icons;
}

+ (BOOL)isStyled:(NSString *)name {
    if (![name isKindOfClass:NSString.class] || name.length < 2) return NO;
    unichar c = [name characterAtIndex:0];
    return c == '@' || c == '#';
}

+ (NSString *)labelForName:(NSString *)name {
    if (![self isStyled:name]) return name;
    return [name hasPrefix:@"@"] ? @"" : [name substringFromIndex:1];
}

+ (BOOL)isAccent:(int)bg {
    int r = (bg >> 16) & 0xFF, g = (bg >> 8) & 0xFF, b = bg & 0xFF;
    return r > 200 && g > 80 && g < 160 && b < 80;
}

+ (UIColor *)textColorAccent:(BOOL)accent {
    return accent ? argb(0xFFFFFFFF) : argb(0xF0262A30);
}

+ (UIImage *)imageForName:(NSString *)name size:(CGSize)size pressed:(BOOL)pressed accent:(BOOL)accent {
    if (size.width < 2 || size.height < 2) return nil;
    static NSCache *cache;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ cache = [NSCache new]; });
    NSString *key = [NSString stringWithFormat:@"%@|%.0fx%.0f|%d%d", name, size.width, size.height, pressed, accent];
    UIImage *cached = [cache objectForKey:key];
    if (cached) return cached;

    // Draw in screen pixels so the art stays crisp.
    CGFloat scale = UIScreen.mainScreen.scale;
    int w = (int)round(size.width * scale), h = (int)round(size.height * scale);
    UIGraphicsImageRendererFormat *format = [UIGraphicsImageRendererFormat preferredFormat];
    format.scale = 1;
    format.opaque = NO;
    UIGraphicsImageRenderer *renderer = [[UIGraphicsImageRenderer alloc] initWithSize:CGSizeMake(w, h) format:format];
    NSString *iconId = [name hasPrefix:@"@"] ? [name substringFromIndex:1] : nil;
    NSString *icon = iconId ? self.icons[iconId] : nil;
    UIImage *image = [renderer imageWithActions:^(UIGraphicsImageRendererContext *ctx) {
        CGContextRef c = ctx.CGContext;
        void (^fill)(int, int, int, int, uint32_t) = ^(int l, int t, int r, int b, uint32_t color) {
            if (r <= l || b <= t) return;
            CGContextSetFillColorWithColor(c, argb(color).CGColor);
            CGContextFillRect(c, CGRectMake(l, t, r - l, b - t));
        };
        int u = MAX(1, (int)round(MIN(w, h) / 22.0));
        int edge = pressed ? u : 2 * u;
        fill(u, 0, w - u, h, 0xE6262A30);
        fill(0, u, w, h - u, 0xE6262A30);
        int top = u + (pressed ? u : 0);
        uint32_t body = accent ? (pressed ? 0xF0FB9A55 : 0xD8F97316) : (pressed ? 0xB0CDD3DA : 0x8CA7ADB5);
        fill(u, top, w - u, h - u, body);
        fill(u, top, w - u, top + u, 0x66FFFFFF);
        fill(u, h - u - edge, w - u, h - u, accent ? 0xD8A84A0B : 0xB0545A63);
        if (icon.length != 144) return;
        int area = MIN(w - 4 * u, h - 3 * u - edge);
        int g = MAX(1, area / 14);
        int sz = 12 * g;
        int x0 = (w - sz) / 2;
        int y0 = top + (h - u - edge - top - sz) / 2;
        CGContextSetFillColorWithColor(c, [self textColorAccent:accent].CGColor);
        for (int y = 0; y < 12; y++) {
            for (int x = 0; x < 12; x++) {
                if ([icon characterAtIndex:y * 12 + x] == '#') {
                    CGContextFillRect(c, CGRectMake(x0 + x * g, y0 + y * g, g, g));
                }
            }
        }
    }];
    image = [UIImage imageWithCGImage:image.CGImage scale:scale orientation:UIImageOrientationUp];
    [cache setObject:image forKey:key];
    return image;
}

@end
