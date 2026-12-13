package rikka.shizuku.server;

final class ManagerIdentity {
    private ManagerIdentity() {}

    // INVARIANT: only the installed manager's package and app ID identify it in another user.
    static boolean matches(String managerPackage, int managerAppId, String packageName, int uid) {
        return uid >= 0 && managerAppId >= 0 && managerPackage != null && managerPackage.equals(packageName)
                && uid % 100000 == managerAppId;
    }
}
