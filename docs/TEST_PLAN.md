# Test plan dan hasil

## Sudah dijalankan

| Uji | Hasil |
|---|---|
| `sh test-core.sh`: traversal ZIP/TAR, normalisasi path, checksum dan resume, state machine worker, rotasi backup, restore gagal di tengah, parser apt, deteksi service mati, redaksi, sintaks shell | 24/24 lulus |
| `node --test tests/bots.test.js` | 4/4 lulus |
| `scripts/fetch-proot.py` terhadap paket tiruan (termasuk penolakan checksum) | lulus |

## Belum dijalankan

- Kompilasi `:app`, build APK, workflow GitHub Actions.
- `AppTest` (service, worker, settings, navigasi). Uji worker hanya memeriksa status yang
  diinginkan, bukan proses Linux sungguhan.
- Unduhan proot dan Debian sungguhan; perilaku proot, apt, dan service di perangkat.

## Uji manual di perangkat (kriteria penerimaan)

- [ ] APK terbangun
- [ ] Install baru: Debian terunduh, terverifikasi, terekstrak (matikan jaringan di tengah, lalu ulangi)
- [ ] Terminal: `cat /etc/debian_version`
- [ ] Pasang Node.js, lalu `node -v`
- [ ] Worker `while true; do date; sleep 2; done`: start, stop, restart, log
- [ ] nginx: `http://localhost:8080` menampilkan halaman PHP
- [ ] Backup, ubah berkas, restore
- [ ] ZIP berisi `../x` ditolak di menu Script
- [ ] Token dan nomor tidak muncul di menu Log maupun `adb logcat`
- [ ] Geser aplikasi dari recent apps: proses tetap berjalan
- [ ] Semua di atas tanpa root
- [ ] MariaDB dan PostgreSQL: buat dan hapus database
- [ ] Ukuran APK per ABI dicatat

## 0.2.0

Diamati di perangkat pada 0.1.0: Debian terpasang, terminal jalan; `npm install` bot WhatsApp gagal (ENOENT) dan pairing putus. Perbaikan 0.2.0 untuk keduanya belum diverifikasi di perangkat.

## 0.4.0

Dari uji perangkat 0.3.0: Stop/Restart tidak bekerja, status service selalu STOPPED, PostgreSQL gagal initdb, impor script gagal. Perbaikannya perlu diuji ulang di perangkat; ketahanan (G) dan cadangan/tautan (H) belum diuji sama sekali.
