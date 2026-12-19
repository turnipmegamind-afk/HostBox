# Risiko dan known limitations

| Risiko | Dampak | Mitigasi / tindakan |
|---|---|---|
| Android 10+ membatasi eksekusi berkas di penyimpanan aplikasi. Desain bergantung pada loader proot di `nativeLibraryDir` | Debian bisa gagal jalan di sebagian perangkat | Uji ini paling awal |
| Biner proot Termux dipakai di luar Termux | Bisa gagal memuat atau crash | Uji per ABI; bila gagal, bangun proot sendiri dengan NDK |
| Android 12+ phantom process killer, penghemat baterai vendor | Proses anak dibunuh | Supervisor merestart; matikan optimasi baterai |
| Google Play: foreground service `specialUse` dan kode yang diunduh saat runtime | Bisa ditolak | Distribusi di luar Play, atau siapkan justifikasi |
| Bot WhatsApp tidak resmi | Nomor diblokir | Persetujuan eksplisit; pakai nomor cadangan |
| Script impor dan paket npm berjalan dengan akses penuh ke Debian | Pencurian sesi/data | Hanya impor kode tepercaya |
| Secret diberikan ke bot lewat environment | Script lain dalam UID yang sama bisa membacanya | Jangan jalankan script tak dikenal |
| Redaksi log berbasis pola | Secret berformat tidak umum bisa lolos | Jangan mencetak secret di script |
| Akses LAN aktif | Web, database, SSH terlihat di jaringan | Default mati |
| Restore mengganti `/root` | Sesi dan password lama kembali | Ada pratinjau, konfirmasi, rollback berkas |
| Data worker di database tidak ikut rollback transaksional | Restore bisa setengah jalan bila JSON rusak sebagian | Buat backup sebelum restore |

Known limitations lain: AI offline belum ada; versi paket yang ditampilkan hanya paket pertama
dalam preset; kegagalan service baru terlihat lewat status dan log, tanpa notifikasi terpisah.
