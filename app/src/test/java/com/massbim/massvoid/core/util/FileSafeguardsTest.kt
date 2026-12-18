package com.massbim.massvoid.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileSafeguardsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
}
