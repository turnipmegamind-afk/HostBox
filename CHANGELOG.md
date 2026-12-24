# Riwayat perubahan

## [0.7.7] - 2026-12-24

### Diperbaiki
- **Token Telegram tersimpan terikat ke bot pemiliknya**, sehingga bot lain tidak memakai token bot sebelumnya.
- **Worker dan layanan pulih setelah aplikasi diperbarui atau perangkat dinyalakan ulang**: status macet dibersihkan dan program latar yang aktif dijalankan kembali.
- **Modul bot bawaan memakai versi yang kompatibel**: versi Baileys dan Pino diperiksa, modul tidak dipasang bila tidak cocok, dan build WhatsApp memakai lockfile serta mewajibkan Baileys 6.7.22 atau lebih baru.
- **Bot tetap mencoba saat offline**: kegagalan jaringan tidak langsung dihitung sebagai gagal final; notifikasi dikirim saat bot benar-benar gagal dan izin notifikasi tersedia.
- **Instalasi ulang komponen tidak menghilangkan modul**: pemasangan ulang berjalan bila perlu, dan kegagalan npm saat offline mempertahankan atau memulihkan `node_modules` serta lockfile lama.
- **Cadangan lebih aman**: bot dijeda selama pencadangan, sisa berkas sementara dibersihkan, dan berkas yang berubah atau hilang tidak membuat cadangan gagal.
- **Ekspor SQL Adminer mempertahankan BLOB** sebagai nilai biner MariaDB/PostgreSQL, dan URL permintaan yang rusak dibalas HTTP 400 tanpa mematikan Adminer.
- **Memutus WhatsApp membersihkan semua sesi**: folder `sesi`, `session`, dan subfolder yang memiliki `creds.json` berisi akun dihapus tanpa mengikuti symlink atau menghapus folder script.
- **Workflow pengujian** menjalankan tes Adminer dan Gradle di GitHub Actions.

## [0.7.6] - 2026-12-24

### Diperbaiki
- **Library bawaan script tidak lagi hilang saat impor**: hanya `node_modules` milik proyek utama
  yang dilewati saat impor ZIP atau folder; `node_modules` bersarang di dalam script ikut tersimpan.
- **Cadangan mempertahankan library script impor**: hanya `node_modules` proyek utama yang dilewati.
- **Memilih bot lain tidak mematikan bot yang sedang berjalan**: mengganti pilihan di halaman Bot
  kini hanya mengganti bot yang ditampilkan dan membatalkan pairing, tanpa menghentikan worker lama.

## [0.7.5] - 2026-12-23

### Diubah
- Tombol "Jadikan utama" / "Make featured" dihapus dari halaman Program latar.

## [0.7.4] - 2026-12-23

### Ditambahkan
- **Gambar menu bot script lebih andal**: HostBox mendeteksi lokasi gambar yang dibaca script,
  menerima JPG/PNG/WebP, dan memulai ulang bot aktif setelah gambar diganti atau dihapus.
  Gambar menu kustom kini dipertahankan saat script diperbarui tanpa instalasi bersih.
- **Halaman panjang lebih ringan**: bagian di Alat bot, Panduan, Pengaturan, dan Tentang dapat
  dilipat, sehingga isi yang tertutup tidak dirender.

### Diperbaiki
- Diagnosis bot memeriksa kode, dependensi, Node.js, dan status bot bawaan serta script terpilih.
- Daftar log diperbarui otomatis tanpa berpindah halaman.
- Impor script bersih dinonaktifkan sampai nama script valid.
- Impor, ekspor, log, dan unggah gambar tidak lagi berisiko crash saat stream gagal dibuka.

## [0.7.3] - 2026-12-23

### Ditambahkan
- **Adminer berbahasa Inggris**: antarmuka dan pesan kesalahan Adminer kini mengikuti bahasa aplikasi.
  Tautan Buka mengirim bahasa yang dipilih, dan Adminer menyimpannya selama halaman terbuka.
- **Gambar menu WhatsApp untuk bot script**: menu Alat bot kini menulis `data/menu.jpg` ke folder
  script bot WhatsApp yang dipilih di halaman Bot, bukan hanya ke bot bawaan.

### Diubah
- Tombol "Jadikan utama" dihapus dari halaman Impor script dan disembunyikan untuk script di Program
  latar. Script lama yang sempat dijadikan utama tidak lagi tampil sebagai program utama di Beranda.
- Riwayat versi di Tentang diperbarui sampai 0.7.3, dan kredit dilengkapi dengan libtalloc,
  libandroid-shmem, mysql2, pg, long, serta Okio.
- Catatan rilis GitHub memakai seluruh isi CHANGELOG seperti sebelum migrasi paket.

## [0.7.2] - 2026-12-23

### Diperbaiki
- **Status program latar tidak lagi basi**: menyalakan/menghentikan program dan layanan kini
  diserialkan dengan pengawas, jadi status di database dan Beranda tidak tertinggal di RUNNING
  setelah proses dihentikan.
- **Bot tidak berjalan ganda**: Start/Stop/Restart/Hapus di menu Program latar ikut menutup sesi
  terminal `script-<nama>`; `setWorker` juga menutup sesi terminal script agar tidak ada dua bot
  memakai sesi yang sama.
