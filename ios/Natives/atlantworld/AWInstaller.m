#import <CommonCrypto/CommonDigest.h>
#import "AWInstaller.h"
#import "LauncherPreferences.h"
#import "PLProfiles.h"
#import "UnzipKit.h"
#import "utils.h"
#import "glfw_keycodes.h"

static NSString *const AWApi = @"https://launcher.atlantworld.com";
static NSString *const AWProfile = @"AtlantWorld";
static NSString *const AWInstanceDir = @"custom_gamedir/atlantworld";
static NSString *const AWStateFile = @".atlantworld-state.json";
static NSString *const AWFallbackMC = @"1.21.11";
static NSString *const AWFallbackLoader = @"0.19.3";
static NSString *const AWControlFile = @"atlantworld.json";
static NSString *const AWOptimizerJar = @"aw-mobile-optimizer.jar";
/// Bump to unpack mods.zip / resourcepacks.zip again after a change in how they are laid out.
static const int AWModsLayout = 2;
static const int AWRPLayout = 2;
/// Bump when the bundled control layouts change, so they are copied again.
static const int AWControlsVersion = 2;

static NSString *const PrefQuality = @"atlantworld.pack_quality";
static NSString *const PrefQualityChosen = @"atlantworld.quality_chosen";
static NSString *const PrefAllowShaders = @"atlantworld.allow_shaders";
static NSString *const PrefLiteMode = @"atlantworld.lite_mode";
static NSString *const PrefControlsVersion = @"atlantworld.controls_version";

#pragma mark - Small blocking downloader with progress

@interface AWDownload : NSObject <NSURLSessionDownloadDelegate>
@property(nonatomic, copy) void (^onProgress)(int64_t done, int64_t total);
@property(nonatomic) NSString *destination;
@property(nonatomic) NSError *error;
@property(nonatomic) dispatch_semaphore_t done;
@end

@implementation AWDownload

- (void)URLSession:(NSURLSession *)session downloadTask:(NSURLSessionDownloadTask *)task
      didWriteData:(int64_t)written totalBytesWritten:(int64_t)total totalBytesExpectedToWrite:(int64_t)expected {
    if (self.onProgress) self.onProgress(total, expected);
}

- (void)URLSession:(NSURLSession *)session downloadTask:(NSURLSessionDownloadTask *)task didFinishDownloadingToURL:(NSURL *)location {
    NSHTTPURLResponse *response = (NSHTTPURLResponse *)task.response;
    if ([response isKindOfClass:NSHTTPURLResponse.class] && response.statusCode >= 400) {
        self.error = [NSError errorWithDomain:@"AtlantWorld" code:response.statusCode
            userInfo:@{NSLocalizedDescriptionKey: [NSString stringWithFormat:@"HTTP %ld: %@", (long)response.statusCode, task.originalRequest.URL]}];
        return;
    }
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:self.destination.stringByDeletingLastPathComponent withIntermediateDirectories:YES attributes:nil error:nil];
    [fm removeItemAtPath:self.destination error:nil];
    NSError *error;
    if (![fm moveItemAtURL:location toURL:[NSURL fileURLWithPath:self.destination] error:&error]) {
        self.error = error;
    }
}

- (void)URLSession:(NSURLSession *)session task:(NSURLSessionTask *)task didCompleteWithError:(NSError *)error {
    if (error && !self.error) self.error = error;
    dispatch_semaphore_signal(self.done);
}

@end

@implementation AWInstaller

#pragma mark - Paths and prefs

+ (NSString *)profileName {
    return AWProfile;
}

+ (BOOL)isAtlantWorldProfile:(NSString *)profileName {
    return [profileName isEqualToString:AWProfile];
}

+ (NSString *)gameDir {
    return @(getenv("GAME_DIR"));
}

+ (NSString *)instanceDir {
    return [self.gameDir stringByAppendingPathComponent:AWInstanceDir];
}

+ (NSUserDefaults *)prefs {
    return NSUserDefaults.standardUserDefaults;
}

+ (NSArray<NSArray<NSString *> *> *)qualityOptions {
    return @[
        @[@"low", @"Низкое — для слабых iPhone (до 3 ГБ ОЗУ)"],
        @[@"medium", @"Среднее — рекомендуется"],
        @[@"high", @"Высокое — iPad и iPhone Pro"],
        @[@"original", @"Оригинальное — как на ПК (много памяти)"]
    ];
}

+ (BOOL)liteMode {
    return ![self.prefs objectForKey:PrefLiteMode] || [self.prefs boolForKey:PrefLiteMode];
}

