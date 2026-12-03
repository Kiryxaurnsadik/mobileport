#import <CommonCrypto/CommonDigest.h>
#import "AWAddonsViewController.h"
#import "AWInstaller.h"

static NSString *const AWAddonsApi = @"https://launcher.atlantworld.com/api/addons";

@interface AWAddonsViewController ()
@property(nonatomic) NSArray<NSDictionary *> *addons;
/// slug -> download percent (0..100), or -1 while removing.
@property(nonatomic) NSMutableDictionary<NSString *, NSNumber *> *busy;
@property(nonatomic) NSString *status;
@end

@implementation AWAddonsViewController

+ (NSCache *)icons {
    static NSCache *icons;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ icons = [NSCache new]; });
    return icons;
}

- (instancetype)init {
    self = [super initWithStyle:UITableViewStyleInsetGrouped];
    self.title = @"Дополнения";
    self.busy = [NSMutableDictionary new];
    return self;
}

- (NSString *)imageName {
    return @"puzzlepiece.extension";
}

- (void)viewDidLoad {
    [super viewDidLoad];
    self.tableView.rowHeight = UITableViewAutomaticDimension;
    self.tableView.estimatedRowHeight = 96;
    self.refreshControl = [UIRefreshControl new];
    [self.refreshControl addTarget:self action:@selector(reload) forControlEvents:UIControlEventValueChanged];
    [self reload];
}

- (void)viewWillAppear:(BOOL)animated {
    [super viewWillAppear:animated];
    [self.tableView reloadData];
}

- (NSString *)modsDir {
    return [@(getenv("GAME_DIR")) stringByAppendingPathComponent:@"custom_gamedir/atlantworld/mods"];
}

- (void)reload {
    self.status = @"Загружаю список…";
    [self.tableView reloadData];
    [[NSURLSession.sharedSession dataTaskWithURL:[NSURL URLWithString:AWAddonsApi]
        completionHandler:^(NSData *data, NSURLResponse *response, NSError *error) {
        NSDictionary *json = data ? [NSJSONSerialization JSONObjectWithData:data options:0 error:nil] : nil;
        NSArray *addons = [json isKindOfClass:NSDictionary.class] ? json[@"addons"] : nil;
        dispatch_async(dispatch_get_main_queue(), ^{
            [self.refreshControl endRefreshing];
            if (![addons isKindOfClass:NSArray.class]) {
                self.status = @"Не удалось загрузить дополнения. Потяните вниз, чтобы повторить.";
            } else {
                self.addons = addons;
                self.status = nil;
                for (NSDictionary *addon in addons) [self loadIcon:addon[@"iconUrl"]];
            }
            [self.tableView reloadData];
        });
    }] resume];
}

- (void)loadIcon:(NSString *)url {
    if (![url isKindOfClass:NSString.class] || url.length == 0 || [AWAddonsViewController.icons objectForKey:url]) return;
    [[NSURLSession.sharedSession dataTaskWithURL:[NSURL URLWithString:url]
        completionHandler:^(NSData *data, NSURLResponse *response, NSError *error) {
        UIImage *image = data ? [UIImage imageWithData:data] : nil;
        if (!image) return; // the list works without icons
        [AWAddonsViewController.icons setObject:image forKey:url];
        dispatch_async(dispatch_get_main_queue(), ^{
            [self.tableView reloadData];
        });
    }] resume];
}

- (NSArray<NSDictionary *> *)filesOf:(NSDictionary *)addon {
    NSArray *files = addon[@"files"];
    return [files isKindOfClass:NSArray.class] ? files : @[];
}

- (BOOL)isInstalled:(NSDictionary *)addon {
    NSArray *files = [self filesOf:addon];
    if (files.count == 0) return NO;
    for (NSDictionary *f in files) {
        NSString *name = [f[@"fileName"] lastPathComponent];
        if (![NSFileManager.defaultManager fileExistsAtPath:[self.modsDir stringByAppendingPathComponent:name]]) return NO;
    }
    return YES;
}

- (long long)sizeOf:(NSDictionary *)addon {
    long long size = 0;
    for (NSDictionary *f in [self filesOf:addon]) size += [f[@"size"] longLongValue];
    return size;
}

#pragma mark - Table

- (NSInteger)tableView:(UITableView *)tableView numberOfRowsInSection:(NSInteger)section {
    return self.status ? 1 : self.addons.count;
}

- (NSString *)tableView:(UITableView *)tableView titleForHeaderInSection:(NSInteger)section {
    return @"Необязательные моды с сервера AtlantWorld. Ставятся в профиль AtlantWorld и включаются при следующем запуске.";
}

