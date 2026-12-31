package com.japt.pocket.v2.feature.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QiekjLoginScanMailboxTest {
    @Test
    fun credentialTransferIsBoundToOneDestinationAndConsumedExactlyOnce() {
        val mailbox = QiekjLoginScanMailbox()
        mailbox.offer("receiving-route", "qiekj-login:1|fake-token")
        assertNull(mailbox.take("different-route"))
        mailbox.discardUnlessTarget("receiving-route")
        assertEquals("qiekj-login:1|fake-token", mailbox.take("receiving-route"))
        assertNull(mailbox.take("receiving-route"))
    }

    @Test
    fun discardedOrRecreatedNavigationRequiresRescan() {
        val mailbox = QiekjLoginScanMailbox()
        mailbox.offer("receiving-route", "qiekj-login:1|fake-token")
        assertNull(QiekjLoginScanMailbox().take("receiving-route"))
        mailbox.discardUnlessTarget("abandoned-route")
        assertNull(mailbox.take("receiving-route"))
        mailbox.offer("receiving-route", "qiekj-login:1|another-fake-token")
        mailbox.clear()
        assertNull(mailbox.take("receiving-route"))
    }

    @Test
    fun genericResultsNeverStoreMigrationTokenAndPreserveDeviceData() {
        assertEquals("qiekj-login:", nonSecretQrResult(" qIeKj-LoGiN:1|fake-token "))
        assertEquals("https://m.qiekj.com/scan?SN=SN123456", nonSecretQrResult("https://m.qiekj.com/scan?SN=SN123456"))
        assertEquals("SN123456", nonSecretQrResult("SN123456"))
    }
}
