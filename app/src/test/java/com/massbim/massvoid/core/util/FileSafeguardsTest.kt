package com.massbim.massvoid.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class FileSafeguardsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun tryCreateSymbolicLink(link: File, target: File): Boolean {
        return try {
            Files.createSymbolicLink(link.toPath(), target.toPath())
            true
        } catch (_: UnsupportedOperationException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: java.nio.file.FileSystemException) {
            false
        }
    }

    @Test
    fun `ensureDirectoryExists creates nested folders and rejects file path`() {
        val nestedDir = File(tempFolder.root, "a/b/c")
        assertTrue(FileSafeguards.ensureDirectoryExists(nestedDir))
        assertTrue(nestedDir.isDirectory)

        val existingFile = tempFolder.newFile("plain.txt")
        assertFalse(FileSafeguards.ensureDirectoryExists(existingFile))
    }

    @Test
    fun `safeDelete returns true when file exists and false when missing`() {
        val file = tempFolder.newFile("sample.log")
        assertTrue(FileSafeguards.safeDelete(file))
        assertFalse(file.exists())
        assertFalse(FileSafeguards.safeDelete(file))
    }

    @Test
    fun `safeRename moves file and creates missing parent directory`() {
        val source = tempFolder.newFile("cache.tmp")
        source.writeText("massvoid")
        val destination = File(tempFolder.root, "trash/moved_cache.tmp")

        assertTrue(FileSafeguards.safeRename(source, destination))
        assertFalse(source.exists())
        assertTrue(destination.exists())
        assertEquals("massvoid", destination.readText())
        assertFalse(FileSafeguards.safeRename(source, destination))
    }

    @Test
    fun `safeDeleteRecursively deletes entire folder tree`() {
        val dir = tempFolder.newFolder("nested_dir")
        val childDir = File(dir, "sub")
        assertTrue(FileSafeguards.ensureDirectoryExists(childDir))
        File(childDir, "item.bin").writeText("data")

        assertTrue(FileSafeguards.safeDeleteRecursively(dir))
        assertFalse(dir.exists())
        assertFalse(FileSafeguards.safeDeleteRecursively(dir))
    }

    @Test
    fun `safeDeleteRecursively unlinks symbolic link without deleting external target directory`() {
        val externalDir = tempFolder.newFolder("external_vault")
        val externalSecret = File(externalDir, "precious.txt").apply { writeText("keep-me") }

        val dirToDelete = tempFolder.newFolder("to_delete")
        File(dirToDelete, "regular.tmp").writeText("junk")
        val symlinkToExternal = File(dirToDelete, "escape_link")
        assumeTrue(
            "OS/filesystem does not permit symlink creation in test environment",
            tryCreateSymbolicLink(symlinkToExternal, externalDir),
        )
        assertTrue(FileSafeguards.isSymbolicLink(symlinkToExternal))

        // Broken/dangling symlink inside dirToDelete must also be unlinked cleanly
        val danglingSymlink = File(dirToDelete, "dangling_link")
        assumeTrue(
            tryCreateSymbolicLink(danglingSymlink, File(tempFolder.root, "missing_target")),
        )

        assertTrue(FileSafeguards.safeDeleteRecursively(dirToDelete))
        assertFalse(dirToDelete.exists())
        assertFalse(FileSafeguards.isSymbolicLink(symlinkToExternal))
        assertTrue(externalDir.exists())
        assertTrue(externalSecret.exists())
        assertEquals("keep-me", externalSecret.readText())
    }

    @Test
    fun `moveDirectoryCrossPartition and safeMoveFileOrDirectory reject symlinks without copying external targets`() {
        val externalDir = tempFolder.newFolder("outside_dir")
        val externalFile = File(externalDir, "secret.bin").apply { writeText("outside-data") }

        val sourceDir = tempFolder.newFolder("source_dir")
        val normalFile = File(sourceDir, "normal.txt").apply { writeText("inside-data") }
        val symlinkChild = File(sourceDir, "linked_outside")
        assumeTrue(
            "OS/filesystem does not permit symlink creation in test environment",
            tryCreateSymbolicLink(symlinkChild, externalDir),
        )

        val destDir = File(tempFolder.root, "dest_dir")
        assertFalse(FileSafeguards.moveDirectoryCrossPartition(sourceDir, destDir))
        assertFalse(destDir.exists())
        assertTrue(normalFile.exists())
        assertTrue(FileSafeguards.isSymbolicLink(symlinkChild))
        assertTrue(externalFile.exists())

        // Direct symlink source must also be rejected by safeMoveFileOrDirectory
        val directSymlink = File(tempFolder.root, "direct_link")
        assumeTrue(tryCreateSymbolicLink(directSymlink, externalFile))
        assertFalse(FileSafeguards.safeMoveFileOrDirectory(directSymlink, File(tempFolder.root, "moved_link")))
        assertTrue(externalFile.exists())
    }
}
