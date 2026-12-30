package io.github.wzc666.esimkeeper.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FileTransferTest {

    @Test
    fun write_successOnlyAfterActionCompletes() {
        var closed = false
        val outcome = FileTransfer.write(selected = true) {
            closed = true
            true
        }
        assertTrue(closed)
        assertEquals(FileSaveOutcome.Success, outcome)
    }

    @Test
    fun write_cancelled_doesNotInvokeAction() {
        var called = false
        val outcome = FileTransfer.write(selected = false) {
            called = true
            true
        }
        assertEquals(FileSaveOutcome.Cancelled, outcome)
        assertFalse(called)
    }

    @Test
    fun write_failureWhenStreamIsNull() {
        val outcome = FileTransfer.write(selected = true) { false }
        assertTrue(outcome is FileSaveOutcome.Failure)
    }

    @Test
    fun write_failureWhenWriteThrows() {
        val outcome = FileTransfer.write(selected = true) {
            throw IllegalStateException("disk full")
        }
        assertTrue(outcome is FileSaveOutcome.Failure)
    }

    @Test
    fun write_failureWhenCloseThrowsAfterWrite() {
        val outcome = FileTransfer.write(selected = true) {
            throw IllegalArgumentException("close failed")
        }
        assertTrue(outcome is FileSaveOutcome.Failure)
    }

    @Test
    fun read_successReturnsText() {
        val outcome = FileTransfer.read(selected = true) { "EK2|..." }
        assertEquals(FilePickOutcome.Success("EK2|..."), outcome)
    }

    @Test
    fun read_cancelled_doesNotInvokeAction() {
        var called = false
        val outcome = FileTransfer.read(selected = false) {
            called = true
            "text"
        }
        assertEquals(FilePickOutcome.Cancelled, outcome)
        assertFalse(called)
    }

    @Test
    fun read_failureWhenStreamIsNull() {
        val outcome = FileTransfer.read(selected = true) { null }
        assertTrue(outcome is FilePickOutcome.Failure)
    }

    @Test
    fun read_failureWhenReadThrows() {
        val outcome = FileTransfer.read(selected = true) {
            throw IllegalStateException("permission denied")
        }
        assertTrue(outcome is FilePickOutcome.Failure)
    }
}
