package org.bricetube.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchConfigTest {
    private val saved = LaunchConfig.Settings("https://old.example.com", "alice", "oldpass")

    @Test fun nothingGivenChangesNothing() {
        assertNull(LaunchConfig.merge(saved, null, null, null))
    }

    @Test fun fullSetupReplacesEverything() {
        val r = LaunchConfig.merge(saved, "http://192.168.1.20:8080/", " admin ", "p w")!!
        assertEquals(LaunchConfig.Settings("http://192.168.1.20:8080", "admin", "p w"), r)
    }

    @Test fun serverWithoutSchemeIsHttp() {
        assertEquals("http://192.168.1.20:8080", LaunchConfig.merge(saved, "192.168.1.20:8080", "a", "b")!!.server)
    }

    @Test fun otherSchemesAndBlankServerAreIgnored() {
        assertNull(LaunchConfig.merge(saved, "ftp://example.com", null, null))
        assertNull(LaunchConfig.merge(saved, "  ", null, null))
        assertEquals(saved, LaunchConfig.merge(saved, "ftp://example.com", "alice", null)!!.copy(user = "alice"))
    }

    @Test fun newServerWithoutPasswordDropsSavedCredentials() {
        val r = LaunchConfig.merge(saved, "http://other.example.com", null, null)!!
        assertEquals(LaunchConfig.Settings("http://other.example.com", "", ""), r)
    }

    @Test fun sameServerKeepsSavedCredentialsWhenOnlyPasswordChanges() {
        val r = LaunchConfig.merge(saved, "https://old.example.com/", null, "newpass")!!
        assertEquals(LaunchConfig.Settings("https://old.example.com", "alice", "newpass"), r)
    }

    @Test fun emptyUserIsAllowedForServersWithoutLogin() {
        val r = LaunchConfig.merge(saved, "http://nologin.local:8080", "", "")!!
        assertEquals(LaunchConfig.Settings("http://nologin.local:8080", "", ""), r)
    }
}
