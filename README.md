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
| 🗄️ **Database** | MariaDB dan PostgreSQL, lengkap dengan layar query SQL dan Adminer (kelola tabel lewat tampilan web). |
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

## Pertanyaan umum

**Apakah HP saya perlu di-root?**
Tidak. HostBox berjalan tanpa root. Mode root hanya pilihan lanjutan.

**Apakah nomor WhatsApp saya aman?**
Bot WhatsApp memakai pustaka tidak resmi (Baileys), dan WhatsApp dapat memblokir nomor yang memakainya.
**Gunakan nomor cadangan, jangan nomor utama.** Bot Telegram memakai API resmi dan tidak berisiko seperti ini.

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

**Install:** download `HostBox-vX.Y.Z.apk` from the [latest release](https://github.com/turnipmegamind-afk/HostBox/releases/latest),
open it, and allow installs from unknown sources. Requires Android 7.0+ and at least 1.5 GB of free space.

> [!WARNING]
> The WhatsApp bot uses an unofficial library and WhatsApp may ban its number. Use a spare number.

<div align="center">
<sub>Dibuat oleh <a href="https://github.com/turnipmegamind-afk">turnipmegamind</a> · Made in Indonesia 🇮🇩</sub>
</div>
