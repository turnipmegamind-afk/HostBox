package id.pondok.core

/** A host process to launch: argv plus the complete environment. */
data class HostCommand(val argv: List<String>, val env: Map<String, String>)

private val guestEnv = mapOf(
    "HOME" to "/root",
    "PATH" to "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
    "TERM" to "xterm-256color",
    "LANG" to "C.UTF-8",
    "TMPDIR" to "/tmp",
    // io_uring requests bypass proot's path translation.
    "UV_USE_IO_URING" to "0",
)

private fun envArgs(extra: Map<String, String>): List<String> {
    extra.keys.forEach { require(Validate.isEnvKey(it)) { "Bad env key: $it" } }
    return (guestEnv + extra).map { "${it.key}=${it.value}" }
}

data class ProotPaths(val proot: String, val loader: String, val libraryDir: String, val rootfs: String, val tmp: String)

object ProotCommand {
    /**
     * [uidGid] fakes a non-root identity (PostgreSQL refuses uid 0). Secrets in [env] are passed
     * through the process environment only, never in argv.
     */
    fun build(paths: ProotPaths, script: List<String>, cwd: String = "/root", env: Map<String, String> = emptyMap(), uidGid: String? = null): HostCommand {
        env.keys.forEach { require(Validate.isEnvKey(it)) { "Bad env key: $it" } }
        val argv = mutableListOf(paths.proot, "--kill-on-exit", "--sysvipc", "-r", paths.rootfs, "-w", cwd)
        // dpkg needs hard links emulated; callers may switch that off with PONDOK_L2S=0.
        if (env["PONDOK_L2S"] != "0") argv.add(2, "--link2symlink")
        if (uidGid == null) argv.add("-0") else argv.addAll(listOf("-i", uidGid))
        for (bind in listOf("/dev", "/proc", "/sys", "${paths.tmp}:/dev/shm", "/dev/urandom:/dev/random")) {
            argv.addAll(listOf("-b", bind))
        }
        argv.addAll(script)
        val host = guestEnv + env + mapOf(
            "PROOT_LOADER" to paths.loader,
            "PROOT_TMP_DIR" to paths.tmp,
            // proot --sysvipc otherwise hands shared memory to libandroid-shmem, whose shmget() deadlocks when a
            // removed key is created again. initdb does exactly that (it starts postgres --check several times),
            // so PostgreSQL hung at "selecting default max_connections". This makes proot use its own shm table.
            "PROOT_DONT_SHARE_LIBANDROID_SHMEM" to "1",
            "LD_LIBRARY_PATH" to paths.libraryDir,
        )
        return HostCommand(argv, host)
    }
}

object ChrootCommand {
    private val mounts = listOf("/dev" to "dev", "/dev/pts" to "dev/pts", "/proc" to "proc", "/sys" to "sys")

    fun mountScript(rootfs: String): String = mounts.joinToString("\n") { (source, dir) ->
        val target = Shell.quote("$rootfs/$dir")
        "mkdir -p $target; grep -q \" $rootfs/$dir \" /proc/mounts || mount -o bind $source $target"
    }

    fun unmountScript(rootfs: String): String = mounts.asReversed().joinToString("\n") { (_, dir) ->
        "umount -l ${Shell.quote("$rootfs/$dir")} 2>/dev/null"
    }

    /** Environment values go to su through stdin, so they stay out of the process list. */
    fun script(rootfs: String, script: List<String>, cwd: String, env: Map<String, String>): String {
        val exports = envArgs(env).joinToString("\n") { "export " + it.substringBefore('=') + "=" + Shell.quote(it.substringAfter('=')) }
        val inner = "cd " + Shell.quote(cwd) + " && exec " + script.joinToString(" ") { Shell.quote(it) }
        return mountScript(rootfs) + "\n" + exports + "\nexec chroot " + Shell.quote(rootfs) + " /bin/sh -c " + Shell.quote(inner) + "\n"
    }
}

object Nginx {
    fun site(name: String, port: Int, lan: Boolean): String {
        require(Validate.isName(name)) { CoreText.pick("Nama proyek tidak valid", "Invalid project name") }
        require(Validate.isUserPort(port)) { CoreText.pick("Port harus antara 1024 dan 65535", "Port must be between 1024 and 65535") }
        val listen = if (lan) "$port" else "127.0.0.1:$port"
        return """
            server {
                listen $listen;
                root /var/www/$name;
                index index.php index.html;
                location / { try_files ${'$'}uri ${'$'}uri/ =404; }
                location ~ \.php${'$'} {
                    try_files ${'$'}uri =404;
                    include fastcgi_params;
                    fastcgi_param SCRIPT_FILENAME ${'$'}document_root${'$'}fastcgi_script_name;
                    fastcgi_pass unix:/run/php/pondok.sock;
                }
                location ~ /\. { deny all; }
            }
        """.trimIndent() + "\n"
    }
}

enum class ServiceKind(val label: String, val port: Int, val binary: String) {
    PHP_FPM("PHP-FPM", 0, "/usr/sbin/php-fpm*"),
    NGINX("nginx", 8080, "/usr/sbin/nginx"),
    MARIADB("MariaDB", 3306, "/usr/sbin/mariadbd"),
    POSTGRESQL("PostgreSQL", 5432, "/usr/lib/postgresql/*/bin/postgres"),
    SSHD("SSH", 2222, "/usr/sbin/sshd");

