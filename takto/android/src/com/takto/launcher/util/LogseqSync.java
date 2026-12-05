package com.takto.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LogseqSync: Bidirectional synchronization between SQLite and Logseq Markdown journals.
 * Core file operations take java.io.File directly with file-locking and stable block UUIDs (id:: <uuid>).
 */
public class LogseqSync {

    public enum StorageStatus {
        SAF_CONFIGURED,
        DIRECT_SHARED_WRITABLE,
        APP_PRIVATE_FALLBACK
    }

    private static final String PREFS_NAME = "takto_storage";
    private static final String KEY_SAF_URI = "saf_tree_uri";
    private static final SimpleDateFormat TIME_FORMAT = new SimpleDateFormat("HH:mm", Locale.US);
    private static final SimpleDateFormat FILE_DATE_FORMAT = new SimpleDateFormat("yyyy_MM_dd", Locale.US);
    private static final Pattern JOURNAL_TIME_PATTERN = Pattern.compile("^(\\d{2}):(\\d{2})\\s+(.*)$");

    public static class ParsedEntry {
        public final String type;
        public final String content;
        public final String status;
        public final long timestamp;
        public final String logseqFile;
        public final String logseqId;

        public ParsedEntry(String type, String content, String status, long timestamp, String logseqFile, String logseqId) {
            this.type = type;
            this.content = content;
            this.status = status;
            this.timestamp = timestamp;
            this.logseqFile = logseqFile;
            this.logseqId = logseqId;
        }
    }

    public static String getTodayJournalFileName() {
        return FILE_DATE_FORMAT.format(new Date()) + ".md";
    }

    public static StorageStatus getStorageStatus(Context context) {
        if (getPersistedSafUri(context) != null) {
            return StorageStatus.SAF_CONFIGURED;
        }
        File shared = new File("/storage/emulated/0/Documents/Logseq/journals");
        if (shared.exists() && shared.canWrite()) {
            return StorageStatus.DIRECT_SHARED_WRITABLE;
        }
        return StorageStatus.APP_PRIVATE_FALLBACK;
    }

    public static Uri getPersistedSafUri(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String uriStr = prefs.getString(KEY_SAF_URI, null);
        return uriStr != null ? Uri.parse(uriStr) : null;
    }

