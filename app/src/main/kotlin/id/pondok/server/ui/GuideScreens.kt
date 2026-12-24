package id.pondok.server.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.pondok.server.BuildConfig
import id.pondok.server.Lang
import id.pondok.server.tr

private val topicsId: List<Pair<String, String>> = listOf(
    "Mulai cepat" to """
        HostBox mengubah HP Android menjadi server kecil yang dapat menjalankan bot WhatsApp, bot Telegram, dan website secara terus-menerus. Di dalamnya terdapat sistem Linux (Debian) yang berjalan tanpa root.

        1. Buka tab Bot atau Website, lalu ketuk Siapkan sekarang. Linux dan komponen yang diperlukan akan dipasang otomatis dalam 5–15 menit.
        2. Ikuti langkah di layar (nomor, token, atau kode pairing).
        3. Geser sakelar Aktifkan.
        4. Pastikan HP tetap terhubung ke internet dan nonaktifkan optimasi baterai untuk HostBox.
    """,
    "Tab Beranda" to """
        Ringkasan kondisi server. Kartu status menunjukkan apakah ada layanan yang berjalan; sakelarnya digunakan untuk menghentikan semua layanan sekaligus. Di bawahnya terdapat pemakaian RAM, penyimpanan, baterai, dan suhu HP, diikuti kartu bot dan website serta cuplikan log terbaru.

        Server di HP bekerja paling baik saat terhubung ke pengisi daya dan suhunya tidak terlalu panas.
    """,
    "Bot WhatsApp" to """
        Bot bawaan dengan fitur menu, ping, catatan, pengingat, sambutan anggota baru, anti-tautan, dan kick (khusus admin grup). Tidak tersedia fitur kirim massal.

        Anda juga dapat memakai script bot hasil impor: pilih namanya di bagian "Bot yang dipakai" pada halaman ini. Langkah: (1) Siapkan bot. (2) Masukkan nomor yang akan digunakan sebagai bot, ketuk Minta kode, lalu di WhatsApp nomor bot buka Setelan > Perangkat tertaut > Tautkan perangkat > Tautkan dengan nomor telepon, dan masukkan kodenya. (3) Aktifkan bot, lalu kirim !menu dari nomor lain.

        Script yang sudah pernah dipasangkan lewat terminal langsung terdeteksi tersambung, jadi cukup nyalakan sakelar Aktifkan.

        Gambar menu bot dapat diganti di Lainnya > Alat bot. HostBox mencari lokasi gambar yang dibaca script, dan bot yang sedang aktif dimulai ulang otomatis setelah gambar diganti.

        Penting: bot ini menggunakan pustaka tidak resmi. Penggunaannya melanggar ketentuan WhatsApp dan nomor dapat diblokir. Gunakan nomor cadangan, bukan nomor utama.
    """,
    "Bot Telegram" to """
        Bot dengan fitur menu, catatan, pengingat, katalog sederhana, dan status. Menggunakan API resmi Telegram.

        Anda juga dapat memakai script bot hasil impor: pilih namanya di bagian "Bot yang dipakai" pada halaman ini. Token yang Anda simpan dikirim ke script sebagai variabel BOT_TOKEN.

        Langkah: buka @BotFather di Telegram, kirim /newbot, salin token, tempel di HostBox, lalu ketuk Simpan token. Token disimpan terenkripsi di HP dan tidak pernah ditulis ke log. Aktifkan bot, lalu kirim /menu ke bot Anda.
    """,
    "Website" to """
        Menjalankan situs dari HP menggunakan nginx dan PHP. Halaman bawaan tersedia di http://localhost:8080 (hanya dapat dibuka dari HP ini). Konten situs berada di folder /var/www dan dapat diubah melalui Lainnya > Berkas.

        Untuk beberapa situs dengan port berbeda, gunakan Lainnya > Proyek web. Agar dapat dibuka dari perangkat lain di Wi-Fi yang sama, aktifkan Akses jaringan lokal di Pengaturan. Untuk akses dari internet, gunakan Tautan publik.
    """,
    "Berkas" to """
        Pengelola berkas untuk isi sistem Linux. Ketuk folder untuk membukanya dan ketuk berkas untuk mengeditnya. Tombol + digunakan untuk membuat berkas atau folder baru, serta mengimpor berkas atau folder dari HP. Tekan lama untuk memilih beberapa item, lalu salin, pindahkan, atau hapus. Menu titik tiga di setiap baris menyediakan opsi ganti nama dan simpan ke perangkat. Jika nama sudah digunakan, Anda dapat memilih untuk menimpa, melewati, atau menyimpan keduanya.

        Hanya isi sistem Linux yang ditampilkan, bukan seluruh penyimpanan HP.
    """,
    "Terminal" to """
        Layar perintah Linux untuk menjalankan apa pun yang tidak tersedia sebagai tombol. Tombol di bagian bawah layar: Ctrl, Esc, Tab, panah, dan Tempel. Tekan Ctrl lalu C untuk menghentikan perintah yang sedang berjalan.

        Berhati-hatilah dengan perintah yang menghapus data, karena tindakan tersebut tidak dapat dibatalkan.
    """,
    "Paket aplikasi" to """
        Perangkat lunak tambahan yang dapat dipasang. Pasang hanya yang diperlukan, karena setiap paket menggunakan ruang penyimpanan dan RAM.

        Node.js + npm: untuk menjalankan bot dan program JavaScript. Sudah termasuk git.
        nginx + PHP: web server nginx, PHP-FPM, PHP CLI, serta ekstensi MySQL dan PostgreSQL. Diperlukan oleh fitur Website.
        MariaDB: database yang kompatibel dengan MySQL. Port 3306.
        PostgreSQL: database populer lainnya. Port 5432. Menjalankan dua database sekaligus membutuhkan banyak RAM, jadi cukup pilih satu.
        Python: Python 3 dengan pip dan venv.
        OpenSSH: akses jarak jauh melalui SSH di port 2222, hanya dengan kunci publik.
        yt-dlp + ffmpeg: mengunduh dan mengonversi video atau audio. ffmpeg juga diperlukan untuk stiker.

        Perbarui hanya mengunduh jika tersedia versi baru. Hapus hanya membuang paketnya, bukan data Anda.
    """,
    "Layanan" to """
        Program server yang berjalan di latar belakang: PHP-FPM, nginx (8080), MariaDB (3306), PostgreSQL (5432), dan SSH (2222). Setiap layanan memiliki tombol Jalankan, Hentikan, Mulai ulang, dan Log. Layanan yang belum terpasang tidak dapat dijalankan.

        Semua port hanya dapat diakses dari HP ini, kecuali Anda mengaktifkan Akses jaringan lokal.
    """,
    "Database" to """
        Membuat, menampilkan, dan menghapus database, serta menjalankan query SQL sederhana untuk MariaDB dan PostgreSQL. Layanan database harus dalam keadaan aktif. Query yang dapat mengubah atau menghapus data akan meminta konfirmasi.

        Adminer: tampilan web untuk melihat tabel, mengubah baris, menjalankan SQL, serta impor dan ekspor. Pasang Node.js + npm terlebih dahulu, lalu ketuk Pasang dan nyalakan di menu Database. Tombol Buka langsung masuk tanpa password dan hanya bisa dipakai dari HP ini.

        Database tidak termasuk dalam Cadangan. Buat salinan manual melalui Terminal, misalnya: mariadb-dump NAMA > /root/NAMA.sql
    """,
    "Program latar" to """
        Menjalankan perintah apa pun secara terus-menerus, misalnya bot buatan sendiri. Anda dapat mengatur folder kerja, perintah, dan variabel lingkungan. Mulai ulang otomatis akan menjalankan kembali program yang berhenti, dengan jeda yang semakin panjang. Mulai saat perangkat menyala akan menjalankan program ketika HP dihidupkan.

        Jam aktif dan Jam jeda membuat program hanya berjalan pada jam tertentu (mengikuti jam HP). Log dapat dilihat langsung maupun diekspor.

        Jangan menaruh token di kolom variabel lingkungan. Untuk bot bawaan, token disimpan di bagian Bot.
    """,
    "Impor script" to """
        Memasang bot atau program Node.js buatan Anda dari berkas ZIP, satu berkas JS, atau folder. Hasilnya disimpan di /root/scripts/NAMA dan otomatis dibuatkan Program latar.

        Memperbarui dengan nama yang sama hanya mengganti kode, sementara sesi dan data tetap dipertahankan. Instalasi bersih akan menghapus semuanya terlebih dahulu.

        Bot yang memerlukan pairing cukup dipilih di halaman Bot WhatsApp sebagai "Bot yang dipakai", lalu pairing dilakukan dari halaman itu tanpa terminal. Jika sudah pernah dipasangkan lewat tombol Jalankan di terminal, sesinya terdeteksi otomatis dan tinggal diaktifkan. Impor hanya script yang Anda percayai, karena script memiliki akses penuh ke isi sistem Linux.
    """,
    "Proyek web" to """
        Membuat situs tambahan di /var/www/NAMA dengan port tersendiri (1024–65535). Setiap situs dapat diaktifkan atau dinonaktifkan secara terpisah, serta dihapus beserta konfigurasinya.
    """,
    "Cadangan" to """
        Menyimpan /root, /var/www, daftar program latar, dan jadwal ke dalam satu berkas. Maksimal 7 cadangan terbaru akan disimpan. Lihat isi menampilkan isi cadangan sebelum Anda memulihkannya.

        Pulihkan akan menghentikan semua program terlebih dahulu dan menimpa data saat ini. Komponen bot (node_modules) dan database tidak termasuk, jadi setelah pemulihan ketuk Coba pasang ulang pada bot.

        Cadangan berisi sesi bot dan data pribadi. Jangan dibagikan kepada siapa pun.
    """,
    "Tautan publik" to """
        Membuka website Anda dari internet melalui Cloudflare Tunnel (cloudflared). Pasang cloudflared, aktifkan Website, lalu publikasikan port-nya. Alamat sementara berakhiran trycloudflare.com akan muncul; ketuk Salin atau Bagikan.

        Siapa pun yang memiliki alamat tersebut dapat membuka situs Anda, jadi hentikan tunnel jika tidak digunakan. Hanya port website yang dapat dipublikasikan, bukan terminal, berkas, atau database.
    """,
    "Pengaturan" to """
        Bahasa: pilih Bahasa Indonesia atau English. Perubahan langsung diterapkan.
        Mulai otomatis saat perangkat menyala: menjalankan kembali program yang ditandai ketika HP dihidupkan.
        Akses jaringan lokal: membuka website, database, dan SSH untuk perangkat di Wi-Fi yang sama. Nonaktif secara bawaan.
        Mode root: hanya untuk pengguna yang memahami risikonya. Mode biasa tidak memerlukan root.
    """,
    "Agar server tetap berjalan" to """
        Android sering menghentikan aplikasi yang berjalan di latar belakang. Agar server tetap stabil: nonaktifkan optimasi baterai untuk HostBox di Setelan Android, izinkan notifikasi (HostBox berjalan sebagai layanan dengan notifikasi), kunci aplikasi di daftar aplikasi terbaru jika HP Anda memiliki fitur tersebut, dan sebaiknya hubungkan HP ke pengisi daya. Beberapa merek (Xiaomi, Oppo, Vivo, Huawei) memiliki pengaturan Autostart tambahan.
    """,
    "Keamanan dan privasi" to """
        Tidak ada telemetri; HostBox tidak mengirim data Anda ke server mana pun. Token disimpan terenkripsi di Android Keystore, dan log dibersihkan dari token, nomor telepon, serta kode pairing. Unduhan hanya melalui HTTPS dengan pemeriksaan checksum.

        Hal yang perlu Anda jaga: berkas cadangan dan folder sesi bot, script dari pihak lain, serta tautan publik.
    """,
    "Pemecahan masalah" to """
        Bot tidak membalas: periksa status di Beranda dan buka Lainnya > Catatan teknis. Pastikan internet aktif dan penggunaan baterai tidak dibatasi.
        Tombol Hentikan tidak berpengaruh: tunggu beberapa detik. Jika masih berjalan, tutup HostBox melalui Paksa berhenti di Setelan Android, lalu buka kembali.
        Pairing WhatsApp gagal: ketuk Minta kode baru. Jika masih gagal, pilih Putuskan sambungan WhatsApp di bagian Mengalami kendala?, lalu ulangi.
        Pemasangan paket gagal: periksa koneksi internet dan ruang kosong, lalu coba lagi. Log apt tersedia di layar Paket aplikasi.
        Layanan berhenti tiba-tiba: buka Layanan, lalu periksa Log layanan tersebut.
        Bot tidak berjalan setelah pemulihan: ketuk Coba pasang ulang di tab Bot.
    """,
    "Batasan" to """
        Port di bawah 1024 tidak dapat digunakan. Tidak tersedia systemd, Docker, maupun modul kernel. Kinerja bergantung pada spesifikasi HP, dan proot lebih lambat dibandingkan Linux asli. Seluruh data tersimpan di dalam aplikasi, sehingga menghapus HostBox juga akan menghapus semua isi sistem Linux.
    """,
)