- **Kode pairing tidak lagi tersimpan di log**: pola `KODE PAIRING: XXXX-XXXX` kini disamarkan
  selain `Pairing code: ...`.
- **Pairing profil lebih andal**: status tidak macet di "Meminta kode…" saat proses keluar dengan
  kode 0, deteksi "paired" tidak lagi salah mengenali "not paired", dan proses pairing lama tidak
  menimpa status saat ganti profil atau bot.
- **Keystore tidak lagi diakses di main thread/tiap tick**: nilai rahasia di-cache dan penyimpanan
  token, nomor pemilik, serta tautan Adminer dijalankan di latar belakang.
- **Folder script yang hilang** memberi pesan jelas saat penyiapan; deteksi sesi profil memindai
  semua subfolder `creds.json` dengan akun.
- **Terminal pairing** memakai perintah script (`worker.command`), menutup sesi lama sebelum
  membuka, dan menyembunyikan terminal ikut menghentikannya.
- **Dependensi tidak diubah saat bot berjalan**: npm/Adminer/update script menghentikan worker
  lebih dulu; impor ulang juga menghentikan script lama dan ekstensi `.JS` dikenali.
- **Jadwal hemat baterai**: worker yang sedang tidur membiarkan service berhenti dan dibangunkan
  alarm (exact alarm bila diizinkan); wake lock dipegang selama ada yang dijadwalkan berjalan;
  service lama tidak lagi mematikan proses service baru.
- **Port proyek duplikat ditolak**; tunnel menghentikan tunnel lama lebih dulu, hanya menerima
  port proyek aktif, dan menampilkan pesan saat cloudflared gagal.
- **ProcessHost**: pid file basi dibersihkan sebelum mulai, hentikan aman saat pid kosong, `tail`
  tidak error saat log dikosongkan bersamaan, dan exception `onLine` tidak mematikan pembaca log.
- **RootfsInstaller**: reinstall memakai folder cadangan sehingga rootfs lama tidak hilang bila
  rename gagal, instalasi ganda memberi pesan, dan versi paket dirapikan.
- **Bot JS**: pengingat tidak terhapus saat dibatasi rate limiter, `store.json` rusak tidak
  membuat bot crash, dan bot WhatsApp bawaan keluar dengan kode 1 saat belum tersambung.
- Stop all juga membersihkan status pairing, membatalkan alarm, dan membuang antrean job.
- Format jam jadwal yang salah memberi pesan validasi, bukan exception mentah.

## [0.7.1] - 2026-12-22

### Ditambahkan
- **Pilihan bot di halaman Bot WhatsApp / Telegram**: pilih bot bawaan HostBox atau salah satu
  script yang sudah diimpor sebagai bot. Script yang dipilih tampil juga di kartu Beranda.
- **Pairing tanpa terminal untuk script**: pada halaman Bot WhatsApp, script yang dipilih bisa
  dipasangkan langsung dengan nomor bot; kode pairing muncul di layar seperti bot bawaan.
  Script yang sudah pernah dipasangkan lewat terminal langsung terdeteksi tersambung, jadi cukup
  menyalakan sakelar Aktifkan.
- Token Telegram yang tersimpan ikut dikirim ke script terpilih sebagai variabel `BOT_TOKEN`.

### Diperbaiki
- Menyalakan bot menghentikan proses pairing yang masih berjalan, sehingga tidak ada dua bot
  memakai sesi yang sama.

## [0.7.0] - 2026-12-22

### Ditambahkan
- **Script/program utama**: pilih satu script atau program latar lewat tombol "Jadikan utama" di
  halaman Impor script atau Program latar. Script itu tampil di Beranda dengan sakelar aktif/nonaktif
  cepat, jadi tidak perlu membuka halaman Script atau Worker hanya untuk menyalakan/mematikannya.
  Untuk bot yang dijalankan lewat terminal pairing, sakelar Beranda juga menutup sesi terminalnya.

## [0.6.9] - 2026-12-22

### Diperbaiki
- Tombol **Hentikan** pada script tidak lagi meleset untuk bot yang dijalankan lewat "Jalankan di
  terminal (untuk pairing)". Sesi terminal bot tersebut kini ikut dihentikan, jadi tidak perlu lagi
  Ctrl+C manual di terminal. Tombol **Jalankan** juga menutup sesi terminal lama agar bot tidak
  berjalan ganda.

## [0.6.8] - 2026-12-22

### Ditambahkan
- Terminal kini menampilkan warna sesuai tema: prompt `hostbox` berwarna, `ls` menghitam-putih tidak
  lagi (folder biru, `.js` hijau, `.log` merah), dan grep ikut berwarna. Sebelumnya hanya latar yang
  berganti karena shell tidak pernah mengirim kode warna ANSI.

### Diubah
- Paket aplikasi menjadi `id.hostbox`. Terpasang sebagai aplikasi baru: data Debian dan sesi bot dari
  `id.pondok.server.lite` tidak ikut pindah, pasang ulang Debian dari menu Setup.
