# GHOST BROWSER — Android prototype / pre-release

## Статус
Это исходный прототип, не готовый релиз 1.0. APK в этой среде не собран и не прошёл
тесты на физическом Android. Нельзя обещать максимальную анонимность или отсутствие
утечек до сетевого аудита.

## Важное
- Tor Android service + локальный loopback CONNECT-to-SOCKS мост описаны в коде.
- Веб-просмотр ограничен HTTPS; JavaScript/cookies/DOM storage выключены.
- UI блокирует навигацию, пока Tor не отмечен как готовый.
- Это Android WebView, не официальный Tor Browser; fingerprinting-защита слабее.
- Snowflake и obfs4 пока НЕ реализованы.
- Proxy API / Tor library API требуют проверки сборкой и runtime-тестами.

## Сборка
Требуются Android Studio, JDK 17+, Android SDK Platform 35 и доступ к Maven-репозиториям.
Откройте проект в Android Studio → Gradle Sync → Build → Build APK(s).
Debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Документы
- `RELEASE_CHECKLIST_RU.md` — обязательные тесты перед выпуском.
- `build-debug.sh` — сборка debug APK при установленном Gradle.

## Для чувствительной анонимности
До завершения аудита используйте официальный Tor Browser:
https://www.torproject.org/download/
