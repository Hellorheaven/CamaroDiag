package com.camarodiag.gen5.auth

/** Controls visibility of administration. The callable still authorizes every request. */
internal object AccountAdminAccessPolicy {
    fun isAllowed(claims: Map<String, Any?>): Boolean {
        return OwnerFunctionalTestPolicy.isLocalAllowed(claims)
    }
}