    /** Shell script that prepares configuration and then execs the daemon in the foreground. */
    fun startScript(lan: Boolean): String {
        val bind = if (lan) "0.0.0.0" else "127.0.0.1"
        return when (this) {
            PHP_FPM -> """
                mkdir -p /run/php
                printf '[global]\nerror_log=/proc/self/fd/2\n[www]\nuser=www-data\ngroup=www-data\nlisten=/run/php/pondok.sock\nlisten.mode=0666\npm=ondemand\npm.max_children=4\n' > /etc/pondok-fpm.conf
                exec "${'$'}(ls /usr/sbin/php-fpm* | head -n1)" -F -R -y /etc/pondok-fpm.conf
            """
            NGINX -> """
                mkdir -p /var/www/default /run /var/log/nginx /etc/nginx/pondok
                [ -f /var/www/default/index.php ] || echo '<?php echo "HostBox aktif, PHP ", PHP_VERSION;' > /var/www/default/index.php
                [ -f /etc/nginx/pondok/default.conf ] || cat > /etc/nginx/pondok/default.conf <<'CONF'
                ${Nginx.site("default", 8080, lan).trim().replace("\n", "\n                ")}
                CONF
                sed -i -E 's/listen (127\.0\.0\.1:)?([0-9]+);/listen ${if (lan) "" else "127.0.0.1:"}\2;/' /etc/nginx/pondok/*.conf
                printf 'user root;\nworker_processes 1;\nerror_log stderr;\npid /run/nginx.pid;\nevents {}\nhttp { include /etc/nginx/mime.types; access_log off; include /etc/nginx/pondok/*.conf; }\n' > /etc/nginx/pondok-main.conf
                exec /usr/sbin/nginx -c /etc/nginx/pondok-main.conf -g 'daemon off;'
            """
            MARIADB -> """
                mkdir -p /run/mysqld /var/lib/mysql
                [ -d /var/lib/mysql/mysql ] || mariadb-install-db --user=root --datadir=/var/lib/mysql --auth-root-authentication-method=normal
                umask 077
                # A random root password, so other apps on the phone cannot log in over 127.0.0.1.
                [ -f /root/.my.cnf ] || printf '[client]\nuser=root\npassword=%s\n' "${'$'}(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')" > /root/.my.cnf
                printf "ALTER USER 'root'@'localhost' IDENTIFIED BY '%s';\n" "${'$'}(sed -n 's/^password=//p' /root/.my.cnf)" > /etc/pondok-mariadb.sql
                exec /usr/sbin/mariadbd --user=root --datadir=/var/lib/mysql --bind-address=$bind --port=3306 --socket=/run/mysqld/mysqld.sock --innodb-use-native-aio=0 --init-file=/etc/pondok-mariadb.sql
            """
            POSTGRESQL -> """
                bin=${'$'}(ls -d /usr/lib/postgresql/*/bin | tail -n1)
                data=/var/lib/postgresql/pondok
                # An interrupted earlier init leaves a half-made folder; pg_control is written last.
                if [ ! -f ${'$'}data/global/pg_control ]; then
                    rm -rf ${'$'}data
                    "${'$'}bin/initdb" -D ${'$'}data --auth-local=trust --auth-host=scram-sha-256 --set shared_memory_type=mmap --set dynamic_shared_memory_type=mmap
                    code=${'$'}?
                    echo "[pondok] initdb selesai dengan kode ${'$'}code"
                    [ ${'$'}code -eq 0 ] || { rm -rf ${'$'}data; exit 1; }
                fi
                exec "${'$'}bin/postgres" -D ${'$'}data -h $bind -p 5432 -k /tmp -c shared_memory_type=mmap -c dynamic_shared_memory_type=mmap
            """
            SSHD -> """
                mkdir -p /run/sshd /root/.ssh && chmod 700 /root/.ssh
                ssh-keygen -A
                exec /usr/sbin/sshd -D -e -p 2222 -o ListenAddress=$bind -o PasswordAuthentication=no -o PermitRootLogin=prohibit-password
            """
        }.trimIndent()
    }
}

enum class Preset(val title: String, val packages: List<String>, val database: Boolean = false) {
    NODE("Node.js + npm", listOf("nodejs", "npm", "git", "ca-certificates")),
    WEB("nginx + PHP", listOf("nginx", "php-fpm", "php-cli", "php-mysql", "php-pgsql")),
    MARIADB("MariaDB", listOf("mariadb-server", "mariadb-client"), true),
    POSTGRESQL("PostgreSQL", listOf("postgresql"), true),
    PYTHON("Python", listOf("python3", "python3-pip", "python3-venv")),
    SSH("OpenSSH", listOf("openssh-server")),
    MEDIA("yt-dlp + ffmpeg", listOf("yt-dlp", "ffmpeg"));

    /** Shared tools other features rely on are never removed. */
    val removable get() = packages - setOf("ca-certificates", "git")

    fun removeScript(): String =
        "export DEBIAN_FRONTEND=noninteractive; apt-get -o APT::Status-Fd=1 remove -y " + removable.joinToString(" ") +
            " && apt-get -o APT::Status-Fd=1 autoremove -y"

    /** Installed size in KB of the preset and its installed dependencies (some are shared). */
    fun sizeScript(): String =
        "apt-cache depends --recurse --installed --no-recommends --no-suggests --no-conflicts --no-breaks --no-replaces --no-enhances " +
            packages.joinToString(" ") + " | grep '^[a-z0-9]' | sort -u | xargs dpkg-query -W -f='\${Installed-Size}\\n' 2>/dev/null | awk '{s+=\$1} END {print s}'"

    fun installScript(): String =
        "export DEBIAN_FRONTEND=noninteractive; apt-get -o APT::Status-Fd=1 update && " +
            "apt-get -o APT::Status-Fd=1 install -y --no-install-recommends " + packages.joinToString(" ")
}