+ (void)setLiteMode:(BOOL)liteMode {
    [self.prefs setBool:liteMode forKey:PrefLiteMode];
}

+ (BOOL)qualityChosen {
    return [self.prefs boolForKey:PrefQualityChosen];
}

+ (NSString *)quality {
    return [self.prefs stringForKey:PrefQuality] ?: @"medium";
}

+ (void)setQuality:(NSString *)quality {
    [self.prefs setObject:quality forKey:PrefQuality];
    [self.prefs setBool:YES forKey:PrefQualityChosen];
}

/// {largest sprite side, largest shrink factor} for the optimizer mod.
+ (NSArray<NSNumber *> *)qualityLimits {
    NSString *q = self.quality;
    if ([q isEqualToString:@"low"]) return @[@64, @8];
    if ([q isEqualToString:@"high"]) return @[@256, @2];
    if ([q isEqualToString:@"original"]) return @[@0, @1];
    return @[@128, @4];
}

#pragma mark - First start

+ (void)ensureProfile {
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:self.instanceDir withIntermediateDirectories:YES attributes:nil error:nil];
    [self installControls];

    PLProfiles *profiles = PLProfiles.current;
    NSMutableDictionary *profile = [profiles.profiles[AWProfile] mutableCopy];
    BOOL created = profile == nil;
    if (!profile) profile = [NSMutableDictionary new];
    profile[@"name"] = AWProfile;
    profile[@"gameDir"] = [@"./" stringByAppendingString:AWInstanceDir];
    if ([profile[@"lastVersionId"] length] == 0) {
        profile[@"lastVersionId"] = [NSString stringWithFormat:@"fabric-loader-%@-%@", AWFallbackLoader, AWFallbackMC];
    }
    if ([profile[@"defaultTouchCtrl"] length] == 0) {
        profile[@"defaultTouchCtrl"] = AWControlFile;
    }
    NSString *icon = [NSBundle.mainBundle pathForResource:@"server_icon" ofType:@"png" inDirectory:@"atlantworld"];
    NSData *iconData = icon ? [NSData dataWithContentsOfFile:icon] : nil;
    if (iconData) {
        profile[@"icon"] = [@"data:image/png;base64," stringByAppendingString:[iconData base64EncodedStringWithOptions:0]];
    }
    profiles.profiles[AWProfile] = profile;
    // A fresh install starts on AtlantWorld; a player who picked another profile keeps it.
    if (created || profiles.selectedProfileName.length == 0 || !profiles.profiles[profiles.selectedProfileName]) {
        profiles.selectedProfileName = AWProfile;
    }
    [profiles save];

    if (![self.prefs boolForKey:@"atlantworld.defaults_applied"]) {
        [self.prefs setBool:YES forKey:@"atlantworld.defaults_applied"];
        // Simple Voice Chat needs the microphone; AtlantWorld controls by default.
        setPrefObject(@"video.allow_microphone", @YES);
        setPrefObject(@"control.default_ctrl", AWControlFile);
    }
}

+ (void)installControls {
    if ([self.prefs integerForKey:PrefControlsVersion] == AWControlsVersion) return;
    NSString *src = [NSBundle.mainBundle.bundlePath stringByAppendingPathComponent:@"atlantworld/controlmap"];
    NSString *dst = [NSString stringWithFormat:@"%s/controlmap", getenv("AME_HOME")];
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:dst withIntermediateDirectories:YES attributes:nil error:nil];
    for (NSString *name in [fm contentsOfDirectoryAtPath:src error:nil]) {
        NSString *to = [dst stringByAppendingPathComponent:name];
        [fm removeItemAtPath:to error:nil];
        [fm copyItemAtPath:[src stringByAppendingPathComponent:name] toPath:to error:nil];
    }
    [self.prefs setInteger:AWControlsVersion forKey:PrefControlsVersion];
}

#pragma mark - Network helpers

