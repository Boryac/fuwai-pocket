package com.japt.pocket.v2.core.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolRouteAvailabilityTest {
    @Test
    fun nativeLegacyScreensAreNotCreatedForCurrentSchool() {
        val disabled = listOf(
            AppDestination.Chat, AppDestination.ChatProfileSettings, AppDestination.Leave(1),
            AppDestination.Volunteer, AppDestination.Charging, AppDestination.Logistics(2),
            AppDestination.Electricity, AppDestination.QzxyWater,
        )
        disabled.forEach { assertFalse(it.toString(), isSchoolDestinationEnabled(it)) }
    }

    @Test
    fun supportedSchoolAndVendorEntriesRemainAvailable() {
        val enabled = listOf(
            AppDestination.Home, AppDestination.ServiceHall, AppDestination.MessageCenter,
            AppDestination.Parcel, AppDestination.QiekjLife, AppDestination.Xiaoyi,
            AppDestination.YiXiaoyuan, AppDestination.CampusCode, AppDestination.Notice(),
        )
        enabled.forEach { assertTrue(it.toString(), isSchoolDestinationEnabled(it)) }
    }
}