private val topicsEn: List<Pair<String, String>> = listOf(
    "Quick start" to """
        HostBox turns an Android phone into a small server that keeps WhatsApp bots, Telegram bots, and websites running around the clock. It includes a Linux system (Debian) that runs without root.

        1. Open the Bot or Website tab and tap Set up now. Linux and everything it needs are installed automatically in 5–15 minutes.
        2. Follow the on-screen steps (phone number, token, or pairing code).
        3. Flip the Turn on switch.
        4. Keep the phone connected to the internet and turn off battery optimization for HostBox.
    """,
    "Home tab" to """
        An overview of your server. The status card shows whether anything is running; its switch stops every service at once. Below it you'll find RAM, storage, battery, and temperature, followed by the bot and website cards and the latest log lines.

        A phone server works best while it is plugged in and not running hot.
    """,
    "WhatsApp bot" to """
        A built-in bot with a menu, ping, notes, reminders, welcome messages for new members, anti-link, and kick (group admins only). There is no bulk messaging.

        You can also use an imported bot script: pick its name under "Bot to use" on this page. Steps: (1) Set up the bot. (2) Enter the number the bot will use, tap Get code, then in WhatsApp on that number open Settings > Linked devices > Link a device > Link with phone number instead, and enter the code. (3) Turn the bot on, then send !menu from another number.

        A script you already paired from the terminal is detected as connected, so you only need to flip the Turn on switch.

        Change the bot's menu image in More > Bot tools. HostBox finds the image location the script reads, and restarts a running bot automatically after the image changes.

        Important: this bot uses an unofficial library. That breaks WhatsApp's terms and the number may be banned. Use a spare number, not your main one.
    """,
    "Telegram bot" to """
        A bot with a menu, notes, reminders, a simple catalog, and status. It uses Telegram's official API.

        You can also use an imported bot script: pick its name under "Bot to use" on this page. The saved token is passed to the script as the BOT_TOKEN variable.

        Steps: open @BotFather in Telegram, send /newbot, copy the token, paste it into HostBox, and tap Save token. The token is stored encrypted on the phone and never written to logs. Turn the bot on, then send /menu to your bot.
    """,
    "Website" to """
        Hosts a site from your phone with nginx and PHP. The default page is at http://localhost:8080 (it only opens on this phone). Site content lives in /var/www and can be edited from More > Files.

        For several sites on different ports, use More > Web projects. To open them from other devices on the same Wi-Fi, turn on Local network access in Settings. For access from the internet, use Public link.
    """,
    "Files" to """
        A file manager for the Linux system. Tap a folder to open it and tap a file to edit it. The + button creates files and folders and imports files or folders from your phone. Long-press to select several items, then copy, move, or delete them. The three-dot menu on each row lets you rename an item or save it to your phone. When a name already exists, you can replace, skip, or keep both.

        Only the Linux system is shown, not your phone's whole storage.
    """,
    "Terminal" to """
        A Linux command line for anything that doesn't have a button. The keys under the screen are Ctrl, Esc, Tab, the arrows, and Paste. Press Ctrl then C to stop the running command.

        Be careful with commands that delete data: there is no undo.
    """,
    "Packages" to """
        Extra software you can install. Install only what you need, since every package uses storage and RAM.

        Node.js + npm: runs bots and JavaScript programs. Includes git.
        nginx + PHP: the nginx web server, PHP-FPM, PHP CLI, and the MySQL and PostgreSQL extensions. Required by Website.
        MariaDB: a MySQL-compatible database. Port 3306.
        PostgreSQL: another popular database. Port 5432. Running two databases at once uses a lot of RAM, so one is usually enough.
        Python: Python 3 with pip and venv.
        OpenSSH: remote access over SSH on port 2222, public keys only.
        yt-dlp + ffmpeg: downloads and converts video or audio. ffmpeg is also needed for stickers.

        Update only downloads when a new version is available. Remove deletes the package, not your data.
    """,
    "Services" to """
        Server programs that run in the background: PHP-FPM, nginx (8080), MariaDB (3306), PostgreSQL (5432), and SSH (2222). Each service has Start, Stop, Restart, and Log. A service that isn't installed can't be started.

        Every port is reachable from this phone only, unless you turn on Local network access.
    """,
    "Database" to """
        Create, list, and delete databases, and run simple SQL queries on MariaDB and PostgreSQL. The database service must be running. Queries that can change or delete data ask for confirmation first.

        Adminer: a web view to browse tables, edit rows, run SQL, and import or export. Install Node.js + npm first, then tap Install and start in the Database menu. Open signs you in without a password and works from this phone only.

        Databases are not included in Backup. Make a manual copy from the Terminal, for example: mariadb-dump NAME > /root/NAME.sql
    """,
    "Background programs" to """
        Keeps any command running, such as your own bot. You set the working folder, command, and environment variables. Auto restart brings a crashed program back, waiting a little longer each time. Start at boot launches it when the phone turns on.

        Wake and sleep times limit a program to certain hours (based on the phone's clock). Logs can be viewed live and exported.

        Don't put tokens in the environment field. For the built-in bots, tokens are stored in the Bot section.
    """,
    "Import scripts" to """
        Installs your own Node.js bot or program from a ZIP, a single JS file, or a folder. It is saved to /root/scripts/NAME and gets its own background program.

        Updating under the same name replaces only the code; sessions and data are kept. Clean install deletes everything first.

        Bots that need pairing just need to be picked as "Bot to use" on the WhatsApp bot page; pairing happens there without a terminal. If you already paired it with Run in terminal, the session is detected automatically and you only need to turn it on. Only import scripts you trust: a script has full access to the Linux system.
    """,
    "Web projects" to """
        Creates extra sites in /var/www/NAME, each on its own port (1024–65535). Each site can be turned on or off separately, and deleted together with its configuration.
    """,
    "Backup" to """
        Saves /root, /var/www, your background programs, and schedules into one file. The 7 most recent backups are kept. View contents shows what's inside before you restore.

        Restore stops every program first and overwrites the current data. Bot components (node_modules) and databases are not included, so after restoring tap Try installing again on the bot.

        Backups contain bot sessions and personal data. Don't share them with anyone.
    """,
    "Public link" to """
        Opens your website from the internet through Cloudflare Tunnel (cloudflared). Install cloudflared, turn on Website, then publish its port. A temporary address ending in trycloudflare.com appears; tap Copy or Share.

        Anyone with that address can open your site, so stop the tunnel when you don't need it. Only website ports can be published, never the terminal, files, or databases.
    """,
    "Settings" to """
        Language: choose Bahasa Indonesia or English. The change applies immediately.
        Start automatically at boot: restarts the programs you marked when the phone turns on.
        Local network access: opens websites, databases, and SSH to devices on the same Wi-Fi. Off by default.
        Root mode: only for people who understand the risks. Normal mode doesn't need root.
    """,
    "Keeping the server alive" to """
        Android often stops apps running in the background. To keep the server stable: turn off battery optimization for HostBox in Android Settings, allow notifications (HostBox runs as a service with a notification), lock the app in Recent apps if your phone supports it, and keep the phone plugged in. Some brands (Xiaomi, Oppo, Vivo, Huawei) have an extra Autostart setting.
    """,
    "Security and privacy" to """
        There is no telemetry; HostBox never sends your data to any server. Tokens are encrypted with the Android Keystore, and logs are scrubbed of tokens, phone numbers, and pairing codes. Downloads use HTTPS only, with checksum verification.

        What you need to protect: backup files and bot session folders, scripts from other people, and public links.
    """,
    "Troubleshooting" to """
        The bot doesn't reply: check its status on Home and open More > Technical logs. Make sure the internet is on and battery use isn't restricted.
        Stop has no effect: wait a few seconds. If it's still running, close HostBox with Force stop in Android Settings, then open it again.
        WhatsApp pairing fails: tap Get a new code. If it still fails, choose Disconnect WhatsApp under Having trouble?, then try again.
        A package fails to install: check your internet connection and free space, then try again. The apt log is on the Packages screen.
        A service stops unexpectedly: open Services and check that service's log.
        The bot won't run after a restore: tap Try installing again on the Bot tab.
    """,
    "Limitations" to """
        Ports below 1024 can't be used. There is no systemd, Docker, or kernel modules. Performance depends on the phone, and proot is slower than native Linux. All data lives inside the app, so uninstalling HostBox deletes the whole Linux system.
    """,
)

