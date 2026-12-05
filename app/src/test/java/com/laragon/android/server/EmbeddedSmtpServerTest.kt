package com.laragon.android.server

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EmbeddedSmtpServerTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var mailDir: File
    private lateinit var smtpServer: EmbeddedSmtpServer

    @Before
    fun setUp() {
        mailDir = tempFolder.newFolder("mail")
        smtpServer = EmbeddedSmtpServer(mailDir = mailDir, port = 0)
        smtpServer.start()
    }

    @After
    fun tearDown() {
        smtpServer.stop()
    }

    @Test
    fun catchesAndPersistsIncomingEmail() {
        val result = EmbeddedSmtpServer.sendTestEmail(
            host = "127.0.0.1",
            port = smtpServer.actualPort,
            from = "sender@laragon.localhost",
            to = "dev@localhost",
            subject = "Test Subject",
            body = "Line 1\n.Dot prefixed line\nLine 3"
        )

        assertTrue("Expected SMTP send to succeed: ${result.exceptionOrNull()}", result.isSuccess)

        val emails = smtpServer.listCaughtEmails()
        assertEquals(1, emails.size)
        val caught = emails.first()
        assertEquals("sender@laragon.localhost", caught.from)
        assertEquals("dev@localhost", caught.to)
        assertEquals("Test Subject", caught.subject)
        assertTrue(caught.body.contains(".Dot prefixed line"))
        assertTrue(caught.file.exists())
    }
}
