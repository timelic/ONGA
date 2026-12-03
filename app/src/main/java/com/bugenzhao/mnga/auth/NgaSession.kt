package com.bugenzhao.mnga.auth

/** NGA web credentials. Keep secrets out of diagnostic string representations. */
internal class NgaSession(val uid: String = "", val token: String = "") {
    val signedIn: Boolean
        get() = uid.isNotEmpty() && token.isNotEmpty()
}