+ (NSData *)getData:(NSString *)url error:(NSError **)error {
    NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:[NSURL URLWithString:url]];
    request.timeoutInterval = 30;
    [request setValue:@"AtlantWorld-Mobile-iOS (unofficial)" forHTTPHeaderField:@"User-Agent"];
    __block NSData *result;
    __block NSError *failure;
    dispatch_semaphore_t sem = dispatch_semaphore_create(0);
    [[NSURLSession.sharedSession dataTaskWithRequest:request completionHandler:^(NSData *data, NSURLResponse *response, NSError *err) {
        NSInteger code = [response isKindOfClass:NSHTTPURLResponse.class] ? ((NSHTTPURLResponse *)response).statusCode : 200;
        if (err) {
            failure = err;
        } else if (code >= 400) {
            failure = [NSError errorWithDomain:@"AtlantWorld" code:code
                userInfo:@{NSLocalizedDescriptionKey: [NSString stringWithFormat:@"HTTP %ld: %@", (long)code, url]}];
        } else {
            result = data;
        }
        dispatch_semaphore_signal(sem);
    }] resume];
    dispatch_semaphore_wait(sem, DISPATCH_TIME_FOREVER);
    if (!result && error) *error = failure;
    return result;
}

+ (id)getJSON:(NSString *)url error:(NSError **)error {
    NSData *data = [self getData:url error:error];
    if (!data) return nil;
    return [NSJSONSerialization JSONObjectWithData:data options:NSJSONReadingMutableContainers error:error];
}

+ (BOOL)download:(NSString *)url to:(NSString *)path progress:(void (^)(int64_t, int64_t))progress error:(NSError **)error {
    AWDownload *dl = [AWDownload new];
    dl.destination = path;
    dl.onProgress = progress;
    dl.done = dispatch_semaphore_create(0);
    NSURLSession *session = [NSURLSession sessionWithConfiguration:NSURLSessionConfiguration.defaultSessionConfiguration
        delegate:dl delegateQueue:nil];
    NSMutableURLRequest *request = [NSMutableURLRequest requestWithURL:[NSURL URLWithString:url]];
    [request setValue:@"AtlantWorld-Mobile-iOS (unofficial)" forHTTPHeaderField:@"User-Agent"];
    [[session downloadTaskWithRequest:request] resume];
    dispatch_semaphore_wait(dl.done, DISPATCH_TIME_FOREVER);
    [session finishTasksAndInvalidate];
    if (dl.error) {
        if (error) *error = dl.error;
        return NO;
    }
    return YES;
}

+ (NSString *)hashFile:(NSString *)path sha1:(BOOL)sha1 {
    NSFileHandle *handle = [NSFileHandle fileHandleForReadingAtPath:path];
    if (!handle) return nil;
    CC_SHA256_CTX ctx256;
    CC_SHA1_CTX ctx1;
    if (sha1) CC_SHA1_Init(&ctx1); else CC_SHA256_Init(&ctx256);
    while (YES) {
        @autoreleasepool {
            NSData *chunk = [handle readDataOfLength:1 << 20];
            if (chunk.length == 0) break;
            if (sha1) CC_SHA1_Update(&ctx1, chunk.bytes, (CC_LONG)chunk.length);
            else CC_SHA256_Update(&ctx256, chunk.bytes, (CC_LONG)chunk.length);
        }
    }
    [handle closeFile];
    unsigned char digest[CC_SHA256_DIGEST_LENGTH];
    int len = sha1 ? CC_SHA1_DIGEST_LENGTH : CC_SHA256_DIGEST_LENGTH;
    if (sha1) CC_SHA1_Final(digest, &ctx1); else CC_SHA256_Final(digest, &ctx256);
    NSMutableString *hex = [NSMutableString new];
    for (int i = 0; i < len; i++) [hex appendFormat:@"%02x", digest[i]];
    return hex;
}

+ (NSError *)errorWithText:(NSString *)text {
    return [NSError errorWithDomain:@"AtlantWorld" code:1 userInfo:@{NSLocalizedDescriptionKey: text}];
}

#pragma mark - Zip helpers

/// Streams one archive entry to a file, so big resource packs never sit in memory.
+ (BOOL)archive:(UZKArchive *)archive extract:(NSString *)entry to:(NSString *)path error:(NSError **)error {
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:path.stringByDeletingLastPathComponent withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *tmp = [path stringByAppendingString:@".part"];
    [fm createFileAtPath:tmp contents:nil attributes:nil];
    NSFileHandle *out = [NSFileHandle fileHandleForWritingAtPath:tmp];
    if (!out) {
        if (error) *error = [self errorWithText:[@"Не удалось записать " stringByAppendingString:path]];
        return NO;
    }
    BOOL ok = [archive extractBufferedDataFromFile:entry error:error action:^(NSData *chunk, CGFloat pct) {
        [out writeData:chunk];
    }];
    [out closeFile];
    if (!ok) {
        [fm removeItemAtPath:tmp error:nil];
        return NO;
    }
    [fm removeItemAtPath:path error:nil];
    return [fm moveItemAtPath:tmp toPath:path error:error];
}

