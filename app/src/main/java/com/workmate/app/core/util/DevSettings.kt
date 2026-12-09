package com.workmate.app.core.util

import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Demo-only switches (shown on the Profile screen in the demo flavor): simulate being at the office
 * or at home, and simulate losing the network to see offline mode and background sync.
 */
@Singleton
class DevSettings @Inject constructor() {
    val atOffice = MutableStateFlow(true)
    val offline = MutableStateFlow(false)
}