- (UITableViewCell *)tableView:(UITableView *)tableView cellForRowAtIndexPath:(NSIndexPath *)indexPath {
    UITableViewCell *cell = [[UITableViewCell alloc] initWithStyle:UITableViewCellStyleSubtitle reuseIdentifier:nil];
    cell.textLabel.numberOfLines = 0;
    cell.detailTextLabel.numberOfLines = 0;
    if (self.status) {
        cell.textLabel.text = self.status;
        cell.selectionStyle = UITableViewCellSelectionStyleNone;
        return cell;
    }
    NSDictionary *addon = self.addons[indexPath.row];
    NSString *slug = addon[@"slug"] ?: @"";
    cell.textLabel.text = [NSString stringWithFormat:@"%@  · %@", addon[@"name"] ?: slug, addon[@"author"] ?: @""];
    cell.textLabel.font = [UIFont boldSystemFontOfSize:16];

    NSMutableArray *meta = [NSMutableArray new];
    if ([addon[@"tags"] isKindOfClass:NSArray.class]) [meta addObjectsFromArray:addon[@"tags"]];
    long long size = [self sizeOf:addon];
    if (size > 0) [meta addObject:[NSString stringWithFormat:@"%.1f МБ", size / 1048576.0]];
    NSString *desc = addon[@"description"] ?: @"";
    cell.detailTextLabel.text = meta.count ? [NSString stringWithFormat:@"%@\n%@", desc, [meta componentsJoinedByString:@" · "]] : desc;

    UIImage *icon = [AWAddonsViewController.icons objectForKey:addon[@"iconUrl"] ?: @""];
    if (!icon) icon = [UIImage imageNamed:@"AppLogo"];
    UIGraphicsImageRenderer *r = [[UIGraphicsImageRenderer alloc] initWithSize:CGSizeMake(44, 44)];
    cell.imageView.image = [r imageWithActions:^(UIGraphicsImageRendererContext *ctx) {
        [[UIBezierPath bezierPathWithRoundedRect:CGRectMake(0, 0, 44, 44) cornerRadius:10] addClip];
        [icon drawInRect:CGRectMake(0, 0, 44, 44)];
    }];

    UIButton *button = [UIButton buttonWithType:UIButtonTypeSystem];
    button.titleLabel.font = [UIFont boldSystemFontOfSize:14];
    button.contentEdgeInsets = UIEdgeInsetsMake(6, 10, 6, 10);
    button.layer.cornerRadius = 8;
    NSNumber *busy = self.busy[slug];
    BOOL installed = [self isInstalled:addon];
    if (busy) {
        button.enabled = NO;
        [button setTitle:(busy.intValue < 0 ? @"Удаляю…" : [NSString stringWithFormat:@"Скачиваю %d%%", busy.intValue]) forState:UIControlStateNormal];
        button.backgroundColor = UIColor.tertiarySystemFillColor;
    } else if (installed) {
        [button setTitle:@"✓ Установлен" forState:UIControlStateNormal];
        [button setTitleColor:[UIColor colorWithRed:0.29 green:0.87 blue:0.5 alpha:1] forState:UIControlStateNormal];
        button.backgroundColor = UIColor.tertiarySystemFillColor;
    } else {
        [button setTitle:@"Установить" forState:UIControlStateNormal];
        [button setTitleColor:UIColor.whiteColor forState:UIControlStateNormal];
        button.backgroundColor = [UIColor colorWithRed:0.976 green:0.451 blue:0.086 alpha:1];
    }
    button.tag = indexPath.row;
    [button addTarget:self action:@selector(buttonTapped:) forControlEvents:UIControlEventPrimaryActionTriggered];
    [button sizeToFit];
    cell.accessoryView = button;
    cell.selectionStyle = UITableViewCellSelectionStyleNone;
    return cell;
}

- (void)buttonTapped:(UIButton *)sender {
    if (sender.tag >= (NSInteger)self.addons.count) return;
    NSDictionary *addon = self.addons[sender.tag];
    NSString *slug = addon[@"slug"] ?: @"";
    if (self.busy[slug]) return;
    if ([self isInstalled:addon]) {
        UIAlertController *alert = [UIAlertController alertControllerWithTitle:[NSString stringWithFormat:@"Удалить %@?", addon[@"name"]]
            message:nil preferredStyle:UIAlertControllerStyleAlert];
        [alert addAction:[UIAlertAction actionWithTitle:@"Удалить" style:UIAlertActionStyleDestructive handler:^(UIAlertAction *a) {
            [self run:addon remove:YES];
        }]];
        [alert addAction:[UIAlertAction actionWithTitle:@"Отмена" style:UIAlertActionStyleCancel handler:nil]];
        [self presentViewController:alert animated:YES completion:nil];
    } else {
        [self run:addon remove:NO];
    }
}

#pragma mark - Install / remove