- Versi proot dikunci (`scripts/proot.lock`) dan dependensi bot WhatsApp dikunci (`package-lock.json`)
  agar build bisa diulang dengan hasil yang sama.

## [0.6.7] - 2026-12-20

### Diperbaiki
- Adminer: query contoh di tab SQL tidak lagi tertinggal setelah pindah database, sehingga tidak tercampur dengan query baru dan memicu error seperti `relation "..." does not exist`.
- Adminer: query contoh ikut berganti saat memilih tabel lain, dan hasil query lama dibersihkan saat pindah database. Query yang Anda ketik sendiri tidak pernah dihapus.

## [0.6.6] - 2026-12-20

### Ditambahkan
- Adminer kini menyatu dengan aplikasi: bagian **Adminer** di menu Database untuk memasang, menyalakan, mematikan, dan membukanya, tanpa Termux.
- Tombol **Buka** langsung masuk ke MariaDB atau PostgreSQL tanpa mengetik password.
- Adminer beserta komponennya ikut di dalam APK, jadi tidak perlu `npm install` di HP.
- Panduan Database menjelaskan cara memakai Adminer.

### Diubah
- Dokumentasi Adminer dipindahkan ke README utama (bagian "Mengelola database dengan Adminer"); `adminer/README.md` dihapus.
- NOTICE mencantumkan lisensi mysql2, pg, dan dependensinya yang ikut di dalam APK.

### Keamanan
- Tautan masuk dari aplikasi hanya berlaku 2 menit dan sekali pakai, ditandatangani dengan kunci rahasia yang disimpan di Keystore.
- Adminer selalu hanya mendengarkan `127.0.0.1`, meski Akses jaringan lokal aktif, dan port 8088 tidak bisa dipakai proyek web.

## [0.6.5] - 2026-12-19

### Ditambahkan
- Adminer untuk MariaDB dan PostgreSQL (folder `adminer/`), tampilan neobrutalist untuk HP.
- Lihat database, tabel, dan struktur tabel; isi tabel per halaman dan bisa diurutkan.
- Tambah, edit, dan hapus baris (untuk tabel yang punya primary key).
- Jalankan SQL, riwayat query, import `.sql`, ekspor CSV/SQL.
- Simpan koneksi tanpa password.

### Keamanan
- Adminer hanya bisa dibuka dari HP sendiri (`127.0.0.1`) secara bawaan.
- Password tidak disimpan di browser; sesi habis setelah 2 jam.
- Perlindungan SQL injection dan XSS.


## [0.6.4] - 2026-12-19

### Diperbaiki
- PostgreSQL tidak lagi macet saat pertama kali dinyalakan (initdb berhenti di "sele⁷cting default max_connections").
- Log layanan kini mencatat kode berhenti setiap kali program mati.

## [0.6.3] - 2026-12-19

### Ditambahkan
- Tema gelap di Pengaturan > Tema (Otomatis, Terang, Gelap).
- Paket warna dan ukuran huruf terminal di Pengaturan > Tampilan terminal.

### Diperbaiki
- Teks terminal tidak terlihat di latar terang.
- Tombol panah terminal kini berulang saat ditahan.
- Ikon aplikasi tidak lagi berlatar putih.

## [0.6.2] - 2026-12-19

### Diperbaiki
- Mode root kini bisa dinonaktifkan meski akses root tidak tersedia.
- Mode root hanya bisa diaktifkan jika akses root benar-benar diberikan.
- Splash screen Android 12+ tidak lagi berlatar putih.

## [0.6.1] - 2026-12-19

### Update

## [0.6.0] - 2026-12-19

### Ditambahkan
- Pilihan bahasa Inggris di **Pengaturan > Bahasa**. Perubahan langsung berlaku di semua layar, notifikasi, dan pesan.
- Ilustrasi server "bangun" pada kartu **Server aktif** di Beranda.
- Rilis otomatis: APK dan `SHA256SUMS.txt` dilampirkan ke setiap GitHub Release.

### Diubah
- Ikon aplikasi di layar utama Android kini sama dengan ikon berbingkai di dalam aplikasi.
- Perpindahan tab lebih cepat dan halus.
- APK dibuat sebagai varian release sehingga tampilan jauh lebih lancar.
- Seluruh teks bahasa Indonesia dirapikan agar lebih jelas dan konsisten.
- Waktu aktif server ditampilkan dalam format `0:00:32`.

### Diperbaiki
- Layar Bot dan Layanan tidak lagi tersendat saat dibuka.
- Status program di menu **Alat bot** dan **Program latar** tidak lagi tampil sebagai kode mentah seperti `RUNNING`.

## [0.5.0]
- Nama HostBox, tampilan baru, panduan lengkap, dan halaman Tentang.

## [0.4.2]
- Status cloudflared, salin tautan, dan perbaikan PostgreSQL.

## [0.4.1]
- Pengelola log.

## [0.4.0]
- Hentikan dan Mulai ulang berfungsi, pilih banyak berkas, dan hapus paket.

## [0.3.0]
- Layar Berkas baru dan impor folder.

## [0.2.0]
- Tampilan untuk pemula.

## [0.1.0]
- Rilis awal.