/// Unpacks a whole archive below target, refusing entries that escape it.
+ (BOOL)unzip:(NSString *)zip to:(NSString *)target overwrite:(BOOL)overwrite error:(NSError **)error {
    UZKArchive *archive = [[UZKArchive alloc] initWithPath:zip error:error];
    if (!archive) return NO;
    NSArray<UZKFileInfo *> *infos = [archive listFileInfo:error];
    if (!infos) return NO;
    NSString *root = [target.stringByStandardizingPath stringByAppendingString:@"/"];
    NSFileManager *fm = NSFileManager.defaultManager;
    for (UZKFileInfo *info in infos) {
        NSString *out = [target stringByAppendingPathComponent:info.filename].stringByStandardizingPath;
        if (![out hasPrefix:root]) {
            if (error) *error = [self errorWithText:[@"Bad zip entry " stringByAppendingString:info.filename]];
            return NO;
        }
        if (info.isDirectory) {
            [fm createDirectoryAtPath:out withIntermediateDirectories:YES attributes:nil error:nil];
            continue;
        }
        if (!overwrite && [fm fileExistsAtPath:out]) continue;
        if (![self archive:archive extract:info.filename to:out error:error]) return NO;
    }
    return YES;
}

#pragma mark - Install

+ (int)compareVersion:(NSString *)a with:(NSString *)b {
    NSCharacterSet *sep = [NSCharacterSet characterSetWithCharactersInString:@".+-"];
    NSArray *x = [a componentsSeparatedByCharactersInSet:sep], *y = [b componentsSeparatedByCharactersInSet:sep];
    for (NSUInteger i = 0; i < MAX(x.count, y.count); i++) {
        int p = i < x.count ? [x[i] intValue] : 0, q = i < y.count ? [y[i] intValue] : 0;
        if (p != q) return p < q ? -1 : 1;
    }
    return 0;
}

+ (NSString *)installOrUpdateWithProgress:(void (^)(double, NSString *))progress error:(NSError **)error {
    @try {
        return [self runWithProgress:progress error:error];
    } @catch (NSException *e) {
        if (error) *error = [self errorWithText:[NSString stringWithFormat:@"%@: %@", e.name, e.reason]];
        return nil;
    }
}

