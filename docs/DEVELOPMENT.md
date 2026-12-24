# HostBox: catatan pengembangan

Pengelola server Linux lokal di Android (Debian lewat proot, opsional chroot dengan root).

**Status 0.6.0.** Ikon aplikasi di layar utama Android kini sama dengan ikon berbingkai di samping tulisan
HostBox, kartu "Server aktif" memakai ilustrasi server yang sedang bangun, perpindahan tab lebih cepat dan
halus, serta tersedia pilihan bahasa Inggris di Pengaturan. Seluruh teks bahasa Indonesia juga dirapikan.
Belum dikompilasi di lingkungan pembuatnya; jalankan workflow `build` untuk mendapatkan APK.

Ikon launcher dibuat dari `drawable-nodpi/img_mascot.png` dengan `python3 tools/make-launcher-icon.py`.
APK yang dihasilkan kini varian **release** (tidak debuggable, jadi jauh lebih lancar), ditandatangani dengan
`debug.keystore` yang sama sehingga tetap bisa menimpa versi lama tanpa menghapus data.

Ilustrasi ada di `app/src/main/res/drawable/ill_*.xml` dan `ic_m_*.xml` (vektor), dibuat ulang dengan
`python3 tools/art.py app/src/main/res/drawable /tmp/preview`.

## Arsitektur

| Lapisan | Lokasi | Isi |
|---|---|---|
| Domain | `core/` (Kotlin murni) | sandbox path, ZIP/TAR aman, unduhan + SHA-256, state machine, jadwal, restore, parser apt, redaksi, perintah proot/chroot |
| Data | `app/.../data` | Room, DataStore, secret terenkripsi Keystore |
| Runtime | `app/.../runtime` | service foreground, supervisor (`Controller`), installer, proses, berkas, backup, script, terminal |
| UI | `app/.../ui` | Compose, satu `MainViewModel` |

Satu APK universal dengan semua fitur. DI memakai Koin.

## Cara build

Lewat GitHub (tanpa memasang apa pun di komputer):
1. Unggah isi folder ini ke repositori GitHub, termasuk folder `.github`.
2. Tab Actions, jalankan workflow `build`.
3. Unduh artefak `apk`.

Lokal: JDK 17, Android SDK platform 35, `ANDROID_HOME` diatur, lalu `sh build.sh`.
Instrumentation test: `sh gradlew connectedDebugAndroidTest` (perlu perangkat/emulator).

`scripts/bundle-adminer.sh` mengemas folder `adminer/` beserta `node_modules`-nya (mysql2, pg) menjadi
`app/src/main/assets/adminer.zip`, jadi HP tidak perlu menjalankan npm. Di menu Database, Adminer dipasang ke
`/root/adminer` sebagai program latar (`node server.js`, port 8088, hanya 127.0.0.1). Tombol Buka membuat
tautan sekali pakai `#engine=..&t=..&s=..` (HMAC-SHA256 dengan kunci `adminer_key` di SecretStore, berlaku
2 menit); Adminer lalu masuk lewat socket memakai `/root/.my.cnf` (MariaDB) atau user `postgres` (PostgreSQL).

Adminer juga bisa dijalankan tanpa aplikasi untuk pengembangan (Node.js 18+):

```sh
cd adminer && npm install && npm start   # http://127.0.0.1:8088, hanya login manual
```

| Variabel | Bawaan | Fungsi |
|---|---|---|
| `HOST` / `PORT` | `127.0.0.1` / `8088` | Alamat server |
| `ADMINER_KEY` | kosong | Kunci tiket masuk dari aplikasi; kosong = masuk otomatis mati |
| `ADMINER_MYCNF` | `/root/.my.cnf` | Kredensial MariaDB untuk masuk otomatis |
| `ADMINER_MARIADB_SOCKET` | `/run/mysqld/mysqld.sock` | Socket MariaDB |
| `ADMINER_PG_SOCKET` | `/tmp` | Folder socket PostgreSQL |

Pada login manual, host yang diawali `/` dianggap sebagai socket Unix.

`scripts/fetch-proot.py` mengambil proot dari repositori Termux dan memeriksa SHA-256.
Setelah run pertama, simpan `scripts/proot.lock` ke repositori agar versinya terkunci
(di GitHub Actions, berkas ini hanya terkunci bila Anda mengunggahnya).

Uji inti tanpa Android SDK: `sh test-core.sh` (perlu Gradle 8.14.3) dan `node --test tests/bots.test.js`.

## Cara pakai

1. Onboarding: pilih mode tanpa root.
2. Menu Setup Debian: Pasang.
3. Menu Paket: pasang Node.js, Web server, atau database.
4. Menu Service: Start. Web bawaan di `http://localhost:8080`.
5. Bot: isi token/owner, pasang template; WhatsApp perlu pairing; lalu Start.
6. Atur jadwal di menu Worker, buat cadangan di menu Backup.
7. Matikan optimasi baterai untuk aplikasi ini.

## Batasan

- Port di bawah 1024 tidak tersedia; tidak ada systemd, Docker, atau modul kernel.
- AIController (AI offline) **belum dibuat**.
- Database tidak ikut backup; buat dump manual. Backup tidak menyimpan permission dan symlink,
  dan hanya `node_modules` milik proyek utama yang dilewati; `node_modules` bersarang di dalam script
  impor (`root/scripts/...`) ikut dicadangkan. Setelah restore, jalankan "Perbarui kode" atau
  `npm install` untuk dependensi proyek utama bila perlu.
- Socket lokal PostgreSQL memakai `trust` (autentikasi peer tidak bekerja di proot): semua script
  di dalam Debian bisa mengakses database sebagai superuser. MariaDB memakai password acak di `/root/.my.cnf`.
- Mode root membuat berkas milik root yang bisa tidak terbaca di mode tanpa root.
- Teks UI ditulis langsung di kode lewat `tr("Indonesia", "English")` (lihat `Lang.kt`), belum di `strings.xml`.

## Asumsi yang dipakai

- Nama `HostBox`, paket `id.pondok.server`.
- Rootfs dari image resmi `debian:trixie-slim` di Docker Hub. Digest diambil dari server yang sama
  lewat HTTPS, jadi melindungi dari unduhan rusak, bukan dari registry yang dikompromikan.
- Semua port hanya di localhost kecuali akses LAN diaktifkan.
- Bot WhatsApp memakai Baileys (tidak resmi). Ini **bertentangan** dengan aturan "tanpa pelanggaran
  ToS" di spesifikasi, tetapi pairing terminal dan fitur grup yang diminta tidak tersedia di API resmi.
  Karena itu pemasangannya butuh persetujuan eksplisit. Untuk menghapusnya, buang folder
  `assets/bots/whatsapp`, rute `BOT_WA`, dan uji terkait di `tests/bots.test.js`.

`debug.keystore` disertakan agar APK baru bisa menimpa yang lama. Kuncinya publik (sandi `android`): hanya untuk uji pribadi, jangan untuk rilis.
