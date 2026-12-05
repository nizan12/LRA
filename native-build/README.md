# Native ARM64 Build Pipeline (PHP 8.3 + MariaDB 10.11 LTS)

Folder ini berisi pipeline **Docker + Android NDK r27c** untuk mengkompilasi binary native Android `arm64-v8a` tanpa Termux:

- `app/src/main/jniLibs/arm64-v8a/libphp.so` (PHP 8.3 CLI + `mysqli`, `pdo_mysql`, `mysqlnd`, `mbstring`, `openssl`, `sqlite3`, `zlib`)
- `app/src/main/jniLibs/arm64-v8a/libmariadbd.so` (MariaDB 10.11 LTS server daemon)
- `app/src/main/assets/mariadb_share/` (`errmsg.sys` dan `charsets/`)

## Cara Menjalankan
Pastikan **Docker Desktop** (Windows/macOS) atau **Docker Engine** (Linux) aktif:

### Windows (PowerShell)
```powershell
cd c:\laragon\www\laragon\laragon-android\native-build
.\build-all.ps1
```

### Linux / macOS
```bash
cd laragon-android/native-build
chmod +x *.sh
./build-all.sh
```

Setelah selesai, `NativeStackManager` di dalam APK otomatis mendeteksi `libphp.so` dan `libmariadbd.so` dari `nativeLibraryDir`, menjalankan MariaDB di `127.0.0.1:3306` serta PHP di `127.0.0.1:9000`, dan `http://127.0.0.1:8080/phpmyadmin/` langsung aktif penuh menggunakan paket **phpMyAdmin 5.2.2** yang sudah tertanam di `app/src/main/assets/phpmyadmin.zip`.
