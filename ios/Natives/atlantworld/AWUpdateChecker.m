#import "AWUpdateChecker.h"
#import "LauncherPreferences.h"

static NSString *const AWReleases = @"https://api.github.com/repos/Kiryxaurnsadik/mobileport/releases?per_page=40";
static NSString *const AWTagPrefix = @"ios-build-";

@implementation AWUpdateChecker

+ (int)currentBuild {
    return [NSBundle.mainBundle.infoDictionary[@"CFBundleVersion"] intValue];
}

+ (void)say:(NSString *)text from:(UIViewController *)vc {
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"Обновления" message:text preferredStyle:UIAlertControllerStyleAlert];
    [alert addAction:[UIAlertAction actionWithTitle:@"OK" style:UIAlertActionStyleCancel handler:nil]];
    [vc presentViewController:alert animated:YES completion:nil];
}

+ (void)checkFrom:(UIViewController *)vc quiet:(BOOL)quiet {
    int current = self.currentBuild;
    if (quiet && current <= 0) return; // local builds do not update
    NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:[NSURL URLWithString:AWReleases]];
    [request setValue:@"application/vnd.github+json" forHTTPHeaderField:@"Accept"];
    request.timeoutInterval = 15;
    [[NSURLSession.sharedSession dataTaskWithRequest:request completionHandler:^(NSData *data, NSURLResponse *response, NSError *error) {
        NSArray *releases = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
        NSDictionary *best;
        int bestBuild = 0;
        if ([releases isKindOfClass:NSArray.class]) {
            for (NSDictionary *r in releases) {
                if (![r isKindOfClass:NSDictionary.class]) continue;
                NSString *tag = r[@"tag_name"];
                if (![tag isKindOfClass:NSString.class] || ![tag hasPrefix:AWTagPrefix] || [r[@"draft"] boolValue]) continue;
                int build = [[tag substringFromIndex:AWTagPrefix.length] intValue];
                if (build > bestBuild) {
                    bestBuild = build;
                    best = r;
                }
            }
        }
        dispatch_async(dispatch_get_main_queue(), ^{
            if (!best) {
                if (!quiet) [self say:@"Не удалось проверить обновления. Проверьте интернет." from:vc];
            } else if (bestBuild <= current) {
                if (!quiet) [self say:[NSString stringWithFormat:@"У вас последняя версия (сборка %d).", current] from:vc];
            } else {
                [self offer:best build:bestBuild from:vc];
            }
        });
    }] resume];
}

+ (NSString *)assetURL:(NSDictionary *)release suffix:(NSString *)suffix {
    for (NSDictionary *a in release[@"assets"]) {
        NSString *name = a[@"name"];
        if ([name isKindOfClass:NSString.class] && [name hasSuffix:suffix]) return a[@"browser_download_url"];
    }
    return nil;
}

+ (void)open:(NSString *)url {
    if (url) [UIApplication.sharedApplication openURL:[NSURL URLWithString:url] options:@{} completionHandler:nil];
}

+ (NSString *)escape:(NSString *)url {
    return [url stringByAddingPercentEncodingWithAllowedCharacters:NSCharacterSet.alphanumericCharacterSet];
}

+ (void)offer:(NSDictionary *)release build:(int)build from:(UIViewController *)vc {
    NSString *ipa = [self assetURL:release suffix:@"-ios.ipa"];
    NSString *tipa = [self assetURL:release suffix:@"-trollstore.tipa"];
    NSString *page = release[@"html_url"];
    NSString *message = [NSString stringWithFormat:@"Доступна сборка %d (у вас %d).\n\nМир, настройки и аккаунты сохранятся.", build, self.currentBuild];
    UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"Новая версия AtlantWorld Mobile"
        message:message preferredStyle:UIAlertControllerStyleAlert];
    // Installed with TrollStore: the app runs without a sandbox.
    BOOL trollstore = getEntitlementValue(@"com.apple.private.security.no-sandbox");
    if (tipa && trollstore) {
        [alert addAction:[UIAlertAction actionWithTitle:@"Установить через TrollStore" style:UIAlertActionStyleDefault handler:^(UIAlertAction *a) {
            [self open:[@"apple-magnifier://install?url=" stringByAppendingString:[self escape:tipa]]];
        }]];
    }
    if (ipa) {
        [alert addAction:[UIAlertAction actionWithTitle:@"Установить через SideStore" style:UIAlertActionStyleDefault handler:^(UIAlertAction *a) {
            [self open:[@"sidestore://install?url=" stringByAppendingString:[self escape:ipa]]];
        }]];
        [alert addAction:[UIAlertAction actionWithTitle:@"Установить через AltStore" style:UIAlertActionStyleDefault handler:^(UIAlertAction *a) {
            [self open:[@"altstore://install?url=" stringByAppendingString:[self escape:ipa]]];
        }]];
    }
    if (page) {
        [alert addAction:[UIAlertAction actionWithTitle:@"Открыть страницу загрузки" style:UIAlertActionStyleDefault handler:^(UIAlertAction *a) {
            [self open:page];
        }]];
    }
    [alert addAction:[UIAlertAction actionWithTitle:@"Позже" style:UIAlertActionStyleCancel handler:nil]];
    [vc presentViewController:alert animated:YES completion:nil];
}

@end
