package rikka.shizuku.server;

import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ServiceLossConfirmationTest {
    @Test public void intermittentOrDifferentFailuresDoNotStopServer() {
        ServiceLossConfirmation confirmation = new ServiceLossConfirmation();
        assertFalse(confirmation.observe("package"));
        assertFalse(confirmation.observe(null));
        assertFalse(confirmation.observe("package"));
        assertFalse(confirmation.observe("activity"));
        assertFalse(confirmation.observe("package"));
    }

    @Test public void confirmedLossRequiresThreeConsecutiveSamples() {
        ServiceLossConfirmation confirmation = new ServiceLossConfirmation();
        assertFalse(confirmation.observe("appops"));
        assertFalse(confirmation.observe("appops"));
        assertTrue(confirmation.observe("appops"));
        assertFalse(confirmation.observe(null));
        assertFalse(confirmation.observe("appops"));
    }
}