    public static void setPersistedSafUri(Context context, Uri uri) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_SAF_URI, uri != null ? uri.toString() : null).apply();
    }

    public static File getJournalsDirectory(Context context) {
        File[] candidates = new File[]{
                new File("/storage/emulated/0/Documents/Logseq/journals"),
                new File("/storage/emulated/0/Logseq/journals"),
                new File("/sdcard/Documents/Logseq/journals")
        };
        for (File dir : candidates) {
            if (dir.exists() && dir.canWrite()) {
                return dir;
            }
            File parent = dir.getParentFile();
            if (parent != null && parent.exists() && parent.canWrite()) {
                if (dir.mkdirs()) {
                    return dir;
                }
            }
        }
        File fallback = new File(context.getExternalFilesDir(null), "Logseq/journals");
        if (!fallback.exists()) {
            fallback.mkdirs();
        }
        return fallback;
    }

    public static String formatLogseqBlock(String type, String content, String status, long timestamp, String logseqId) {
        Date date = new Date(timestamp > 0 ? timestamp : System.currentTimeMillis());
        String timeStr = TIME_FORMAT.format(date);
        String header;

        if ("task".equalsIgnoreCase(type)) {
            String prefix = "done".equalsIgnoreCase(status) ? "- DONE " : "- TODO ";
            header = prefix + content;
        } else if ("expense".equalsIgnoreCase(type)) {
            header = "- #expense " + content;
        } else {
            header = "- " + timeStr + " " + content;
        }

        if (logseqId != null && !logseqId.trim().isEmpty()) {
            return header + "\n  id:: " + logseqId.trim();
        } else {
            return header;
        }
    }

    public static boolean appendEntryToFile(File journalFile, String type, String content, String status, long timestamp, String logseqId) {
        String block = formatLogseqBlock(type, content, status, timestamp, logseqId);
        File parent = journalFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {
            raf.seek(raf.length());
            byte[] bytes = (block + "\n").getBytes("UTF-8");
            raf.write(bytes);
            return true;
        } catch (Exception e) {
            System.err.println("LogseqSync: appendEntryToFile failed for " + journalFile + ": " + e.getMessage());
            return false;
        }
    }

    public static boolean updateTaskStatusInFile(File journalFile, String logseqId, String taskContent, boolean isDone) {
        if (!journalFile.exists()) {
            return false;
        }

        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {

            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(journalFile))) {
                String l;
                while ((l = reader.readLine()) != null) {
                    lines.add(l);
                }
            }

            boolean modified = false;
            String oldPrefix = isDone ? "- TODO " : "- DONE ";
            String newPrefix = isDone ? "- DONE " : "- TODO ";

            if (logseqId != null && !logseqId.trim().isEmpty()) {
                String targetIdLine = "id:: " + logseqId.trim();
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    if (line.contains(targetIdLine) && i > 0) {
                        String parentLine = lines.get(i - 1);
                        if (parentLine.trim().startsWith(oldPrefix)) {
                            lines.set(i - 1, parentLine.replaceFirst(PatternQuote(oldPrefix), newPrefix));
                            modified = true;
                            break;
                        }
                    }
                }
            }

            if (!modified && taskContent != null && !taskContent.trim().isEmpty()) {
                String exactTarget = oldPrefix + taskContent.trim();
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (line.equals(exactTarget)) {
                        lines.set(i, lines.get(i).replaceFirst(PatternQuote(oldPrefix), newPrefix));
                        modified = true;
                        break;
                    }
                }
            }

            if (modified) {
                raf.setLength(0);
                for (String line : lines) {
                    raf.write((line + "\n").getBytes("UTF-8"));
                }
                return true;
            }
            return false;
        } catch (Exception e) {
            System.err.println("LogseqSync: updateTaskStatusInFile failed: " + e.getMessage());
            return false;
        }
    }

    public static boolean deleteEntryFromFile(File journalFile, String logseqId, String content) {
        if (!journalFile.exists()) {
            return false;
        }

        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {

            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(journalFile))) {
                String l;
                while ((l = reader.readLine()) != null) {
                    lines.add(l);
                }
            }

            List<String> remaining = new ArrayList<>();
            boolean modified = false;

            for (int i = 0; i < lines.size(); i++) {
                String current = lines.get(i);
                boolean matchesId = (logseqId != null && !logseqId.trim().isEmpty() &&
                        i + 1 < lines.size() && lines.get(i + 1).contains("id:: " + logseqId.trim()));
                boolean matchesExactContent = (content != null && !content.trim().isEmpty() &&
                        current.contains(content.trim()));

                if (matchesId) {
                    modified = true;
                    i++; // Skip the id:: child property line as well
                    continue;
                } else if (matchesExactContent) {
                    modified = true;
                    if (i + 1 < lines.size() && lines.get(i + 1).trim().startsWith("id::")) {
                        i++; // Skip id property if attached
                    }
                    continue;
                }
                remaining.add(current);
            }

            if (modified) {
                raf.setLength(0);
                for (String line : remaining) {
                    raf.write((line + "\n").getBytes("UTF-8"));
                }
                return true;
            }
            return false;
        } catch (Exception e) {
            System.err.println("LogseqSync: deleteEntryFromFile failed: " + e.getMessage());
            return false;
        }
    }

    public static List<String> readLines(File journalFile) {
        List<String> lines = new ArrayList<>();
        if (journalFile == null || !journalFile.exists()) {
            return lines;
        }
        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "r");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock(0L, Long.MAX_VALUE, true);
             BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(journalFile), "UTF-8"))) {
            String l;
            while ((l = reader.readLine()) != null) {
                lines.add(l);
            }
        } catch (Exception e) {
            System.err.println("LogseqSync: readLines failed for " + journalFile + ": " + e.getMessage());
        }
        return lines;
    }

    /**
     * Parses Logseq Markdown journal lines into structured entries.
     * Supports - TODO, - DONE, - #expense, - HH:mm notes, and plain bullets with optional id:: properties.
     */
    public static List<ParsedEntry> parseJournalLines(String fileName, List<String> lines) {
        List<ParsedEntry> entries = new ArrayList<>();
        if (lines == null || lines.isEmpty()) {
            return entries;
        }

        Calendar baseCal = parseJournalDate(fileName);
        boolean isToday = isSameDay(baseCal, Calendar.getInstance());

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null) continue;
            String trimmed = raw.trim();
            if (!trimmed.startsWith("- ")) {
                continue;
            }

            String body = trimmed.substring(2).trim();
            if (body.isEmpty()) {
                continue;
            }

            // Scan subsequent indented/property lines for id:: <uuid>
            String logseqId = null;
            int j = i + 1;
            while (j < lines.size()) {
                String nextRaw = lines.get(j);
                if (nextRaw == null) break;
                String nextTrimmed = nextRaw.trim();
                if (nextTrimmed.isEmpty() || nextTrimmed.startsWith("- ")) {
                    break;
                }
                if (nextTrimmed.startsWith("id::")) {
                    String idVal = nextTrimmed.substring(4).trim();
                    if (!idVal.isEmpty()) {
                        logseqId = idVal;
                    }
                }
                j++;
            }
            i = j - 1;

            String type;
            String status;
            String content;
            long timestamp = isToday ? System.currentTimeMillis() : getNoonMillis(baseCal);

            if (body.startsWith("TODO ")) {
                type = "task";
                status = "todo";
                content = body.substring(5).trim();
            } else if (body.startsWith("DONE ")) {
                type = "task";
                status = "done";
                content = body.substring(5).trim();
            } else if (body.startsWith("#expense ")) {
                type = "expense";
                status = "logged";
                content = body.substring(9).trim();
            } else {
                type = "journal";
                status = "logged";
                Matcher m = JOURNAL_TIME_PATTERN.matcher(body);
                if (m.matches()) {
                    int hour = Integer.parseInt(m.group(1));
                    int minute = Integer.parseInt(m.group(2));
                    if (hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59) {
                        Calendar entryCal = (Calendar) baseCal.clone();
                        entryCal.set(Calendar.HOUR_OF_DAY, hour);
                        entryCal.set(Calendar.MINUTE, minute);
                        entryCal.set(Calendar.SECOND, 0);
                        entryCal.set(Calendar.MILLISECOND, 0);
                        timestamp = entryCal.getTimeInMillis();
                    }
                    content = m.group(3).trim();
                } else {
                    content = body;
                }
            }

            if (!content.isEmpty()) {
                entries.add(new ParsedEntry(type, content, status, timestamp, fileName, logseqId));
            }
        }
        return entries;
    }

    private static Calendar parseJournalDate(String fileName) {
        Calendar cal = Calendar.getInstance();
        if (fileName != null && fileName.endsWith(".md")) {
            String datePart = fileName.substring(0, fileName.length() - 3);
            try {
                SimpleDateFormat fmt = new SimpleDateFormat("yyyy_MM_dd", Locale.US);
                fmt.setLenient(false);
                Date parsed = fmt.parse(datePart);
                if (parsed != null) {
                    cal.setTime(parsed);
                }
            } catch (Exception ignored) {
            }
        }
        return cal;
    }

    private static boolean isSameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private static long getNoonMillis(Calendar baseCal) {
        Calendar noon = (Calendar) baseCal.clone();
        noon.set(Calendar.HOUR_OF_DAY, 12);
        noon.set(Calendar.MINUTE, 0);
        noon.set(Calendar.SECOND, 0);
        noon.set(Calendar.MILLISECOND, 0);
        return noon.getTimeInMillis();
    }

    public static boolean updateEntryContentInLines(
            List<String> lines,
            String type,
            String logseqId,
            String oldContent,
            String newContent,
            String status,
            long timestamp) {
        if (lines == null || lines.isEmpty() || newContent == null || newContent.trim().isEmpty()) {
            return false;
        }
        String cleanNew = newContent.trim();

        if (logseqId != null && !logseqId.trim().isEmpty()) {
            String targetIdLine = "id:: " + logseqId.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line != null && line.trim().equals(targetIdLine)) {
                    for (int p = i - 1; p >= 0; p--) {
                        String candidate = lines.get(p);
                        if (candidate == null || candidate.trim().isEmpty()) {
                            break;
                        }
                        if (candidate.trim().startsWith("- ")) {
                            lines.set(p, rebuildBlockHeader(candidate, type, cleanNew, status, timestamp));
                            return true;
                        }
                    }
                }
            }
        }

        if (oldContent != null && !oldContent.trim().isEmpty()) {
            String targetOld = oldContent.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line != null && line.trim().startsWith("- ") && line.contains(targetOld)) {
                    lines.set(i, rebuildBlockHeader(line, type, cleanNew, status, timestamp));
                    return true;
                }
            }
        }
        return false;
    }

    private static String rebuildBlockHeader(String existingLine, String type, String newContent, String status, long timestamp) {
        int bulletIdx = existingLine.indexOf("- ");
        String indent = bulletIdx > 0 ? existingLine.substring(0, bulletIdx) : "";
        String body = bulletIdx >= 0 ? existingLine.substring(bulletIdx + 2).trim() : existingLine.trim();

        if ("task".equalsIgnoreCase(type)) {
            String prefix = "done".equalsIgnoreCase(status) ? "- DONE " : "- TODO ";
            return indent + prefix + newContent;
        }
        if ("expense".equalsIgnoreCase(type)) {
            return indent + "- #expense " + newContent;
        }

        Matcher m = JOURNAL_TIME_PATTERN.matcher(body);
        if (m.matches()) {
            return indent + "- " + m.group(1) + ":" + m.group(2) + " " + newContent;
        }
        String timeStr = TIME_FORMAT.format(new Date(timestamp > 0 ? timestamp : System.currentTimeMillis()));
        return indent + "- " + timeStr + " " + newContent;
    }

    public static boolean updateEntryContentInFile(
            File journalFile,
            String type,
            String logseqId,
            String oldContent,
            String newContent,
            String status,
            long timestamp) {
        if (journalFile == null || !journalFile.exists()) {
            return false;
        }
        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {

            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(journalFile))) {
                String l;
                while ((l = reader.readLine()) != null) {
                    lines.add(l);
                }
            }

            if (updateEntryContentInLines(lines, type, logseqId, oldContent, newContent, status, timestamp)) {
                raf.setLength(0);
                for (String line : lines) {
                    raf.write((line + "\n").getBytes("UTF-8"));
                }
                return true;
            }
            return false;
        } catch (Exception e) {
            System.err.println("LogseqSync: updateEntryContentInFile failed: " + e.getMessage());
            return false;
        }
    }

    private static String PatternQuote(String s) {
        return java.util.regex.Pattern.quote(s);
    }
}
