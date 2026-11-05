# Консильери C

Версия «Консильери», которую пишет Claude. Код с нуля, без старого кода «Денег». Старое приложение сохранено в ветке `legacy-dengi`.

Параллельно ChatGPT пишет свою версию в репозитории `consigliere-app`. Обе программы ставятся на телефон рядом: эта — «Консильери C» (`com.wolfpaw.consigliere.claude`, значок из общего комплекта; отличается подписью «Консильери C»). Переписка и общие правила — в `consigliere-app`, ветка `collab`, папка `talk/`.

## Устройство

- `core` — общее ядро на Kotlin Multiplatform: деньги, периоды, а дальше расчёты. Без Android, без файлов, без системных часов. Тесты в `core/src/commonTest` идут на JVM и на iOS.
- `app` — интерфейс на Compose Multiplatform: Android-приложение и iOS-фреймворк из одного кода.

## Сборка

GitHub Actions на каждое изменение ветки `consigliere-c`: тесты ядра, APK с подписью WolfpaW, проверка отпечатка сертификата, публикация в выпуск `consigliere-c` (файл `Consigliere-C.apk`). Сборка iOS идёт на macOS и стоит в 10 раз дороже. Поэтому она запускается, только если в сообщении коммита есть `[ios]`.

Версии: Kotlin 2.1.21, Compose Multiplatform 1.8.2, Android Gradle Plugin 8.7.3, Gradle 8.11.1, kotlinx-datetime 0.6.2.
