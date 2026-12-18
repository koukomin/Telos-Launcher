package de.mm20.launcher2.crashreporter;

import com.balsikandar.crashreporter.utils.Constants;

import java.io.File;
import java.util.regex.Pattern;

final class ReportFiles {
    private ReportFiles() {}

    // A custom directory may contain unrelated files. Match localized digits from SimpleDateFormat.
    private static final Pattern NAME = Pattern.compile(
            "\\p{Nd}{4,}-\\p{Nd}{2}-\\p{Nd}{2} \\p{Nd}{2}:\\p{Nd}{2}:\\p{Nd}{2}"
                    + "(?:" + Constants.CRASH_SUFFIX + "|" + Constants.EXCEPTION_SUFFIX + ")"
                    + Pattern.quote(Constants.FILE_EXTENSION));

    static File[] list(File directory) {
        File[] files = directory == null ? null : directory.listFiles(
                file -> NAME.matcher(file.getName()).matches() && file.isFile());
        return files != null ? files : new File[0];
    }
}
