#import "AWLoadingOverlay.h"

static AWLoadingOverlay *current;

static NSArray<NSString *> *AWTips(void) {
    return @[
        @"Команда /gps — лучший способ навигации: показывает путь до нужного места.",
        @"Чтобы вступить во фракцию, дождитесь набора в гос. волну или подайте заявку в Discord фракции.",
        @"Медицинскую карту можно получить у врача в больнице.",
        @"Лицензию на оружие можно получить у игрока с должностью Лицензиар.",
        @"Водительские права и образование — самое важное для старта.",
        @"Оранжевая кнопка с буквой F справа: завести транспорт, сесть в него и другие действия на сервере.",
        @"Кнопка «Команды» вверху слева открывает список: /sit — сесть, /lay — лечь.",
        @"Кнопка с микрофоном справа включает голосовой чат, кнопка с зачёркнутым микрофоном под ней выключает ваш микрофон.",
        @"Кнопка со смайликом вверху открывает колесо эмоций.",
        @"Кнопка с мечом делает удар (как левая кнопка мыши). Кнопка с мишенью делает прицел, лук, щит, еду (как правая).",
        @"Кнопка с человечком открывает меню игрока, на которого вы смотрите.",
        @"Кнопка с тремя точками у хотбара открывает инвентарь, кнопка с двумя полосками вверху ставит паузу.",
        @"Кнопка «Ещё» вверху слева: обзор F5, список игроков, выбросить предмет, клавиатура.",
        @"Первый запуск дольше обычного: игра готовит моды и ресурспак.",
        @"Это неофициальный порт. Поддержка: Discord kirillburnside.",
    ];
}

@interface AWLoadingOverlay ()
@property(nonatomic) NSArray<UIImageView *> *slides;
@property(nonatomic) UILabel *step, *tip, *percent;
@property(nonatomic) UIView *bar, *barTrack;
@property(nonatomic) UIButton *skip;
@property(nonatomic) NSArray<UIView *> *covered;
@property(nonatomic) NSTimer *timer;
@property(nonatomic) NSDate *start, *lastLog;
@property(nonatomic) int slide, tipIndex, progress, tick;
@property(nonatomic) BOOL almostDone, hidden_;
@end

@implementation AWLoadingOverlay

+ (void)attachTo:(UIView *)view covering:(NSArray<UIView *> *)covered {
    AWLoadingOverlay *overlay = [[AWLoadingOverlay alloc] initWithFrame:view.bounds];
    overlay.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
    overlay.covered = covered;
    for (UIView *v in covered) v.alpha = 0;
    [view addSubview:overlay];
    current = overlay;
}

+ (void)feedLog:(const char *)text {
    if (!current || !text) return;
    NSString *chunk = @(text);
    if (!chunk) return;
    dispatch_async(dispatch_get_main_queue(), ^{
        for (NSString *line in [chunk componentsSeparatedByCharactersInSet:NSCharacterSet.newlineCharacterSet]) {
            if (line.length) [current onLine:line];
        }
    });
}

- (UILabel *)label:(CGFloat)size color:(UIColor *)color bold:(BOOL)bold {
    UILabel *l = [UILabel new];
    l.font = bold ? [UIFont boldSystemFontOfSize:size] : [UIFont systemFontOfSize:size];
    l.textColor = color;
    l.numberOfLines = 0;
    l.translatesAutoresizingMaskIntoConstraints = NO;
    [self addSubview:l];
    return l;
}