@Composable
private fun Topic(title: String, body: String, startOpen: Boolean) {
    var open by remember(title) { mutableStateOf(startOpen) }
    Panel {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Black, fontSize = 16.sp)
            Text(if (open) "−" else "+", fontWeight = FontWeight.Black, fontSize = 22.sp)
        }
        if (open) Text(body.trimIndent().trim())
    }
}

@Composable
fun GuideScreen() = Page {
    Heading(tr("Panduan", "Guide"), tr("Ketuk grup lalu judul untuk membuka penjelasannya.", "Tap a group, then a title, to read more."))
    val topics = if (Lang.english) topicsEn else topicsId
    val groups = listOf(
        tr("Dasar", "Basics") to listOf(0, 1, 4, 5, 6),
        tr("Bot & otomasi", "Bots & automation") to listOf(2, 3, 10, 11),
        tr("Server & data", "Server & data") to listOf(7, 8, 9, 12, 13, 14, 15),
        tr("Perawatan & keamanan", "Maintenance & security") to listOf(16, 17, 18, 19),
    )
    groups.forEachIndexed { index, (title, members) ->
        Fold(title, tr("${members.size} topik", "${members.size} topics"), startOpen = index == 0) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                members.forEach { i -> topics.getOrNull(i)?.let { (name, body) -> Topic(name, body, startOpen = false) } }
            }
        }
    }
}

