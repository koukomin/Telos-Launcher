package rikka.shizuku.server.util;

/** Select the public Binder interface instead of its inaccessible implementation class. */
final class UserManagerMethodOwner {
    private UserManagerMethodOwner() {}

    static Class<?> resolve(Object target, Class<?> userManagerInterface) {
        return userManagerInterface.isInstance(target) ? userManagerInterface : target.getClass();
    }
}
