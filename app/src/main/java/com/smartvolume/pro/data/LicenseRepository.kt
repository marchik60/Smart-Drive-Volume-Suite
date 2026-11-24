package com.smartvolume.pro.data

import android.content.Context

sealed class LicenseState {
    object BetaProFull : LicenseState()
    data class Trial(val daysLeft: Int) : LicenseState()
    object Free : LicenseState()
    object ProPermanent : LicenseState()
}

interface LicenseRepository {
    fun getLicenseState(context: Context): LicenseState
}

class LocalMockLicenseRepository : LicenseRepository {
    override fun getLicenseState(context: Context): LicenseState = LicenseState.BetaProFull
}