private fun credits(): List<Pair<String, String>> = listOf(
    "proot (fork Termux), libtalloc, libandroid-shmem" to tr(
        "GPL-2.0-or-later, LGPL-3.0-or-later, BSD-3-Clause. Menjalankan Linux tanpa root.",
        "GPL-2.0-or-later, LGPL-3.0-or-later, BSD-3-Clause. Runs Linux without root."),
    "Debian GNU/Linux" to tr("Sistem Linux di dalam HostBox. Setiap paket memiliki lisensinya sendiri.", "The Linux system inside HostBox. Each package has its own license."),
    "Termux terminal-view & terminal-emulator" to tr("Apache-2.0. Tampilan terminal.", "Apache-2.0. The terminal screen."),
    "Baileys & pino" to tr("MIT. Digunakan oleh bot WhatsApp bawaan.", "MIT. Used by the built-in WhatsApp bot."),
    "libsignal-node" to tr("GPL-3.0. Enkripsi WhatsApp.", "GPL-3.0. WhatsApp encryption."),
    "mysql2, pg, long" to tr("MIT dan Apache-2.0. Digunakan oleh Adminer bawaan.", "MIT and Apache-2.0. Used by the built-in Adminer."),
    "cloudflared" to tr("Apache-2.0. Tautan publik.", "Apache-2.0. Public links."),
    "nginx, PHP, MariaDB, PostgreSQL, OpenSSH, Node.js, Python, ffmpeg, yt-dlp" to
        tr("Paket Debian yang dipasang atas permintaan Anda, masing-masing dengan lisensinya sendiri.", "Debian packages installed at your request, each under its own license."),
    "AndroidX, Jetpack Compose, Room, DataStore, WorkManager" to "Apache-2.0.",
    "Kotlin, kotlinx.coroutines, Koin, OkHttp, Okio" to "Apache-2.0.",
)

