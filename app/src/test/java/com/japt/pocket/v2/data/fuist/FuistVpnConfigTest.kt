package com.japt.pocket.v2.data.fuist

import com.japt.pocket.v2.core.config.SchoolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URI

class FuistVpnConfigTest {
    @Test
    fun officialVpnIsUserNavigatedHttpsEntryWithoutEmbeddedCredentials() {
        val url = URI(SchoolConfig.WEBVPN_BASE)
        assertEquals("https", url.scheme)
        assertEquals("vpn.fzfu.edu.cn", url.host)
        assertEquals("/", url.path)
        assertNull(url.userInfo)
        assertNull(url.query)
        assertNull(url.fragment)
    }
}
