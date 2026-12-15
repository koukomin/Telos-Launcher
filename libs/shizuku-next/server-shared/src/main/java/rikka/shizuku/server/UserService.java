package rikka.shizuku.server;

import android.app.ActivityThread;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.ddm.DdmHandleAppName;
import android.os.IBinder;
import android.os.UserHandle;
import android.util.Log;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class UserService {

    private static String TAG;

    public static void setTag(String tag) {
        UserService.TAG = tag;
    }

    @Nullable
    public static Pair<IBinder, String> create(@NonNull String[] args) {
        String name = null;
        String token = null;
        String pkg = null;
        String cls = null;
        int uid = -1;

        for (String arg : args) {
            if (arg.startsWith("--debug-name=")) {
                name = arg.substring(13);
            } else if (arg.startsWith("--token=")) {
                token = arg.substring(8);
            } else if (arg.startsWith("--package=")) {
                pkg = arg.substring(10);
            } else if (arg.startsWith("--class=")) {
                cls = arg.substring(8);
            } else if (arg.startsWith("--uid=")) {
                uid = Integer.parseInt(arg.substring(6));
            }
        }

        int userId = uid / 100000;

        Log.i(TAG, String.format("starting service %s/%s...", pkg, cls));

        IBinder service;

        try {
            ActivityThread activityThread = ActivityThread.systemMain();
            Context systemContext = activityThread.getSystemContext();

            DdmHandleAppName.setAppName(name != null ? name : pkg + ":user_service", userId);

            // Hidden APIs: do not cast to *Hidden stub types against android.jar.
            Method ofUser = UserHandle.class.getMethod("of", int.class);
            UserHandle userHandle = (UserHandle) ofUser.invoke(null, userId);
            Method createAsUser = Context.class.getMethod(
                    "createPackageContextAsUser", String.class, int.class, UserHandle.class);
            Context context = (Context) createAsUser.invoke(
                    systemContext,
                    pkg,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY,
                    userHandle);

            Application application = null;
            try {
                Field mPackageInfo = context.getClass().getDeclaredField("mPackageInfo");
                mPackageInfo.setAccessible(true);
                Object loadedApk = mPackageInfo.get(context);
                if (loadedApk == null) {
                    throw new NullPointerException("LoadedApk is null");
                }
                Method makeApplication;
                try {
                    makeApplication = loadedApk.getClass().getDeclaredMethod(
                            "makeApplicationInner", boolean.class, Instrumentation.class);
                } catch (NoSuchMethodException ignored) {
                    makeApplication = loadedApk.getClass().getDeclaredMethod(
                            "makeApplication", boolean.class, Instrumentation.class);
                }
                application = (Application) makeApplication.invoke(loadedApk, true, null);
                Field mInitialApplication = activityThread.getClass().getDeclaredField("mInitialApplication");
                mInitialApplication.setAccessible(true);
                mInitialApplication.set(activityThread, application);
            } catch (Throwable e) {
                // Android 16/17 LoadedApk.makeApplicationInner NPE (RikkaApps/Shizuku#2561, #2800).
                // MediaTek and other OEMs: fall back to the package Context (issue 1171).
                Log.w(TAG, "Failed to initialize Application, using Context as fallback", e);
                application = null;
            }

            ClassLoader classLoader = (application != null ? application.getClassLoader() : context.getClassLoader());
            Class<?> serviceClass = classLoader.loadClass(cls);
            Constructor<?> constructorWithContext = null;
            try {
                constructorWithContext = serviceClass.getConstructor(Context.class);
            } catch (NoSuchMethodException | SecurityException ignored) {
            }
            if (constructorWithContext != null) {
                service = (IBinder) constructorWithContext.newInstance(application != null ? application : context);
            } else {
                service = (IBinder) serviceClass.newInstance();
            }
        } catch (Throwable tr) {
            Log.w(TAG, String.format("unable to start service %s/%s...", pkg, cls), tr);
            return null;
        }

        return new Pair<>(service, token);
    }
}
