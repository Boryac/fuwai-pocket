package com.japt.pocket.v2.core.navigation

import com.japt.pocket.v2.core.config.SchoolConfig

/** Only guard unavailable native providers; supported school portal and vendor launchers remain usable. */
internal fun isSchoolDestinationEnabled(destination: AppDestination): Boolean = when (destination) {
    AppDestination.Chat, AppDestination.ChatProfileSettings -> SchoolConfig.chatEnabled
    is AppDestination.Leave -> SchoolConfig.bpmConfigured
    AppDestination.Volunteer -> SchoolConfig.swzxConfigured
    AppDestination.Charging -> SchoolConfig.ENABLE_CHARGING
    is AppDestination.Logistics -> SchoolConfig.logisticsConfigured
    AppDestination.Electricity -> SchoolConfig.wanxiaoElecConfigured
    AppDestination.QzxyWater -> SchoolConfig.ENABLE_QZXY
    else -> true
}
