package rikka.rish;

public class Rish {

    public void requestPermission(Runnable onGrantedRunnable) {

    }

    private void startShell(String[] args, boolean permissionGranted) {
        if (!permissionGranted) {
            requestPermission(() -> startShell(args, true));
            return;
        }

        startShell(args);
    }

    private void startShell(String[] args) {
        try {
            RishTerminal terminal = new RishTerminal(args);
            terminal.start();
            int exitCode = terminal.waitFor();
            System.exit(exitCode);
        } catch (Throwable e) {
            System.err.println(e.getMessage());
            System.err.flush();
            System.exit(1);
        }
    }

    public void start(String[] args) {
        startShell(args, false);
    }
}
