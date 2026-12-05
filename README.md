# Laragon for Android

Native Android (Kotlin + Jetpack Compose) port inspired by **Laragon** (`leokhoa/laragon`), without requiring Termux.

## Document Root Location (`www/`)
- **Primary (with All Files Access granted):** `/storage/emulated/0/laragon/www`
- **Fallback (without permission):** `/storage/emulated/0/Android/data/com.laragon.android/files/www`

Grant **All Files Access** from the Dashboard (`Pindah ke /laragon/www (Beri Izin)`) or **Preferences** inside the app so your projects live in `/storage/emulated/0/laragon/www` and can be edited with any Android code editor.

## Bundled Stack & Features
- **Embedded HTTP Server (`:8080`)**: Auto Virtual Hosts (`http://<name>.localhost:8080`), directory listing, MIME types, LAN binding (`0.0.0.0`), `/?q=info`, and `/phpmyadmin/` routing.
- **Official phpMyAdmin 5.2.2**: Bundled in `app/src/main/assets/phpmyadmin.zip` and automatically extracted to `etc/apps/phpMyAdmin/`.
- **Native Stack Manager (`libphp.so` + `libmariadbd.so`)**: Runs bundled ARM64 PHP (`127.0.0.1:9000`) and MariaDB (`127.0.0.1:3306`) directly from `nativeLibraryDir`, including automatic `--bootstrap` MariaDB system table initialization.
- **Local SQLite Database Manager**: Create/drop `.db` databases, inspect tables, run SQL queries, and export `.sql` dumps directly on-device.
- **Mail Catcher SMTP (`:1025`)**: Captures `.eml` messages in `usr/mail/` with built-in **Send Test Email**.
- **Quick App, File Explorer, Code Editor, Terminal, Logs & Config Editor** (`laragon.ini`, `sites.conf`, `php.ini`, `my.cnf`, `Procfile`).

## Cara Build APK Full-Stack (PHP + MariaDB + phpMyAdmin) via GitHub Actions (Gratis, Tanpa Docker/WSL)
Jika PC Windows tidak memiliki Docker/WSL, gunakan workflow GitHub Actions di `.github/workflows/build-native-apk.yml`:

1. Buat repository baru di GitHub (misalnya `laragon-android`).
2. Push isi folder `laragon-android/` ke repository tersebut:
   ```bash
   cd c:/laragon/www/laragon/laragon-android
   git init
   git branch -M main
   git add .
   git commit -m "Initial Laragon for Android"
   git remote add origin https://github.com/<USERNAME>/laragon-android.git
   git push -u origin main
   ```
3. Buka tab **Actions** di GitHub repository Anda (workflow **"Build Laragon Android Full-Stack APK"** berjalan otomatis setelah push, atau klik **Run workflow**).
4. Setelah 3 job (`build-php-arm64`, `build-mariadb-arm64`, `build-apk`) selesai hijau, unduh artifact **`Laragon-Android-FullStack-ARM64`** di bagian bawah halaman run — di dalamnya sudah ada `Laragon-Android-FullStack-ARM64.apk` lengkap dengan `libphp.so`, `libmariadbd.so`, dan `phpMyAdmin 5.2.2`.

## Build From Source (Local)
```bash
./gradlew testDebugUnitTest assembleDebug
```