+ (NSString *)runWithProgress:(void (^)(double, NSString *))progress error:(NSError **)error {
    progress(0, @"AtlantWorld: получаю список файлов сервера…");
    NSDictionary *manifest = [self getJSON:[AWApi stringByAppendingString:@"/meta/manifest"] error:error];
    if (![manifest isKindOfClass:NSDictionary.class]) {
        if (error && !*error) *error = [self errorWithText:@"Сервер AtlantWorld вернул неверный манифест"];
        return nil;
    }

    NSString *mcVersion = AWFallbackMC, *loaderVersion = AWFallbackLoader;
    NSDictionary *libraries = manifest[@"libraries"];
    if ([libraries isKindOfClass:NSDictionary.class]) {
        for (NSString *name in libraries) {
            if ([name hasPrefix:@"intermediary-"] && [name hasSuffix:@".jar"]) {
                mcVersion = [name substringWithRange:NSMakeRange(13, name.length - 13 - 4)];
            } else if ([name hasPrefix:@"fabric-loader-"] && [name hasSuffix:@".jar"]) {
                loaderVersion = [name substringWithRange:NSMakeRange(14, name.length - 14 - 4)];
            }
        }
    }

    NSString *versionId = [self installFabric:mcVersion loader:loaderVersion progress:progress error:error];
    if (!versionId) return nil;

    NSFileManager *fm = NSFileManager.defaultManager;
    NSString *instance = self.instanceDir;
    [fm createDirectoryAtPath:instance withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *statePath = [instance stringByAppendingPathComponent:AWStateFile];
    NSMutableDictionary *state = [NSJSONSerialization JSONObjectWithData:([NSData dataWithContentsOfFile:statePath] ?: NSData.data)
        options:NSJSONReadingMutableContainers error:nil];
    if (![state isKindOfClass:NSMutableDictionary.class]) state = [NSMutableDictionary new];
    state[@"mc_version"] = mcVersion;
    BOOL allowShaders = [self.prefs boolForKey:PrefAllowShaders];
    BOOL shadersChanged = [state[@"mods_allow_risky"] boolValue] != allowShaders;

    NSDictionary *zips = manifest[@"zips"];
    NSArray *order = @[@"mods.zip", @"config.zip", @"other.zip", @"resourcepacks.zip"];
    for (NSUInteger step = 0; step < order.count; step++) {
        NSString *zipName = order[step];
        NSDictionary *zip = zips[zipName];
        if (![zip isKindOfClass:NSDictionary.class]) continue;
        NSString *sha256 = [zip[@"sha256"] lowercaseString];
        BOOL unchanged = [sha256 isEqualToString:state[zipName]];
        if ([zipName isEqualToString:@"resourcepacks.zip"] &&
            ([state[@"rp_layout"] intValue] != AWRPLayout || ![self filesPresent:state[@"resource_packs"] in:[instance stringByAppendingPathComponent:@"resourcepacks"] stripPrefix:@"file/"])) {
            unchanged = NO;
        }
        if ([zipName isEqualToString:@"mods.zip"] &&
            (shadersChanged || [state[@"mods_layout"] intValue] != AWModsLayout || ![self filesPresent:state[@"mods"] in:[instance stringByAppendingPathComponent:@"mods"] stripPrefix:nil])) {
            unchanged = NO;
        }
        if (unchanged) continue;

        NSString *url = zip[@"url"];
        if ([url hasPrefix:@"/"]) url = [AWApi stringByAppendingString:url];
        NSString *cache = [NSTemporaryDirectory() stringByAppendingPathComponent:[@"atlantworld-" stringByAppendingString:zipName]];
        double base = 0.05 + step * 0.22;
        BOOL ok = [self download:url to:cache progress:^(int64_t done, int64_t total) {
            double part = total > 0 ? (double)done / total : 0;
            progress(base + part * 0.18, [NSString stringWithFormat:@"AtlantWorld: скачиваю %@ (%lld / %lld МБ)",
                zipName, done >> 20, total >> 20]);
        } error:error];
        if (!ok) return nil;
        if (![sha256 isEqualToString:[self hashFile:cache sha1:NO]]) {
            [fm removeItemAtPath:cache error:nil];
            if (error) *error = [self errorWithText:[@"Контрольная сумма не совпала: " stringByAppendingString:zipName]];
            return nil;
        }
        progress(base + 0.19, [@"AtlantWorld: распаковываю " stringByAppendingString:zipName]);
        if ([zipName isEqualToString:@"mods.zip"]) {
            NSArray *mods = [self installMods:cache to:[instance stringByAppendingPathComponent:@"mods"]
                previous:state[@"mods"] allowShaders:allowShaders error:error];
            if (!mods) return nil;
            state[@"mods"] = mods;
            state[@"mods_allow_risky"] = @(allowShaders);
            state[@"mods_layout"] = @(AWModsLayout);
        } else if ([zipName isEqualToString:@"config.zip"]) {
            if (![self unzip:cache to:[instance stringByAppendingPathComponent:@"config"] overwrite:YES error:error]) return nil;
        } else if ([zipName isEqualToString:@"resourcepacks.zip"]) {
            NSArray *packs = [self installResourcePacks:cache to:[instance stringByAppendingPathComponent:@"resourcepacks"] error:error];
            if (!packs) return nil;
            state[@"resource_packs"] = packs;
            state[@"rp_layout"] = @(AWRPLayout);
        } else {
            // other.zip: keep the player's own settings after the first install.
            if (![self unzip:cache to:instance overwrite:NO error:error]) return nil;
        }
        [fm removeItemAtPath:cache error:nil];
        state[zipName] = sha256;
        saveJSONToFile(state, statePath);
    }

    progress(0.95, @"AtlantWorld: настраиваю игру…");
    [self installOptimizer:instance];
    [self enableResourcePacks:state[@"resource_packs"] options:[instance stringByAppendingPathComponent:@"options.txt"]];
    [self writeServers:[instance stringByAppendingPathComponent:@"servers.dat"]];
    if (self.liteMode) {
        [self applyLiteOptions:[instance stringByAppendingPathComponent:@"options.txt"]];
    }
    saveJSONToFile(state, statePath);

    PLProfiles *profiles = PLProfiles.current;
    NSMutableDictionary *profile = [profiles.profiles[AWProfile] mutableCopy] ?: [NSMutableDictionary new];
    profile[@"lastVersionId"] = versionId;
    profiles.profiles[AWProfile] = profile;
    [profiles save];
    progress(1, nil);
    return versionId;
}

+ (BOOL)filesPresent:(NSArray *)names in:(NSString *)dir stripPrefix:(NSString *)prefix {
    if (![names isKindOfClass:NSArray.class] || names.count == 0) return NO;
    for (NSString *name in names) {
        NSString *file = prefix && [name hasPrefix:prefix] ? [name substringFromIndex:prefix.length] : name;
        if (![NSFileManager.defaultManager fileExistsAtPath:[dir stringByAppendingPathComponent:file]]) return NO;
    }
    return YES;
}

+ (NSString *)installFabric:(NSString *)mc loader:(NSString *)loader progress:(void (^)(double, NSString *))progress error:(NSError **)error {
    NSString *versionId = [NSString stringWithFormat:@"fabric-loader-%@-%@", loader, mc];
    NSString *json = [NSString stringWithFormat:@"%@/versions/%@/%@.json", self.gameDir, versionId, versionId];
    if ([NSFileManager.defaultManager fileExistsAtPath:json]) return versionId;
    progress(0.02, @"AtlantWorld: скачиваю Fabric…");
    NSString *url = [NSString stringWithFormat:@"https://meta.fabricmc.net/v2/versions/loader/%@/%@/profile/json", mc, loader];
    NSData *data = [self getData:url error:error];
    if (!data) return nil;
    NSDictionary *profile = [NSJSONSerialization JSONObjectWithData:data options:0 error:error];
    if (![profile isKindOfClass:NSDictionary.class] || ![profile[@"id"] isKindOfClass:NSString.class]) {
        if (error && !*error) *error = [self errorWithText:@"Fabric вернул неверный профиль"];
        return nil;
    }
    versionId = profile[@"id"];
    json = [NSString stringWithFormat:@"%@/versions/%@/%@.json", self.gameDir, versionId, versionId];
    [NSFileManager.defaultManager createDirectoryAtPath:json.stringByDeletingLastPathComponent withIntermediateDirectories:YES attributes:nil error:nil];
    if (![data writeToFile:json options:NSDataWritingAtomic error:error]) return nil;
    return versionId;
}

/// Shaders are heavy on phones, so Iris is skipped unless the player turns it on.
+ (NSArray *)installMods:(NSString *)zip to:(NSString *)modsDir previous:(NSArray *)previous allowShaders:(BOOL)allowShaders error:(NSError **)error {
    NSFileManager *fm = NSFileManager.defaultManager;
    [fm createDirectoryAtPath:modsDir withIntermediateDirectories:YES attributes:nil error:nil];
    if ([previous isKindOfClass:NSArray.class]) {
        for (NSString *name in previous) [fm removeItemAtPath:[modsDir stringByAppendingPathComponent:name] error:nil];
    }
    UZKArchive *archive = [[UZKArchive alloc] initWithPath:zip error:error];
    NSArray<UZKFileInfo *> *infos = [archive listFileInfo:error];
    if (!infos) return nil;
    NSMutableArray *installed = [NSMutableArray new];
    for (UZKFileInfo *info in infos) {
        if (info.isDirectory) continue;
        NSString *name = info.filename.lastPathComponent;
        if (![name hasSuffix:@".jar"]) continue;
        if (!allowShaders && [name.lowercaseString containsString:@"iris"]) continue;
        if (![self archive:archive extract:info.filename to:[modsDir stringByAppendingPathComponent:name] error:error]) return nil;
        [installed addObject:name];
    }
    return installed;
}

/// Saves the server packs as aw_<name>.zip, the names the official options.txt uses.
+ (NSArray *)installResourcePacks:(NSString *)zip to:(NSString *)packDir error:(NSError **)error {
    UZKArchive *archive = [[UZKArchive alloc] initWithPath:zip error:error];
    NSArray<UZKFileInfo *> *infos = [archive listFileInfo:error];
    if (!infos) return nil;
    NSMutableArray *ids = [NSMutableArray new];
    for (UZKFileInfo *info in infos) {
        NSString *name = info.filename;
        if (info.isDirectory || [name containsString:@"/"] || [name containsString:@"\\"]) continue;
        NSString *target = [name hasPrefix:@"aw_"] ? name : [@"aw_" stringByAppendingString:name];
        if (![self archive:archive extract:name to:[packDir stringByAppendingPathComponent:target] error:error]) return nil;
        [ids addObject:[@"file/" stringByAppendingString:target]];
    }
    return ids;
}

+ (void)installOptimizer:(NSString *)instance {
    NSString *jar = [NSBundle.mainBundle pathForResource:@"aw-mobile-optimizer" ofType:@"jar" inDirectory:@"atlantworld"];
    if (!jar) {
        NSLog(@"[AtlantWorld] Optimizer mod is missing from the app bundle");
        return;
    }
    NSFileManager *fm = NSFileManager.defaultManager;
    NSString *mods = [instance stringByAppendingPathComponent:@"mods"];
    [fm createDirectoryAtPath:mods withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *dst = [mods stringByAppendingPathComponent:AWOptimizerJar];
    [fm removeItemAtPath:dst error:nil];
    [fm copyItemAtPath:jar toPath:dst error:nil];
    NSArray<NSNumber *> *limits = self.qualityLimits;
    NSString *config = [instance stringByAppendingPathComponent:@"config"];
    [fm createDirectoryAtPath:config withIntermediateDirectories:YES attributes:nil error:nil];
    NSString *text = [NSString stringWithFormat:@"# Written by AtlantWorld Mobile on every launch, change it in the launcher settings\nmaxSpriteSize=%@\nmaxShrinkFactor=%@\n", limits[0], limits[1]];
    [text writeToFile:[config stringByAppendingPathComponent:@"aw-mobile-optimizer.properties"] atomically:YES encoding:NSUTF8StringEncoding error:nil];
}

+ (NSMutableArray<NSString *> *)readLines:(NSString *)path {
    NSString *text = [NSString stringWithContentsOfFile:path encoding:NSUTF8StringEncoding error:nil] ?: @"";
    NSMutableArray *lines = [NSMutableArray new];
    for (NSString *line in [text componentsSeparatedByString:@"\n"]) {
        if (line.length > 0) [lines addObject:line];
    }
    return lines;
}

+ (void)writeLines:(NSArray<NSString *> *)lines to:(NSString *)path {
    NSString *text = [[lines componentsJoinedByString:@"\n"] stringByAppendingString:@"\n"];
    [text writeToFile:path atomically:YES encoding:NSUTF8StringEncoding error:nil];
}

+ (void)setOption:(NSString *)key value:(NSString *)value in:(NSMutableArray<NSString *> *)lines {
    NSString *prefix = [key stringByAppendingString:@":"];
    NSString *line = [prefix stringByAppendingString:value];
    for (NSUInteger i = 0; i < lines.count; i++) {
        if ([lines[i] hasPrefix:prefix]) {
            lines[i] = line;
            return;
        }
    }
    [lines addObject:line];
}

/// Switches every downloaded server pack on, after the default "fabric" entry.
+ (void)enableResourcePacks:(NSArray *)ids options:(NSString *)path {
    if (![ids isKindOfClass:NSArray.class] || ids.count == 0) return;
    NSMutableArray<NSString *> *lines = [self readLines:path];
    NSMutableArray *packs = [NSMutableArray new];
    for (NSString *line in lines) {
        if ([line hasPrefix:@"resourcePacks:"]) {
            NSData *json = [[line substringFromIndex:14] dataUsingEncoding:NSUTF8StringEncoding];
            NSArray *current = [NSJSONSerialization JSONObjectWithData:json options:0 error:nil];
            if ([current isKindOfClass:NSArray.class]) [packs addObjectsFromArray:current];
        }
    }
    if (![packs containsObject:@"fabric"]) [packs insertObject:@"fabric" atIndex:0];
    [packs removeObject:@"file/roleplay.zip"];
    for (NSString *pack in ids) {
        [packs removeObject:pack];
        [packs addObject:pack];
    }
    NSData *json = [NSJSONSerialization dataWithJSONObject:packs options:0 error:nil];
    NSString *value = [[[NSString alloc] initWithData:json encoding:NSUTF8StringEncoding] stringByReplacingOccurrencesOfString:@"\\/" withString:@"/"];
    [self setOption:@"resourcePacks" value:value in:lines];
    [self writeLines:lines to:path];
}

/// Lighter video settings for phones, written on every launch while the option is on.
+ (void)applyLiteOptions:(NSString *)path {
    NSMutableArray<NSString *> *lines = [self readLines:path];
    NSArray *lite = @[
        @[@"renderDistance", @"6"], @[@"simulationDistance", @"5"], @[@"graphicsMode", @"0"],
        @[@"renderClouds", @"\"false\""], @[@"particles", @"2"], @[@"entityShadows", @"false"],
        @[@"biomeBlendRadius", @"0"], @[@"mipmapLevels", @"0"], @[@"ao", @"false"],
        @[@"maxFps", @"60"], @[@"enableVsync", @"false"], @[@"entityDistanceScaling", @"0.75"]
    ];
    for (NSArray *kv in lite) [self setOption:kv[0] value:kv[1] in:lines];
    [self writeLines:lines to:path];
}

#pragma mark - servers.dat

static void nbtByte(NSMutableData *d, uint8_t b) { [d appendBytes:&b length:1]; }
static void nbtString(NSMutableData *d, NSString *s) {
    NSData *utf = [s dataUsingEncoding:NSUTF8StringEncoding];
    uint16_t len = CFSwapInt16HostToBig((uint16_t)utf.length);
    [d appendBytes:&len length:2];
    [d appendData:utf];
}
static void nbtInt(NSMutableData *d, int32_t v) {
    uint32_t be = CFSwapInt32HostToBig((uint32_t)v);
    [d appendBytes:&be length:4];
}

+ (NSArray<NSArray<NSString *> *> *)servers {
    NSMutableArray *servers = @[
        @[@"AtlantWorld", @"mc.atlantworld.com"],
        @[@"AtlantWorld (резервный)", @"launch.atlantworld.pro"]
    ].mutableCopy;
    id api = [self getJSON:[AWApi stringByAppendingString:@"/api/servers?region=ru"] error:nil];
    NSArray *list = [api isKindOfClass:NSDictionary.class] ? api[@"servers"] : api;
    if ([list isKindOfClass:NSArray.class]) {
        for (NSDictionary *s in list) {
            if (![s isKindOfClass:NSDictionary.class]) continue;
            NSString *address = s[@"address"] ?: s[@"ip"] ?: s[@"host"];
            if (![address isKindOfClass:NSString.class] || address.length == 0) continue;
            BOOL known = NO;
            for (NSArray *have in servers) known |= [have[1] caseInsensitiveCompare:address] == NSOrderedSame;
            if (!known) {
                NSString *name = [s[@"name"] isKindOfClass:NSString.class] ? s[@"name"] : @"AtlantWorld";
                [servers addObject:@[name, address]];
            }
        }
    }
    return servers;
}

/// Uncompressed NBT servers.dat with the AtlantWorld addresses and logo.
+ (void)writeServers:(NSString *)path {
    NSString *iconPath = [NSBundle.mainBundle pathForResource:@"server_icon" ofType:@"png" inDirectory:@"atlantworld"];
    NSString *icon = [[NSData dataWithContentsOfFile:iconPath ?: @""] base64EncodedStringWithOptions:0];
    NSArray *servers = self.servers;
    NSMutableData *d = [NSMutableData new];
    nbtByte(d, 10); nbtString(d, @"");
    nbtByte(d, 9); nbtString(d, @"servers"); nbtByte(d, 10); nbtInt(d, (int32_t)servers.count);
    for (NSArray *server in servers) {
        nbtByte(d, 8); nbtString(d, @"name"); nbtString(d, server[0]);
        nbtByte(d, 8); nbtString(d, @"ip"); nbtString(d, server[1]);
        if (icon.length > 0) { nbtByte(d, 8); nbtString(d, @"icon"); nbtString(d, icon); }
        nbtByte(d, 1); nbtString(d, @"hidden"); nbtByte(d, 0);
        // Server resource packs: enabled, so the pack downloads on join without a prompt.
        nbtByte(d, 1); nbtString(d, @"acceptTextures"); nbtByte(d, 1);
        nbtByte(d, 0);
    }
    nbtByte(d, 0);
    [d writeToFile:path atomically:YES];
}

#pragma mark - Chat commands from control buttons

+ (void)sendChatCommand:(NSString *)command {
    command = [command stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceCharacterSet];
    if (command.length == 0) return;
    static dispatch_queue_t queue;
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        queue = dispatch_queue_create("atlantworld.chatcommand", DISPATCH_QUEUE_SERIAL);
    });
    dispatch_async(queue, ^{
        CallbackBridge_nativeSendKey(GLFW_KEY_T, 0, 1, 0);
        usleep(20000);
        CallbackBridge_nativeSendKey(GLFW_KEY_T, 0, 0, 0);
        // The chat screen opens on the next game tick.
        usleep(150000);
        for (NSUInteger i = 0; i < command.length; i++) {
            CallbackBridge_nativeSendChar([command characterAtIndex:i]);
        }
        usleep(40000);
        CallbackBridge_nativeSendKey(GLFW_KEY_ENTER, 0, 1, 0);
        usleep(20000);
        CallbackBridge_nativeSendKey(GLFW_KEY_ENTER, 0, 0, 0);
    });
}

@end
