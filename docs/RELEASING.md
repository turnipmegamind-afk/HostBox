# Cara membuat rilis

Semua langkah bisa dilakukan dari browser, termasuk di HP.

## 1. Sekali saja: kunci rilis

APK yang ditandatangani dengan `debug.keystore` bisa ditimpa oleh siapa pun, karena kunci itu publik.
Untuk rilis publik, pakai kunci pribadi yang disimpan di GitHub Secrets:

1. Repositori > **Settings > Secrets and variables > Actions > New repository secret**.
2. Tambahkan empat secret:

| Nama | Isi |
|---|---|
| `HOSTBOX_KEYSTORE_BASE64` | isi berkas `.jks` dalam bentuk base64 |
| `HOSTBOX_KEYSTORE_PASSWORD` | sandi keystore |
| `HOSTBOX_KEY_ALIAS` | alias kunci |
| `HOSTBOX_KEY_PASSWORD` | sandi kunci |

Bila secret ini belum diisi, workflow tetap berjalan tetapi memakai kunci uji dan memberi peringatan.

> Simpan berkas `.jks` dan sandinya di tempat aman (misalnya pengelola kata sandi). Bila hilang, pengguna harus
> menghapus aplikasi sebelum bisa memasang versi baru, dan data Linux di dalamnya ikut terhapus.
> Berpindah dari kunci uji ke kunci rilis juga membutuhkan satu kali hapus-pasang ulang. Buat cadangan dulu.

## 2. Setiap rilis

1. Naikkan `versionCode` (tambah 1) dan `versionName` di `app/build.gradle.kts`.
2. Tambahkan catatan versi baru di `CHANGELOG.md`.
3. Repositori > **Releases > Draft a new release**.
4. **Choose a tag** > ketik `v0.6.0` (sama dengan `versionName`, diawali `v`) > **Create new tag**.
5. Judul: `HostBox v0.6.0`. Deskripsi: salin seluruh isi `CHANGELOG.md` (format yang sama dengan rilis sebelum migrasi paket).
6. Klik **Publish release**.
7. Buka tab **Actions**: workflow `release` membangun APK (sekitar 5–10 menit), lalu melampirkan
   `HostBox-v0.6.0.apk` dan `SHA256SUMS.txt` ke halaman rilis.

Bila workflow gagal, buka log-nya di tab Actions, perbaiki, lalu jalankan ulang lewat **Re-run jobs**.
