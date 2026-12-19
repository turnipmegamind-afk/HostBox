# Adminer HostBox

Pengelola database **MariaDB** dan **PostgreSQL** berbasis web untuk HostBox (PondokServer).
Tampilannya dibuat khusus untuk layar HP dengan gaya neobrutalist.

## Fitur

- Pindah engine MariaDB / PostgreSQL dari satu aplikasi
- Daftar database dan tabel (termasuk schema PostgreSQL), dengan pencarian tabel
- Lihat isi tabel: per halaman, bisa diurutkan per kolom
- Tambah, edit, dan hapus baris (untuk tabel yang punya primary key)
- Lihat struktur tabel: kolom, tipe, null, default
- Jalankan SQL, termasuk beberapa query sekaligus, plus riwayat 20 query terakhir
- Import file `.sql`
- Ekspor tabel ke CSV atau SQL, dan ekspor hasil query ke CSV
- Koneksi bisa disimpan (password tidak pernah disimpan)

## Menjalankan dari HostBox (disarankan)

1. Menu **Paket aplikasi**: pasang **Node.js + npm**.
2. Menu **Layanan**: nyalakan MariaDB atau PostgreSQL.
3. Menu **Database**, bagian **Adminer**: ketuk **Pasang dan nyalakan**.
4. Ketuk **Buka MariaDB** atau **Buka PostgreSQL**. Browser terbuka dan langsung masuk tanpa password.

Tautan dari tombol Buka hanya berlaku 2 menit dan sekali pakai. Kalau kedaluwarsa, ketuk Buka lagi.
Login biasa dengan user dan password tetap bisa dipakai.

## Menjalankan di Termux

```bash
pkg install nodejs
cd adminer
npm install
npm start
```

Lalu buka `http://127.0.0.1:8088` di browser HP.

Ganti port atau host lewat variabel lingkungan:

```bash
PORT=9000 npm start
HOST=0.0.0.0 npm start   # bisa dibuka dari perangkat lain di Wi-Fi yang sama
```

> Secara bawaan server hanya mendengarkan `127.0.0.1`, jadi hanya bisa dibuka dari HP itu sendiri.
> Pakai `HOST=0.0.0.0` hanya di jaringan yang kamu percaya, karena siapa pun di jaringan itu
> bisa membuka halaman login-nya.

## Menyiapkan database di Termux

**MariaDB**

```bash
pkg install mariadb
mysqld_safe &            # jalankan server
mariadb -u $(whoami)     # masuk pertama kali (tanpa password)
```

Buat user untuk Adminer:

```sql
CREATE USER 'admin'@'localhost' IDENTIFIED BY 'passwordmu';
GRANT ALL PRIVILEGES ON *.* TO 'admin'@'localhost';
FLUSH PRIVILEGES;
```

**PostgreSQL**

```bash
pkg install postgresql
initdb $PREFIX/var/lib/postgresql
pg_ctl -D $PREFIX/var/lib/postgresql start
createuser --superuser --pwprompt admin
```

## Struktur folder

```
adminer/
├── server.js        server HTTP + API
├── lib/db.js        driver MariaDB & PostgreSQL
└── public/          tampilan web (HTML, CSS, JS)
```

## Catatan

- Hasil query yang ditampilkan dibatasi 1.000 baris supaya HP tidak berat.
- Ekspor SQL untuk PostgreSQL hanya berisi data (`INSERT`). Untuk struktur tabel, pakai `pg_dump --schema-only`.
- Jumlah baris di daftar tabel adalah perkiraan (tanda `~`). Jumlah pasti terlihat di tab Data.
- Untuk host, isi path yang diawali `/` untuk memakai socket, misalnya `/run/mysqld/mysqld.sock` (MariaDB) atau `/tmp` (PostgreSQL).
