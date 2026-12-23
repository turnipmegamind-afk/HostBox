package id.pondok.core

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MenuImagesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun prefersExistingDataImage() {
        val root = tmp.newFolder()
        File(root, "assets").mkdirs()
        File(root, "assets/menu.png").writeText("x")
        File(root, "data").mkdirs()
        File(root, "data/menu.jpg").writeText("x")
        assertEquals("/root/scripts/bot/data/menu.jpg", MenuImages.target(root, "/root/scripts/bot"))
    }

    @Test fun readsPathJoinAndLiteralReferences() {
        val a = tmp.newFolder()
        File(a, "index.js").writeText("const f = path.join(__dirname, 'media', 'menu.jpg')")
        assertEquals("/root/scripts/a/media/menu.jpg", MenuImages.target(a, "/root/scripts/a"))

        val b = tmp.newFolder()
        File(b, "index.js").writeText("const f = './assets/menu.png'")
        assertEquals("/root/scripts/b/assets/menu.png", MenuImages.target(b, "/root/scripts/b"))
    }

    @Test fun ignoresBundledModulesAndUnsafePaths() {
        val root = tmp.newFolder()
        File(root, "node_modules/x").mkdirs()
        File(root, "node_modules/x/menu.jpg").writeText("x")
        File(root, "index.js").writeText("const u = 'https://example.com/menu.jpg'; const t = '../menu.jpg'")
        assertEquals("/root/scripts/x/data/menu.jpg", MenuImages.target(root, "/root/scripts/x"))
    }

    @Test fun builtInPathAndMissingRoot() {
        assertEquals(MenuImages.DEFAULT, MenuImages.target(null, "/root/bots/whatsapp"))
        assertEquals("/root/scripts/x/data/menu.jpg", MenuImages.target(null, "/root/scripts/x"))
    }
}