- (instancetype)initWithFrame:(CGRect)frame {
    self = [super initWithFrame:frame];
    self.backgroundColor = UIColor.blackColor;
    self.userInteractionEnabled = YES; // the game below must not get touches while loading
    self.clipsToBounds = YES;
    self.start = self.lastLog = NSDate.date;
    self.progress = 5;
    self.slide = arc4random_uniform(14);
    self.tipIndex = arc4random_uniform((uint32_t)AWTips().count);

    NSMutableArray *slides = [NSMutableArray new];
    for (int i = 0; i < 2; i++) {
        UIImageView *v = [[UIImageView alloc] initWithFrame:self.bounds];
        v.autoresizingMask = UIViewAutoresizingFlexibleWidth | UIViewAutoresizingFlexibleHeight;
        v.contentMode = UIViewContentModeScaleAspectFill;
        v.alpha = 0;
        [self addSubview:v];
        [slides addObject:v];
    }
    self.slides = slides;

    CAGradientLayer *shade = [CAGradientLayer layer];
    shade.colors = @[(id)[UIColor colorWithWhite:0 alpha:0].CGColor, (id)[UIColor colorWithWhite:0 alpha:0.4].CGColor, (id)[UIColor colorWithWhite:0 alpha:0.9].CGColor];
    shade.frame = CGRectMake(0, 0, 4000, 4000);
    UIView *shadeView = [UIView new];
    shadeView.translatesAutoresizingMaskIntoConstraints = NO;
    shadeView.userInteractionEnabled = NO;
    [shadeView.layer addSublayer:shade];
    shadeView.clipsToBounds = YES;
    [self addSubview:shadeView];

    UILabel *badge = [self label:11 color:[UIColor colorWithWhite:1 alpha:0.8] bold:NO];
    badge.text = @"  Неофициальный порт  ";
    badge.backgroundColor = [UIColor colorWithWhite:0 alpha:0.5];
    badge.layer.cornerRadius = 9;
    badge.clipsToBounds = YES;

    UIImageView *logo = [[UIImageView alloc] initWithImage:[UIImage imageWithContentsOfFile:
        [NSBundle.mainBundle pathForResource:@"server_icon" ofType:@"png" inDirectory:@"atlantworld"]]];
    logo.translatesAutoresizingMaskIntoConstraints = NO;
    logo.layer.magnificationFilter = kCAFilterNearest;
    [self addSubview:logo];
    UILabel *title = [self label:24 color:UIColor.whiteColor bold:YES];
    title.text = @"ATLANTWORLD";
    self.tip = [self label:13 color:[UIColor colorWithWhite:1 alpha:0.85] bold:NO];
    self.step = [self label:14 color:UIColor.whiteColor bold:YES];
    self.step.text = @"Запуск игры";
    self.step.textAlignment = NSTextAlignmentRight;
    self.percent = [self label:12 color:[UIColor colorWithRed:0.976 green:0.451 blue:0.086 alpha:1] bold:YES];
    self.percent.textAlignment = NSTextAlignmentRight;

    self.barTrack = [UIView new];
    self.barTrack.translatesAutoresizingMaskIntoConstraints = NO;
    self.barTrack.backgroundColor = [UIColor colorWithWhite:1 alpha:0.2];
    [self addSubview:self.barTrack];
    self.bar = [[UIView alloc] initWithFrame:CGRectZero];
    self.bar.backgroundColor = [UIColor colorWithRed:0.976 green:0.451 blue:0.086 alpha:1];
    [self.barTrack addSubview:self.bar];

    self.skip = [UIButton buttonWithType:UIButtonTypeSystem];
    self.skip.translatesAutoresizingMaskIntoConstraints = NO;
    [self.skip setTitle:@"Скрыть загрузку" forState:UIControlStateNormal];
    [self.skip setTitleColor:UIColor.whiteColor forState:UIControlStateNormal];
    self.skip.backgroundColor = [UIColor colorWithWhite:0 alpha:0.5];
    self.skip.layer.cornerRadius = 8;
    self.skip.contentEdgeInsets = UIEdgeInsetsMake(6, 12, 6, 12);
    self.skip.hidden = YES;
    [self.skip addTarget:self action:@selector(dismiss) forControlEvents:UIControlEventPrimaryActionTriggered];
    [self addSubview:self.skip];

    UILayoutGuide *safe = self.safeAreaLayoutGuide;
    [NSLayoutConstraint activateConstraints:@[
        [shadeView.leadingAnchor constraintEqualToAnchor:self.leadingAnchor],
        [shadeView.trailingAnchor constraintEqualToAnchor:self.trailingAnchor],
        [shadeView.bottomAnchor constraintEqualToAnchor:self.bottomAnchor],
        [shadeView.heightAnchor constraintEqualToConstant:200],
        [badge.topAnchor constraintEqualToAnchor:safe.topAnchor constant:12],
        [badge.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
        [badge.heightAnchor constraintEqualToConstant:20],
        [self.skip.topAnchor constraintEqualToAnchor:safe.topAnchor constant:8],
        [self.skip.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],

        [self.barTrack.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
        [self.barTrack.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],
        [self.barTrack.bottomAnchor constraintEqualToAnchor:safe.bottomAnchor constant:-12],
        [self.barTrack.heightAnchor constraintEqualToConstant:4],

        [logo.leadingAnchor constraintEqualToAnchor:safe.leadingAnchor constant:16],
        [logo.bottomAnchor constraintEqualToAnchor:self.barTrack.topAnchor constant:-14],
        [logo.widthAnchor constraintEqualToConstant:52],
        [logo.heightAnchor constraintEqualToConstant:52],
        [title.leadingAnchor constraintEqualToAnchor:logo.trailingAnchor constant:12],
        [title.topAnchor constraintEqualToAnchor:logo.topAnchor constant:-4],
        [self.tip.leadingAnchor constraintEqualToAnchor:title.leadingAnchor],
        [self.tip.topAnchor constraintEqualToAnchor:title.bottomAnchor constant:2],
        [self.tip.trailingAnchor constraintLessThanOrEqualToAnchor:self.step.leadingAnchor constant:-16],
        [self.tip.widthAnchor constraintLessThanOrEqualToAnchor:self.widthAnchor multiplier:0.55],

        [self.step.trailingAnchor constraintEqualToAnchor:safe.trailingAnchor constant:-16],
        [self.step.bottomAnchor constraintEqualToAnchor:self.percent.topAnchor constant:-2],
        [self.step.widthAnchor constraintLessThanOrEqualToAnchor:self.widthAnchor multiplier:0.35],
        [self.percent.trailingAnchor constraintEqualToAnchor:self.step.trailingAnchor],
        [self.percent.bottomAnchor constraintEqualToAnchor:self.barTrack.topAnchor constant:-10],
    ]];

    [self showSlide];
    [self showTip];
    [self setProgressValue:5];
    self.timer = [NSTimer scheduledTimerWithTimeInterval:0.5 target:self selector:@selector(onTick) userInfo:nil repeats:YES];
    return self;
}

- (void)layoutSubviews {
    [super layoutSubviews];
    self.bar.frame = CGRectMake(0, 0, self.barTrack.bounds.size.width * self.progress / 100.0, 4);
}

- (UIImage *)picture:(int)index {
    NSString *path = [NSBundle.mainBundle pathForResource:[NSString stringWithFormat:@"aw_load_%d", index + 1]
        ofType:@"jpg" inDirectory:@"atlantworld/loading"];
    return path ? [UIImage imageWithContentsOfFile:path] : nil;
}

- (void)showSlide {
    UIImageView *in = self.slides[self.slide % 2], *out = self.slides[(self.slide + 1) % 2];
    in.image = [self picture:self.slide % 14];
    in.transform = CGAffineTransformMakeScale(1.0, 1.0);
    [self sendSubviewToBack:out];
    [self insertSubview:in aboveSubview:out];
    [UIView animateWithDuration:1.2 animations:^{
        in.alpha = 1;
        out.alpha = 0;
    }];
    // Slow pan / zoom
    [UIView animateWithDuration:8 delay:0 options:UIViewAnimationOptionCurveLinear animations:^{
        in.transform = CGAffineTransformTranslate(CGAffineTransformMakeScale(1.12, 1.12), (self.slide % 2 ? -12 : 12), 0);
    } completion:nil];
}

- (void)showTip {
    NSArray *tips = AWTips();
    [UIView transitionWithView:self.tip duration:0.4 options:UIViewAnimationOptionTransitionCrossDissolve animations:^{
        self.tip.text = tips[self.tipIndex % tips.count];
    } completion:nil];
}

- (void)setProgressValue:(int)value {
    if (value > self.progress) self.progress = value;
    self.percent.text = [NSString stringWithFormat:@"%d%%", self.progress];
    [UIView animateWithDuration:0.4 animations:^{
        self.bar.frame = CGRectMake(0, 0, self.barTrack.bounds.size.width * self.progress / 100.0, 4);
    }];
}

- (void)stepText:(NSString *)text progress:(int)value {
    self.step.text = text;
    [self setProgressValue:value];
}

- (void)onLine:(NSString *)line {
    if (self.hidden_) return;
    self.lastLog = NSDate.date;
    if ([line containsString:@"Crash Report"] || [line containsString:@"Incompatible mods found"] ||
        [line containsString:@"Exception in thread \"Render thread\""]) {
        [self dismiss]; // let the player see the error
    } else if ([line containsString:@"Fabric is preparing JARs"]) {
        [self stepText:@"Первый запуск: подготовка модов, это дольше обычного" progress:15];
    } else if ([line containsString:@"Loading Minecraft"]) {
        [self stepText:@"Запуск Fabric" progress:10];
    } else if ([line rangeOfString:@"Loading \\d+ mods" options:NSRegularExpressionSearch].location != NSNotFound) {
        [self stepText:@"Загрузка модов" progress:25];
    } else if ([line containsString:@"Backend library"] || [line containsString:@"Setting user"]) {
        [self stepText:@"Создание окна игры" progress:40];
    } else if ([line containsString:@"Reloading ResourceManager"]) {
        [self stepText:@"Загрузка ресурспака AtlantWorld" progress:55];
    } else if ([line containsString:@"Created:"] && [line containsString:@"atlas"]) {
        [self stepText:@"Загрузка текстур" progress:MIN(90, MAX(self.progress, 60) + 2)];
    } else if ([line containsString:@"Sound engine started"]) {
        [self stepText:@"Почти готово" progress:95];
        self.almostDone = YES;
    }
}

- (void)onTick {
    self.tick++;
    if (self.tick % 14 == 0) { // every 7 s
        self.slide++;
        [self showSlide];
    }
    if (self.tick % 16 == 0) {
        self.tipIndex++;
        [self showTip];
    }
    NSTimeInterval elapsed = -[self.start timeIntervalSinceNow];
    if (elapsed > 45) self.skip.hidden = NO;
    // Done once the log goes quiet after the sound engine, the main menu is up by then.
    if (self.almostDone && -[self.lastLog timeIntervalSinceNow] > 2.5) {
        [self stepText:@"Готово" progress:100];
        [self dismiss];
    }
}

- (void)dismiss {
    if (self.hidden_) return;
    self.hidden_ = YES;
    [self.timer invalidate];
    [UIView animateWithDuration:0.5 animations:^{
        self.alpha = 0;
        for (UIView *v in self.covered) v.alpha = 1;
    } completion:^(BOOL finished) {
        [self removeFromSuperview];
        if (current == self) current = nil;
    }];
}

@end
