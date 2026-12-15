package rikka.shizuku.server.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class UserManagerMethodOwnerTest {
    public interface UserManager {
        List<Integer> getUsers(boolean excludePartial, boolean excludeDying, boolean excludePreCreated);
        boolean isUserUnlocked(int userId);
    }

    private static final class PrivateBinderProxy implements UserManager {
        @Override public List<Integer> getUsers(boolean a, boolean b, boolean c) {
            return Arrays.asList(0, 10, 11);
        }
        @Override public boolean isUserUnlocked(int userId) { return userId == 10; }
    }

    @Test public void invokesPublicInterfaceOnPrivateProxy() throws Exception {
        Object proxy = new PrivateBinderProxy();
        Class<?> owner = UserManagerMethodOwner.resolve(proxy, UserManager.class);
        assertSame(UserManager.class, owner);
        assertEquals(Arrays.asList(0, 10, 11), owner.getMethod("getUsers", boolean.class,
                boolean.class, boolean.class).invoke(proxy, true, true, true));
        assertEquals(true, owner.getMethod("isUserUnlocked", int.class).invoke(proxy, 10));
    }

    @Test public void fallsBackWhenTargetDoesNotImplementInterface() {
        Object target = "test";
        assertSame(String.class, UserManagerMethodOwner.resolve(target, UserManager.class));
    }
}
