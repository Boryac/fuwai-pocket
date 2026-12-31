package com.japt.pocket.v2.data.hall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceHallAccessPolicyTest {
    @Test fun fuistUsesOfficialPageInsteadOfUnconfiguredNativeRoutes() {
        assertFalse(ServiceHallAccessPolicy.nativeConfigured())
        assertFalse(ServiceHallAccessPolicy.nativeConfigured("", "system", "https://official.invalid"))
        assertFalse(ServiceHallAccessPolicy.nativeConfigured("flow", "system", ""))
        assertTrue(ServiceHallAccessPolicy.nativeConfigured("flow", "system", "https://official.invalid"))
    }

    @Test fun officialPagesAreFixedHttpsSchoolRoutes() {
        assertEquals(
            listOf(
                "https://cas.fzfu.edu.cn/office-hall",
                "https://cas.fzfu.edu.cn/serviceCenter",
                "https://cas.fzfu.edu.cn/application-center",
            ),
            ServiceHallAccessPolicy.officialPages.map { it.url },
        )
    }
}