@Composable
fun AboutScreen() = Page {
    val uri = LocalUriHandler.current
    Heading("HostBox", tr("Versi ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"), id.pondok.server.R.drawable.img_mascot)
    Panel {
        Text(tr("Proyek open source", "Open-source project"), fontWeight = FontWeight.Black, fontSize = 16.sp)
        Text(tr(
            "Dikembangkan oleh turnipmegamind. Bebas dipelajari, digunakan, dan dikembangkan sesuai lisensi yang tercantum dalam berkas LICENSE di repositori.",
            "Developed by turnipmegamind. Free to study, use, and build on under the license in the repository's LICENSE file."
        ))
        BigButton(tr("GitHub turnipmegamind", "turnipmegamind on GitHub")) { uri.openUri("https://github.com/turnipmegamind-afk") }
    }
    Panel {
        Text(tr("Privasi", "Privacy"), fontWeight = FontWeight.Black, fontSize = 16.sp)
        Text(tr("Tanpa telemetri, tanpa iklan, dan tanpa akun. Data Anda hanya tersimpan di HP ini.",
            "No telemetry, no ads, and no account. Your data stays on this phone."))
    }
    val thirdParty = credits()
    Fold(tr("Kredit perangkat lunak pihak ketiga", "Third-party software credits"), tr("${thirdParty.size} komponen", "${thirdParty.size} components"), startOpen = false) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            thirdParty.forEach { (name, detail) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, fontWeight = FontWeight.Bold)
                    Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Text(tr(
        "Terima kasih kepada seluruh pengembang perangkat lunak di atas. HostBox tidak berafiliasi dengan WhatsApp, Telegram, Cloudflare, maupun Debian.",
        "Thanks to everyone behind the software above. HostBox is not affiliated with WhatsApp, Telegram, Cloudflare, or Debian."
    ), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Fold(tr("Riwayat versi", "Version history"), startOpen = false) {
        Text(tr(
            "0.7.7: token Telegram terikat ke bot pemiliknya, worker dan layanan pulih setelah pembaruan, modul bot memakai versi kompatibel, bot tetap mencoba saat offline, cadangan dan npm lebih aman, Adminer mempertahankan BLOB dan menolak URL rusak, serta sesi WhatsApp dibersihkan tanpa mengikuti symlink.\n" +
                "0.7.6: library node_modules bersarang di script tidak lagi hilang saat impor atau cadangan, dan memilih bot lain di halaman Bot tidak mematikan bot yang sedang berjalan.\n" +
                "0.7.5: tombol Jadikan utama dihapus dari halaman Program latar.\n" +
                "0.7.4: gambar menu bot script dideteksi otomatis dan bot aktif dimulai ulang setelah diganti, halaman panjang dapat dilipat, diagnosis bot dan daftar log diperbarui, serta impor/ekspor berkas lebih aman.\n" +
                "0.7.3: Adminer tersedia dalam bahasa Inggris, pilihan script utama dihapus, riwayat versi dan kredit diperbarui, dan gambar menu WhatsApp bisa dipakai untuk bot script.\n" +
                "0.7.2: status program dan layanan lebih andal, bot tidak berjalan ganda, kode pairing disamarkan, akses Keystore dipindah ke latar belakang, jadwal tidur hemat baterai, dan perbaikan tunnel serta bot JS.\n" +
                "0.7.1: pilihan bot bawaan atau script di halaman Bot, pairing script tanpa terminal, dan deteksi sesi otomatis.\n" +
                "0.7.0: program utama tampil di Beranda dengan sakelar cepat aktif/nonaktif.\n" +
                "0.6.9: tombol Hentikan pada script ikut mematikan sesi terminal pairing.\n" +
                "0.6.8: warna terminal mengikuti tema, paket id.hostbox, dan versi proot serta dependensi bot dikunci.\n" +
                "0.6.7: query contoh Adminer tidak tertinggal saat pindah database.\n" +
                "0.6.6: Adminer menyatu dengan aplikasi dan tombol Buka langsung masuk tanpa password.\n" +
                "0.6.5: Adminer untuk MariaDB dan PostgreSQL.\n" +
                "0.6.4: PostgreSQL tidak macet saat pertama dinyalakan dan kode berhenti layanan dicatat.\n" +
                "0.6.3: tema gelap, warna dan ukuran huruf terminal, serta perbaikan ikon dan tombol panah.\n" +
                "0.6.2: perbaikan mode root dan splash screen Android 12+.\n" +
                "0.6.1: pembaruan versi.\n" +
                "0.6.0: ikon aplikasi berbingkai, ilustrasi server aktif, perpindahan tab lebih cepat, pilihan bahasa Inggris, dan penyempurnaan seluruh teks.\n" +
                "0.5.0: nama HostBox, tampilan baru, panduan lengkap, dan halaman Tentang.\n" +
                "0.4.2: status cloudflared, salin tautan, dan perbaikan PostgreSQL.\n" +
                "0.4.1: pengelola log.\n" +
                "0.4.0: Hentikan dan Mulai ulang berfungsi, pilih banyak berkas, dan hapus paket.\n" +
                "0.3.0: layar Berkas baru dan impor folder.\n" +
                "0.2.0: tampilan untuk pemula.\n" +
                "0.1.0: rilis awal.",
            "0.7.7: saved Telegram tokens belong only to their bot, workers and services recover after updates, bundled modules use compatible versions, bots keep retrying offline, backups and npm are safer, Adminer preserves BLOBs and rejects malformed URLs, and WhatsApp sessions are deleted without following symlinks.\n" +
                "0.7.6: nested script node_modules are no longer dropped on import or backup, and choosing another bot on the Bot page no longer stops a running bot.\n" +
                "0.7.5: removed the Make featured button from Background programs.\n" +
                "0.7.4: script bots detect their menu image automatically and restart when it changes, long pages fold, bot diagnostics and the log list refresh, and file import/export is safer.\n" +
                "0.7.3: English in Adminer, removed featured scripts, updated version history and credits, and WhatsApp menu images now work for script bots.\n" +
                "0.7.2: more reliable program and service status, no duplicate bots, redacted pairing codes, Keystore access moved off the main thread, battery-friendly sleep schedules, and tunnel and JS bot fixes.\n" +
                "0.7.1: choose the built-in bot or a script on the Bot page, pair scripts without a terminal, and detect existing sessions automatically.\n" +
                "0.7.0: featured background program on Home with a quick on/off switch.\n" +
                "0.6.9: Stop on a script now also ends its pairing terminal session.\n" +
                "0.6.8: terminal colors follow the theme, package id.hostbox, and pinned proot and bot dependency versions.\n" +
                "0.6.7: Adminer sample query no longer lingers when switching databases.\n" +
                "0.6.6: Adminer integrated into the app and Open signs in without a password.\n" +
                "0.6.5: Adminer for MariaDB and PostgreSQL.\n" +
                "0.6.4: PostgreSQL no longer hangs on first start and service exit codes are logged.\n" +
                "0.6.3: dark theme, terminal colors and font size, plus icon and arrow button fixes.\n" +
                "0.6.2: root mode and Android 12+ splash screen fixes.\n" +
                "0.6.1: version update.\n" +
                "0.6.0: framed app icon, awake server artwork, faster tab switching, English language option, and polished wording throughout.\n" +
                "0.5.0: HostBox name, new look, full guide, and About page.\n" +
                "0.4.2: cloudflared status, copy link, and PostgreSQL fixes.\n" +
                "0.4.1: log manager.\n" +
                "0.4.0: working Stop and Restart, multi-select in Files, and package removal.\n" +
                "0.3.0: new Files screen and folder import.\n" +
                "0.2.0: beginner-friendly screens.\n" +
                "0.1.0: first release."
        ))
    }
}
