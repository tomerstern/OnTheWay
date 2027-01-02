package com.tomer.ontheway.core.data.auth

import javax.inject.Inject
import javax.inject.Singleton

/** Holds the current Gmail access token in memory for [GmailAuthInterceptor] to attach to requests. */
@Singleton
class GmailAccessTokenHolder @Inject constructor() {
    @Volatile
    var token: String? = null

    /** The last token Gmail answered 401 to, so [GmailAuthorizationManager] doesn't accept it from the cache again. */
    @Volatile
    var rejectedToken: String? = null
}
