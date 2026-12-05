package com.laragon.android.core

import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QuickAppScaffolderTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun createsAllTemplatesSuccessfully() {
        val www = tempFolder.newFolder("www")

        AppTemplate.entries.forEachIndexed { idx, tpl ->
            val name = "project_$idx"
            val result = QuickAppScaffolder.createProject(www, name, tpl)
            assertTrue("Template $tpl failed: ${result.exceptionOrNull()}", result.isSuccess)
            val dir = result.getOrThrow()
            assertTrue(File(dir, "index.html").exists())
        }
    }

    @Test
    fun rejectsInvalidAndDuplicateNames() {
        val www = tempFolder.newFolder("www")

        assertTrue(QuickAppScaffolder.createProject(www, "bad name", AppTemplate.BLANK).isFailure)
        assertTrue(QuickAppScaffolder.createProject(www, "../escape", AppTemplate.BLANK).isFailure)
        assertTrue(QuickAppScaffolder.createProject(www, "valid-app", AppTemplate.BLANK).isSuccess)
        assertTrue(QuickAppScaffolder.createProject(www, "valid-app", AppTemplate.BLANK).isFailure)
    }
}
