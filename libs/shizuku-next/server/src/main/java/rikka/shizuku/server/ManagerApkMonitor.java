package rikka.shizuku.server;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.FileObserver;
import android.os.Handler;
import android.os.HandlerThread;
import android.system.ErrnoException;
import android.system.Os;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import rikka.shizuku.server.util.Android17Compat;

final class ManagerApkMonitor {
    private static final String APP_PROCESS = "/system/bin/app_process";
    private static final int MAX_RETRIES = 15;

    private final String packageName;
    private final int managerUid;
    private final Set<Signature> signers;
    private final String runningIdentity;
    private final Runnable sendBinder;
    private final Handler handler;
    private FileObserver observer;
    private String watchedApk;
    private int retries;

    ManagerApkMonitor(String packageName, ApplicationInfo manager, Runnable sendBinder) {
        this.packageName = packageName;
        this.managerUid = manager.uid;
        this.sendBinder = sendBinder;
        PackageInfo initial = managerPackage();
        this.signers = initial != null && initial.applicationInfo != null
                && manager.sourceDir.equals(initial.applicationInfo.sourceDir)
                && managerUid == initial.applicationInfo.uid ? getSigners(initial) : null;

        String launchApk = System.getenv("CLASSPATH");
        String identity = null;
        if (manager.sourceDir.equals(launchApk)) {
            try {
                identity = ServerIdentity.read(launchApk);
            } catch (IOException e) {
                ServerLog.mark("Could not read running Shizuku identity: " + e);
            }
        }
        runningIdentity = identity;

        HandlerThread worker = new HandlerThread("ShizukuManagerApkMonitor");
        worker.start();
        handler = new Handler(worker.getLooper());
        watch(manager.sourceDir);
    }

    private void watch(String apk) {
        if (observer != null) observer.stopWatching();
        watchedApk = apk;
        File file = new File(apk);
        observer = new FileObserver(file.getParent(),
                FileObserver.DELETE | FileObserver.MOVED_FROM | FileObserver.DELETE_SELF | FileObserver.MOVE_SELF) {
            @Override
            public void onEvent(int event, String path) {
                if ((event & (FileObserver.DELETE_SELF | FileObserver.MOVE_SELF)) == 0
                        && !file.getName().equals(path)) return;
                handler.post(() -> {
                    if (!apk.equals(watchedApk)) return;
                    handler.removeCallbacks(checkUpdate);
                    retries = 0;
                    handler.postDelayed(checkUpdate, 1_000);
                });
            }
        };
        observer.startWatching();
        // Android can replace the APK before the observer is armed.
        if (!file.isFile()) handler.post(checkUpdate);
    }

    private PackageInfo managerPackage() {
        int flags = Build.VERSION.SDK_INT >= 28
                ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        return Android17Compat.getPackageInfo(packageName, flags, 0);
    }

    private static Set<Signature> getSigners(PackageInfo pkg) {
        if (pkg == null) return null;
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
                ? (pkg.signingInfo == null ? null : pkg.signingInfo.getApkContentsSigners()) : pkg.signatures;
        return signatures == null || signatures.length == 0
                ? null : new HashSet<>(Arrays.asList(signatures));
    }

    private final Runnable checkUpdate = this::checkUpdate;

    private void checkUpdate() {
        ApplicationInfo manager = Android17Compat.getApplicationInfo(packageName, 0, 0);
        if (manager == null || !new File(manager.sourceDir).isFile()) {
            if (++retries <= MAX_RETRIES) {
                handler.postDelayed(checkUpdate, 1_000);
            } else if (manager == null) {
                ServerLog.mark("Manager package is no longer installed; exiting");
                System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
            }
            return;
        }
        if (watchedApk.equals(manager.sourceDir)) {
            // Package Manager can still report the old install while it commits the replacement.
            if (++retries <= MAX_RETRIES) handler.postDelayed(checkUpdate, 1_000);
            return;
        }

        PackageInfo installed = managerPackage();
        // Application and signing info must describe the same installed APK. A second update can
        // race the first, so retry the lookup rather than executing code from an unchecked path.
        if (installed == null || installed.applicationInfo == null
                || manager.uid != installed.applicationInfo.uid
                || !manager.sourceDir.equals(installed.applicationInfo.sourceDir)) {
            if (++retries <= MAX_RETRIES) handler.postDelayed(checkUpdate, 1_000);
            return;
        }
        Set<Signature> installedSigners = getSigners(installed);
        // A different application must never inherit this privileged process, even if Android
        // reuses the app UID after an uninstall. Compare the installed signing certificates.
        if (manager.uid != managerUid || (signers != null && installedSigners != null
                && !signers.equals(installedSigners))) {
            System.exit(ServerConstants.MANAGER_APP_NOT_FOUND);
            return;
        }
        watch(manager.sourceDir);
        if (signers == null || installedSigners == null) {
            ServerLog.mark("Manager signing identity unavailable; keeping the existing Shizuku instance");
            return;
        }

        try {
            if (ServerIdentity.shouldReload(runningIdentity, ServerIdentity.read(manager.sourceDir))) {
                reload(manager);
            }
        } catch (IOException | ErrnoException | SecurityException e) {
            ServerLog.mark("Could not reload Shizuku; keeping the existing server: " + e);
        }
        sendBinder.run();
    }

    // Exec this server only, with the same UID and cgroup. The native manual starter
    // terminates existing servers before launching and requires an available start transport.
    private static void reload(ApplicationInfo manager) throws ErrnoException, IOException {
        if (!new File(manager.sourceDir).isFile() || manager.nativeLibraryDir == null) {
            throw new IOException("missing manager APK or native library directory");
        }
        File libraryDir = new File(manager.nativeLibraryDir);
        if (!new File(libraryDir, "librish.so").isFile()) {
            throw new IOException("missing native Shizuku runtime");
        }
        String[] env = Os.environ();
        String[] nextEnv = Arrays.copyOf(env, env.length + 1);
        int count = 0;
        for (String entry : env) {
            if (!entry.startsWith("CLASSPATH=")) nextEnv[count++] = entry;
        }
        nextEnv[count++] = "CLASSPATH=" + manager.sourceDir;
        ServerLog.mark("Shizuku server inputs changed; reloading from the installed manager APK");
        Os.execve(APP_PROCESS, new String[]{
                APP_PROCESS,
                "-Djava.class.path=" + manager.sourceDir,
                "-Dshizuku.library.path=" + libraryDir,
                "/system/bin", "--nice-name=shizuku_server", ShizukuService.class.getName()
        }, Arrays.copyOf(nextEnv, count));
    }
}
