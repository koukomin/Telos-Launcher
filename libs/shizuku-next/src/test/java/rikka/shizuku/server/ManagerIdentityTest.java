package rikka.shizuku.server;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ManagerIdentityTest {
    @Test public void managerIdentityMatchesAcrossUsersButNotOtherPackagesOrAppIds() {
        assertTrue(ManagerIdentity.matches("com.dimitris.telos", 12345, "com.dimitris.telos", 12345));
        assertTrue(ManagerIdentity.matches("com.dimitris.telos", 12345, "com.dimitris.telos", 1012345));
        assertTrue(ManagerIdentity.matches("com.dimitris.telos", 12345, "com.dimitris.telos", 1112345));
        assertFalse(ManagerIdentity.matches("com.dimitris.telos", 12345, "other.app", 1012345));
        assertFalse(ManagerIdentity.matches("com.dimitris.telos", 12345, "com.dimitris.telos", 1012346));
        assertFalse(ManagerIdentity.matches(null, 12345, "com.dimitris.telos", 1012345));
        assertFalse(ManagerIdentity.matches("com.dimitris.telos", 12345, "com.dimitris.telos", -1));
    }
}
