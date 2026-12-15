package com.quranhub.app.data

import com.quranhub.app.data.packs.AppVersion
import com.quranhub.app.data.packs.PackException
import com.quranhub.app.data.packs.PackInfo
import com.quranhub.app.data.packs.PackManifest
import com.quranhub.app.data.packs.PackStorage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PackStorageTest {
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("packs").toFile() }
    @After fun tearDown() { root.deleteRecursively() }

    private fun fixture(name: String) = File(javaClass.classLoader!!.getResource("$name.zip")!!.toURI())

    private fun info(sha: String = "a0e504cb45ac3040e44a1afb854ffd71e24606f82a1a8ed4c2b374ece754e106",
                     version: Int = 1, files: List<String> = listOf("p5.ttf", "p6.ttf")) =
        PackInfo("hafs-fonts-01", version, "hafs", "fonts", "Hafs juz 1", "حفص - الجزء ١", 5..6,
            "packs/hafs-fonts-01-v1.zip", sha, 229, 2003, files, "0.1.0")

    @Test
    fun installVerifiesChecksumAndRecordsVersion() {
        val storage = PackStorage(root)
        assertThrows(PackException::class.java) { storage.install(fixture("test-pack"), info(sha = "0".repeat(64))) }
        assertTrue(storage.installed.isEmpty())

        storage.install(fixture("test-pack"), info())
        assertEquals(1, storage.installed["hafs-fonts-01"]?.version)
        assertEquals(2003L, storage.usedBytes)
        assertEquals("six", storage.file("p6.ttf", "fonts", 6)!!.readText())
        assertEquals("font five ".repeat(200), storage.file("p5.ttf", "fonts", 5)!!.readText())
        assertNull(storage.file("p5.ttf", "fonts", 7))
        assertNull(storage.file("p5.ttf", "layout"))

        storage.install(fixture("test-pack"), info(version = 2))
        assertEquals(2, PackStorage(root).installed["hafs-fonts-01"]?.version)

        val before = storage.revision
        storage.remove("hafs-fonts-01")
        assertTrue(storage.revision > before)
        assertTrue(PackStorage(root).installed.isEmpty())
        assertFalse(storage.directory("hafs-fonts-01").exists())
    }

    @Test
    fun rejectsPathTraversalAndUnexpectedFiles() {
        val storage = PackStorage(root)
        val evil = fixture("evil-pack")
        assertThrows(PackException::class.java) {
            storage.install(evil, info(sha = PackStorage.sha256(evil), files = listOf("../escape.txt")))
        }
        assertFalse(File(root.parentFile, "escape.txt").exists())
        assertThrows(PackException::class.java) { storage.install(fixture("test-pack"), info(files = listOf("p5.ttf"))) }
    }

    @Test
    fun manifestParsingAndVersionFilter() {
        val json = """
            {"schemaVersion": 1, "minAppVersion": "0.1.0", "packs": [
              {"id": "core", "version": 1, "riwayah": null, "kind": "core", "title": "Core", "titleAr": "الأساسيات",
               "pages": null, "url": "packs/core-v1.zip", "sha256": "x", "size": 1, "installedSize": 1,
               "files": ["sura_names.ttf"], "minAppVersion": "0.1.0"},
              {"id": "future", "version": 1, "riwayah": "hafs", "kind": "fonts", "title": "F", "titleAr": "F",
               "pages": [1, 21], "url": "packs/future-v1.zip", "sha256": "x", "size": 1, "installedSize": 1,
               "files": [], "minAppVersion": "9.0.0"}]}
        """.trimIndent()
        val manifest = PackManifest.parse(json)
        assertEquals(listOf("core"), manifest.usable("0.1.0").map { it.id })
        assertEquals(1..21, manifest.packs[1].pages)
        assertNull(manifest.packs[0].riwayah)
        assertThrows(IllegalArgumentException::class.java) { PackManifest.parse("""{"schemaVersion": 2, "packs": []}""") }
        assertTrue(AppVersion.compare("0.10.0", "0.9.1") > 0)
        assertEquals(0, AppVersion.compare("1.0", "1.0.0"))
        assertTrue(AppVersion.compare("0.1.0", "0.2") < 0)
    }

    @Test
    fun realManifestFromThePackBuilder() {
        val file = File("../../quran-hub-server/public/manifest.json")
        if (!file.exists()) return // run quran-hub-data/scripts/build_packs.py to enable
        val manifest = PackManifest.parse(file.readText())
        val fonts = manifest.packs.filter { it.kind == "fonts" && it.riwayah == "hafs" }
        // KFGQPC Hafs: QCF4_Hafs_02_W..47_W; pages 1-15 use QCF4_Hafs_01_W, which ships in hafs-layout.
        assertEquals(46, fonts.size)
        assertEquals((16..604).toList(), fonts.flatMap { it.pages!!.toList() })
        assertNotNull(manifest.packs.firstOrNull { it.id == "warsh-layout" })
        // Warsh pages 1-14 use QCF4_Warsh_01_W, which ships in warsh-layout.
        val warshFonts = manifest.packs.filter { it.kind == "fonts" && it.riwayah == "warsh" }
        assertEquals((15..604).toList(), warshFonts.flatMap { it.pages!!.toList() })
    }
}
