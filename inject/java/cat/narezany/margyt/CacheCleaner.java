package cat.narezany.margyt;

import android.content.Context;

import java.io.File;
import java.util.Locale;

/**
 * Подсчёт и очистка кэша TikTok из настроек GramM.
 */
final class CacheCleaner {

    private CacheCleaner() {}

    static long sizeBytes(Context c) {
        if (c == null) return 0L;
        long total = 0L;
        total += dirSize(c.getCacheDir());
        File ext = c.getExternalCacheDir();
        if (ext != null) total += dirSize(ext);
        return total;
    }

    static String sizeFormatted(Context c) {
        long bytes = sizeBytes(c);
        double mb = bytes / (1024.0 * 1024.0);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    static String clear(Context c) {
        if (c == null) return "0.0 MB";
        long before = sizeBytes(c);
        deleteChildren(c.getCacheDir());
        File ext = c.getExternalCacheDir();
        if (ext != null) deleteChildren(ext);
        double freed = Math.max(0L, before - sizeBytes(c)) / (1024.0 * 1024.0);
        return String.format(Locale.US, "%.1f MB", freed);
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0L;
        if (f.isFile()) return f.length();
        long sum = 0L;
        File[] list = f.listFiles();
        if (list != null) for (File child : list) sum += dirSize(child);
        return sum;
    }

    private static void deleteChildren(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File child : list) {
            if (child.isDirectory()) deleteChildren(child);
            child.delete();
        }
    }
}
