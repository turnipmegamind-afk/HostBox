<div align="center">

<img src="app/src/main/res/drawable-nodpi/img_mascot.png" alt="Logo HostBox" width="120" />

# HostBox

**Server mini di genggaman Anda.**
Jalankan bot WhatsApp, bot Telegram, dan website langsung dari HP Android, tanpa root dan tanpa komputer.

[![Rilis terbaru](https://img.shields.io/github/v/release/turnipmegamind-afk/HostBox?label=rilis&color=b8f04a)](https://github.com/turnipmegamind-afk/HostBox/releases/latest)
[![Unduhan](https://img.shields.io/github/downloads/turnipmegamind-afk/HostBox/total?label=unduhan&color=ff8a5c)](https://github.com/turnipmegamind-afk/HostBox/releases)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-1f9d55)
[![Lisensi](https://img.shields.io/github/license/turnipmegamind-afk/HostBox?label=lisensi)](LICENSE)

[**Unduh APK**](https://github.com/turnipmegamind-afk/HostBox/releases/latest) ·
[Fitur](#fitur) ·
[Instalasi](#instalasi) ·
[Adminer](#mengelola-database-dengan-adminer) ·
[FAQ](#pertanyaan-umum) ·
[English](#english)

</div>

---

## Tentang HostBox

HostBox mengubah HP Android menjadi server kecil yang menyala terus. Di dalamnya ada sistem Linux (Debian)
yang berjalan lewat proot, jadi Anda tidak perlu root. Semua langkah dibuat dengan tombol, sehingga pemula pun
bisa menyiapkan bot atau website dalam beberapa menit. Bagi yang sudah terbiasa dengan server, terminal, pengelola
berkas, database, dan SSH juga tersedia.

<!-- Tambahkan tangkapan layar ke docs/screenshots/, lalu hapus tanda komentar di bawah ini.
<p align="center">
  <img src="docs/screenshots/beranda.jpg" width="230" />
  <img src="docs/screenshots/bot.jpg" width="230" />
  <img src="docs/screenshots/lainnya.jpg" width="230" />
</p>
-->

## Fitur

| | |
|---|---|
| 🤖 **Bot WhatsApp** | Menu, catatan, pengingat, sambutan anggota baru, anti-tautan, dan kick. Pairing cukup dengan kode. |
| ✈️ **Bot Telegram** | Menu, catatan, pengingat, dan katalog melalui API resmi Telegram. |
| 🌐 **Website** | nginx + PHP, beberapa proyek dengan port berbeda, dan tautan publik lewat Cloudflare Tunnel. |
| 🗄️ **Database** | MariaDB dan PostgreSQL, layar query SQL, serta [Adminer](#mengelola-database-dengan-adminer) untuk mengelola tabel lewat browser. |
| 💻 **Terminal & Berkas** | Terminal Linux penuh dan pengelola berkas untuk mengedit, mengunggah, dan mengunduh. |
| ⏱️ **Program latar** | Jalankan perintah apa pun terus-menerus, dengan mulai ulang otomatis dan jadwal aktif. |
| 💾 **Cadangan** | Simpan dan pulihkan data bot, website, serta jadwal dalam satu berkas. |
| 🌏 **Dua bahasa** | Bahasa Indonesia dan English, bisa diganti kapan saja di Pengaturan. |
| 🔒 **Privasi** | Tanpa telemetri, iklan, atau akun. Token disimpan terenkripsi dengan Android Keystore. |

## Instalasi

1. Buka halaman [**Rilis terbaru**](https://github.com/turnipmegamind-afk/HostBox/releases/latest).
2. Unduh berkas `HostBox-vX.Y.Z.apk` di bagian **Assets**.
3. Buka berkasnya, lalu izinkan **Instal aplikasi tidak dikenal** bila diminta.
4. Buka HostBox, ketuk **Mulai**, lalu pilih tab **Bot** atau **Website** dan ikuti langkah di layar.

**Kebutuhan:** Android 7.0 atau lebih baru (ARM64, ARMv7, atau x86_64), ruang kosong minimal 1,5 GB, dan
koneksi internet untuk pemasangan awal.

> [!TIP]
> Agar server tidak dimatikan Android, nonaktifkan optimasi baterai untuk HostBox dan biarkan HP terhubung ke
> pengisi daya. Beberapa merek (Xiaomi, Oppo, Vivo, Huawei) juga punya pengaturan **Autostart** yang perlu diaktifkan.

<details>
<summary>Memeriksa keaslian APK (opsional)</summary>

Setiap rilis menyertakan `SHA256SUMS.txt`. Bandingkan isinya dengan hasil perintah berikut:

```sh
sha256sum HostBox-vX.Y.Z.apk
```
</details>

## Mengelola database dengan Adminer

Adminer adalah pengelola database berbasis web yang ikut di dalam HostBox. Satu tampilan dipakai untuk MariaDB
dan PostgreSQL, dan dirancang untuk layar HP.

**Yang bisa dilakukan**

- Menelusuri database, schema, dan tabel, lengkap dengan pencarian tabel.
- Melihat isi tabel per halaman dan mengurutkannya berdasarkan kolom mana pun.
- Menambah, mengubah, dan menghapus baris lewat formulir, termasuk mengisi nilai `NULL`.
- Melihat struktur tabel: nama kolom, tipe data, nullable, default, dan primary key.
- Menjalankan satu atau beberapa query SQL sekaligus, dengan riwayat 20 query terakhir.
- Mengimpor berkas `.sql`, mengekspor tabel ke CSV atau SQL, dan mengekspor hasil query ke CSV.

**Cara memakai**

1. **Paket aplikasi:** pasang **Node.js + npm**.
2. **Layanan:** nyalakan **MariaDB** atau **PostgreSQL**.
3. **Database → Adminer:** ketuk **Pasang dan nyalakan**.
4. Pilih engine di bagian atas layar, lalu ketuk **Buka MariaDB** atau **Buka PostgreSQL**.

Browser akan terbuka dan langsung masuk tanpa perlu mengetik password. Setelah HostBox diperbarui, ketuk
**Perbarui** di bagian Adminer untuk memakai versi Adminer terbaru.

**Cara kerjanya**

- Adminer beserta pustakanya (`mysql2` dan `pg`) sudah dikemas di dalam APK, jadi pemasangannya tidak
  mengunduh apa pun dan tidak menjalankan `npm install`.
- Adminer dipasang ke `/root/adminer` di dalam Debian dan berjalan sebagai **Program latar** (`node server.js`).
  Bila berhenti tanpa sengaja, HostBox menyalakannya kembali secara otomatis.
- Tombol **Buka** membuka `http://127.0.0.1:8088` beserta tiket masuk. Dengan tiket itu, Adminer terhubung
  lewat socket lokal: MariaDB memakai akun `root` dengan password acak di `/root/.my.cnf`, sedangkan
  PostgreSQL memakai akun `postgres`.
- Login manual dengan user dan password tetap tersedia, misalnya untuk menguji akun database yang Anda buat sendiri.

> [!IMPORTANT]
> Tombol **Buka** memberi akses penuh (superuser) ke database. Gunakan dengan hati-hati, terutama saat
> menghapus baris atau menjalankan query yang mengubah data.

**Keamanan**

- Adminer hanya mendengarkan `127.0.0.1:8088`, juga saat **Akses jaringan lokal** aktif. Port 8088 tidak bisa
  dipakai proyek web dan tidak tersedia di Tautan publik cepat. Jangan arahkan tunnel bernama ke port ini.
- Tiket masuk ditandatangani dengan HMAC-SHA256 memakai kunci yang disimpan terenkripsi dengan Android Keystore. Tiket hanya
  berlaku 2 menit dan hanya bisa dipakai sekali, lalu langsung dihapus dari alamat browser. Aplikasi lain di HP
  memang dapat menjangkau port 8088, tetapi tanpa kunci itu mereka hanya mendapat halaman login.
- Password database tidak pernah disimpan di browser. Sesi berakhir otomatis setelah 2 jam tidak dipakai.
- Formulir tambah, ubah, dan hapus baris memakai query berparameter untuk mencegah SQL injection, dan isi
  database selalu ditampilkan sebagai teks biasa untuk mencegah XSS.

**Batasan**

- Mengubah dan menghapus baris hanya bisa dilakukan pada tabel yang memiliki primary key.
- Hasil query yang ditampilkan dibatasi 1.000 baris supaya HP tetap ringan.
- Ekspor SQL untuk PostgreSQL hanya berisi data. Untuk struktur tabel, gunakan
  `runuser -u postgres -- pg_dump -h /tmp --schema-only NAMA` di Terminal.
- Jumlah baris pada daftar tabel adalah perkiraan (bertanda `~`). Jumlah pastinya terlihat di tab **Data**.

## Pertanyaan umum

**Apakah HP saya perlu di-root?**
Tidak. HostBox berjalan tanpa root. Mode root hanya pilihan lanjutan.

**Apakah nomor WhatsApp saya aman?**
Bot WhatsApp memakai pustaka tidak resmi (Baileys), dan WhatsApp dapat memblokir nomor yang memakainya.
**Gunakan nomor cadangan, jangan nomor utama.** Bot Telegram memakai API resmi dan tidak berisiko seperti ini.

**Mengapa Adminer menolak tautan dengan pesan "kedaluwarsa" atau "sudah dipakai"?**
Tautan masuk sengaja dibuat sekali pakai dan hanya berlaku 2 menit. Kembali ke **Database → Adminer** dan ketuk
**Buka** lagi.

**Apakah website saya bisa dibuka dari internet?**
Bisa, lewat menu **Tautan publik** (Cloudflare Tunnel). Secara bawaan semua layanan hanya bisa diakses dari HP itu sendiri.

**Apa yang terjadi bila aplikasi dihapus?**
Seluruh isi sistem Linux ikut terhapus. Buat cadangan terlebih dahulu dari menu **Cadangan**.

**Apa saja batasannya?**
Port di bawah 1024 tidak bisa dipakai, dan systemd, Docker, serta modul kernel tidak tersedia. Kinerja mengikuti
spesifikasi HP. Selengkapnya ada di menu **Panduan** di dalam aplikasi.

## Keamanan dan privasi

- Tidak ada data yang dikirim ke server pengembang. HostBox tidak memakai analitik, iklan, atau akun.
- Token bot disimpan terenkripsi, dan log otomatis dibersihkan dari token, nomor telepon, serta kode pairing.
- Unduhan sistem Linux hanya lewat HTTPS dan diverifikasi dengan SHA-256.
- Adminer hanya bisa dibuka dari HP itu sendiri dan masuk otomatis lewat tiket sekali pakai.
  Detailnya ada di bagian [Adminer](#mengelola-database-dengan-adminer).

Menemukan celah keamanan? Mohon laporkan secara pribadi lewat
[Security Advisories](https://github.com/turnipmegamind-afk/HostBox/security/advisories/new), bukan lewat Issue publik.

## Untuk pengembang

Arsitektur, cara build, pengujian, dan asumsi teknis ada di [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).
Langkah membuat rilis ada di [docs/RELEASING.md](docs/RELEASING.md), dan riwayat perubahan di [CHANGELOG.md](CHANGELOG.md).

Dibangun dengan Kotlin, Jetpack Compose, Room, Koin, dan OkHttp. Linux disediakan oleh proot (Termux) dan Debian.

## Kontribusi

Laporan bug dan saran fitur sangat diterima di tab [Issues](https://github.com/turnipmegamind-afk/HostBox/issues).
Sertakan model HP, versi Android, versi HostBox, dan potongan log dari **Lainnya > Catatan teknis**.

## Lisensi dan kredit

HostBox adalah perangkat lunak open source. Lihat [LICENSE](LICENSE) untuk lisensi proyek dan [NOTICE](NOTICE)
untuk daftar perangkat lunak pihak ketiga beserta lisensinya.

HostBox tidak berafiliasi dengan WhatsApp, Telegram, Cloudflare, maupun Debian. Semua merek dagang adalah milik
pemiliknya masing-masing.

---

## English

**HostBox turns an Android phone into a pocket server.** Run WhatsApp bots, Telegram bots, and websites right
from your phone, with no root and no computer. It ships a Debian system running through proot, plus a terminal,
file manager, MariaDB/PostgreSQL, SSH, background programs with schedules, backups, and public links via
Cloudflare Tunnel. The app is available in Indonesian and English.

**Adminer:** a built-in, mobile-friendly web manager for MariaDB and PostgreSQL. Install **Node.js + npm** from
Packages, start a database from Services, then tap **Install and start** under **Database → Adminer**. **Open**
signs you in through a local socket with a one-time link (HMAC-signed, valid for 2 minutes). Adminer listens on
`127.0.0.1:8088` only.

**Install:** download `HostBox-vX.Y.Z.apk` from the [latest release](https://github.com/turnipmegamind-afk/HostBox/releases/latest),
open it, and allow installs from unknown sources. Requires Android 7.0+ and at least 1.5 GB of free space.

> [!WARNING]
> The WhatsApp bot uses an unofficial library and WhatsApp may ban its number. Use a spare number.

<div align="center">
<sub>Dibuat oleh <a href="https://github.com/turnipmegamind-afk">turnipmegamind</a> · Made in Indonesia 🇮🇩</sub>
</div>