- (void)run:(NSDictionary *)addon remove:(BOOL)remove {
    NSString *slug = addon[@"slug"] ?: @"";
    self.busy[slug] = @(remove ? -1 : 0);
    [self.tableView reloadData];
    long long total = MAX(1, [self sizeOf:addon]);
    NSArray *files = [self filesOf:addon];
    NSString *modsDir = self.modsDir;
    dispatch_async(dispatch_get_global_queue(QOS_CLASS_USER_INITIATED, 0), ^{
        NSFileManager *fm = NSFileManager.defaultManager;
        [fm createDirectoryAtPath:modsDir withIntermediateDirectories:YES attributes:nil error:nil];
        NSString *failure;
        long long doneBefore = 0;
        for (NSDictionary *f in files) {
            NSString *name = [f[@"fileName"] lastPathComponent];
            NSString *target = [modsDir stringByAppendingPathComponent:name];
            if (remove) {
                [fm removeItemAtPath:target error:nil];
                continue;
            }
            NSString *part = [target stringByAppendingString:@".part"];
            NSString *encoded = [name stringByAddingPercentEncodingWithAllowedCharacters:NSCharacterSet.URLPathAllowedCharacterSet];
            NSString *url = [NSString stringWithFormat:@"%@/download/%@", AWAddonsApi, encoded];
            long long base = doneBefore;
            NSError *error = [self download:url to:part progress:^(int64_t done) {
                int pct = (int)MIN(99, (base + done) * 100 / total);
                dispatch_async(dispatch_get_main_queue(), ^{
                    if (self.busy[slug] && self.busy[slug].intValue != pct) {
                        self.busy[slug] = @(pct);
                        [self.tableView reloadData];
                    }
                });
            }];
            if (error) {
                failure = error.localizedDescription;
                break;
            }
            NSString *sha = [f[@"sha256"] isKindOfClass:NSString.class] ? f[@"sha256"] : @"";
            if (sha.length > 0 && [sha caseInsensitiveCompare:[self sha256:part]] != NSOrderedSame) {
                [fm removeItemAtPath:part error:nil];
                failure = [@"Контрольная сумма не совпала: " stringByAppendingString:name];
                break;
            }
            [fm removeItemAtPath:target error:nil];
            [fm moveItemAtPath:part toPath:target error:nil];
            doneBefore += [f[@"size"] longLongValue];
        }
        dispatch_async(dispatch_get_main_queue(), ^{
            [self.busy removeObjectForKey:slug];
            [self.tableView reloadData];
            if (failure) {
                UIAlertController *alert = [UIAlertController alertControllerWithTitle:@"Дополнения" message:failure preferredStyle:UIAlertControllerStyleAlert];
                [alert addAction:[UIAlertAction actionWithTitle:@"OK" style:UIAlertActionStyleCancel handler:nil]];
                [self presentViewController:alert animated:YES completion:nil];
            }
        });
    });
}

- (NSError *)download:(NSString *)url to:(NSString *)path progress:(void (^)(int64_t))progress {
    __block NSError *result;
    dispatch_semaphore_t sem = dispatch_semaphore_create(0);
    NSURLSessionDownloadTask *task = [NSURLSession.sharedSession downloadTaskWithURL:[NSURL URLWithString:url]
        completionHandler:^(NSURL *location, NSURLResponse *response, NSError *error) {
        NSInteger code = [response isKindOfClass:NSHTTPURLResponse.class] ? ((NSHTTPURLResponse *)response).statusCode : 200;
        if (error) {
            result = error;
        } else if (code >= 400) {
            result = [NSError errorWithDomain:@"AtlantWorld" code:code userInfo:@{NSLocalizedDescriptionKey: [NSString stringWithFormat:@"HTTP %ld", (long)code]}];
        } else {
            [NSFileManager.defaultManager removeItemAtPath:path error:nil];
            NSError *moveError;
            if (![NSFileManager.defaultManager moveItemAtURL:location toURL:[NSURL fileURLWithPath:path] error:&moveError]) result = moveError;
        }
        dispatch_semaphore_signal(sem);
    }];
    // Progress without a delegate: watch the task's byte counter.
    [task resume];
    while (dispatch_semaphore_wait(sem, dispatch_time(DISPATCH_TIME_NOW, 300 * NSEC_PER_MSEC)) != 0) {
        progress(task.countOfBytesReceived);
    }
    return result;
}

- (NSString *)sha256:(NSString *)path {
    NSFileHandle *handle = [NSFileHandle fileHandleForReadingAtPath:path];
    if (!handle) return @"";
    CC_SHA256_CTX ctx;
    CC_SHA256_Init(&ctx);
    while (YES) {
        @autoreleasepool {
            NSData *chunk = [handle readDataOfLength:1 << 20];
            if (chunk.length == 0) break;
            CC_SHA256_Update(&ctx, chunk.bytes, (CC_LONG)chunk.length);
        }
    }
    [handle closeFile];
    unsigned char digest[CC_SHA256_DIGEST_LENGTH];
    CC_SHA256_Final(digest, &ctx);
    NSMutableString *hex = [NSMutableString new];
    for (int i = 0; i < CC_SHA256_DIGEST_LENGTH; i++) [hex appendFormat:@"%02x", digest[i]];
    return hex;
}

@end
