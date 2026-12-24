package id.pondok.core

/** Keeps the last working npm modules intact until a fresh install succeeds. */
object NpmInstallScript {
    fun script(cacheDir: String = "/tmp/npm-cache"): String {
        val cache = Shell.quote(cacheDir)
        return """
            rm -rf node_modules.trash package-lock.json.trash
            keep_or_backup() {
              if [ -e "${'$'}1.bak" ] || [ -L "${'$'}1.bak" ]; then
                rm -rf "${'$'}1" || return ${'$'}?
              elif [ -e "${'$'}1" ] || [ -L "${'$'}1" ]; then
                mv "${'$'}1" "${'$'}1.bak" || return ${'$'}?
              fi
            }
            keep_or_backup node_modules || exit ${'$'}?
            keep_or_backup package-lock.json || exit ${'$'}?
            code=1
            for i in 1 2 3; do
              rm -rf node_modules package-lock.json $cache
              npm install --omit=dev --no-audit --no-fund --maxsockets=1 --cache $cache
              code=${'$'}?
              if [ "${'$'}code" -eq 0 ]; then
                if [ -e node_modules.bak ] || [ -L node_modules.bak ]; then mv node_modules.bak node_modules.trash || exit ${'$'}?; fi
                if [ -e package-lock.json.bak ] || [ -L package-lock.json.bak ]; then mv package-lock.json.bak package-lock.json.trash || exit ${'$'}?; fi
                rm -rf node_modules.trash package-lock.json.trash
                exit 0
              fi
              if [ "${'$'}i" -lt 3 ]; then sleep 5; fi
            done
            rm -rf node_modules package-lock.json $cache
            if [ -e node_modules.bak ] || [ -L node_modules.bak ]; then mv node_modules.bak node_modules || exit ${'$'}?; fi
            if [ -e package-lock.json.bak ] || [ -L package-lock.json.bak ]; then mv package-lock.json.bak package-lock.json || exit ${'$'}?; fi
            exit "${'$'}code"
        """.trimIndent()
    }
}
