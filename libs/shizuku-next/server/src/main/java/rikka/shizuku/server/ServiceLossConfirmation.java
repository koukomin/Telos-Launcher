package rikka.shizuku.server;

/** Do not terminate Shizuku on an isolated failure to look up an Android service. */
final class ServiceLossConfirmation {
    private static final int REQUIRED_MISSES = 3;
    private String previous;
    private int misses;

    boolean observe(String missingService) {
        if (missingService == null) {
            previous = null;
            misses = 0;
            return false;
        }
        misses = missingService.equals(previous) ? misses + 1 : 1;
        previous = missingService;
        return misses >= REQUIRED_MISSES;
    }
}
