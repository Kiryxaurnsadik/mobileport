# AtlantWorld Mobile (неофициальный порт)

**Это неофициальный порт лаунчера AtlantWorld на Android. Он не связан с командой AtlantWorld.
Не обращайтесь в поддержку AtlantWorld с проблемами этого приложения.
Поддержка порта: Discord `kirillburnside`.**

## Что умеет

- Скачивает ту же сборку, что и ПК-лаунчер (`launcher.atlantworld.com/meta/manifest`):
  Minecraft 1.21.11 + Fabric, EmoteCraft, Simple Voice Chat, ресурспак и конфиги.
  При каждом нажатии «Играть» проверяет обновления и докачивает только изменившиеся архивы.
- Главный экран в стиле ПК-лаунчера: новости из Discord, онлайн сервера, Wiki, Telegram, Discord,
  «Дополнения» (необязательные моды из `/api/addons`), «Проблемы с лаунчером?».
- Управление как в Minecraft Bedrock через мод TouchController (включено по умолчанию, настраивается в игре).
  Поверх него кнопки AtlantWorld: **F** (транспорт и другие механики), «Меню игрока» (Shift+ПКМ),
  эмоции (B), голосовой чат (V, M), команды `/sit`, `/lay`.
  Любой кнопке в редакторе управления можно задать команду в чат.
- Оптимизация для телефонов (включена по умолчанию): дальность 6, быстрая графика, без облаков,
  60 FPS, моды Lithium и Dynamic FPS. Sodium и Iris по умолчанию не ставятся, их можно включить в настройках.

## Сборка

APK собирается GitHub Actions (`.github/workflows/android.yml`), артефакт `AtlantWorld-Mobile-unofficial`.
Локально: `gradle :app_pojavlauncher:assembleDebug` (нужны JDK 21, Android SDK и NDK 27.3).

Раскладка кнопок генерируется скриптом:

```
python3 tools/make_atlantworld_controls.py app_pojavlauncher/src/main/assets/default.json \
  app_pojavlauncher/src/main/assets/atlantworld.json app_pojavlauncher/src/main/assets/atlantworld_tc.json
```

## Лицензия

Основано на [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android) (продолжение PojavLauncher),
лицензия LGPL-3.0, см. `LICENSE` и `README_AMETHYST.md`. Исходный код этого порта открыт в этом репозитории.
Minecraft принадлежит Mojang/Microsoft. Название AtlantWorld принадлежит его владельцам.
