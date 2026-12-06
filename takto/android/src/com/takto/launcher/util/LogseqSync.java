package com.takto.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm", Locale.US);
    private static final DateTimeFormatter FILE_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy_MM_dd", Locale.US);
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
        return LocalDate.now().format(FILE_DATE_FORMATTER) + ".md";
    }

    public static String formatJournalFileName(LocalDate date) {
        LocalDate target = date != null ? date : LocalDate.now();
        return target.format(FILE_DATE_FORMATTER) + ".md";
    }

    public static String formatJournalFileName(long timestamp) {
        LocalDate date = Instant.ofEpochMilli(timestamp > 0 ? timestamp : System.currentTimeMillis())
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
        return date.format(FILE_DATE_FORMATTER) + ".md";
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
        LocalTime time = Instant.ofEpochMilli(timestamp > 0 ? timestamp : System.currentTimeMillis())
                .atZone(ZoneId.systemDefault())
                .toLocalTime();
        String timeStr = time.format(TIME_FORMATTER);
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

    public static boolean updateTaskStatusInLines(List<String> lines, String logseqId, String taskContent, boolean isDone) {
        if (lines == null || lines.isEmpty()) {
            return false;
        }
        String oldPrefix = isDone ? "- TODO " : "- DONE ";
        String newPrefix = isDone ? "- DONE " : "- TODO ";

        if (logseqId != null && !logseqId.trim().isEmpty()) {
            String targetIdLine = "id:: " + logseqId.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line != null && line.trim().equals(targetIdLine)) {
                    for (int p = i - 1; p >= 0; p--) {
                        String parentLine = lines.get(p);
                        if (parentLine == null || parentLine.trim().isEmpty()) {
                            break;
                        }
                        if (parentLine.trim().startsWith("- ")) {
                            if (parentLine.trim().startsWith(oldPrefix)) {
                                lines.set(p, parentLine.replaceFirst(PatternQuote(oldPrefix), newPrefix));
                                return true;
                            }
                            return false;
                        }
                    }
                }
            }
            return false;
        }

        if (taskContent != null && !taskContent.trim().isEmpty()) {
            String exactTarget = oldPrefix + taskContent.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.equals(exactTarget)) {
                    lines.set(i, lines.get(i).replaceFirst(PatternQuote(oldPrefix), newPrefix));
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean updateTaskStatusInFile(File journalFile, String logseqId, String taskContent, boolean isDone) {
        if (journalFile == null || !journalFile.exists()) {
            return false;
        }

        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {

            List<String> lines = readLinesFromOpenFile(journalFile);
            if (updateTaskStatusInLines(lines, logseqId, taskContent, isDone)) {
                return atomicWriteLines(journalFile, lines);
            }
            return false;
        } catch (Exception e) {
            System.err.println("LogseqSync: updateTaskStatusInFile failed: " + e.getMessage());
            return false;
        }
    }

    public static boolean deleteEntryFromLines(List<String> lines, String logseqId, String content) {
        if (lines == null || lines.isEmpty()) {
            return false;
        }

        int removeStart = -1;
        int removeEnd = -1;

        if (logseqId != null && !logseqId.trim().isEmpty()) {
            String targetIdLine = "id:: " + logseqId.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line != null && line.trim().equals(targetIdLine)) {
                    int parentIdx = i;
                    for (int p = i - 1; p >= 0; p--) {
                        String candidate = lines.get(p);
                        if (candidate == null || candidate.trim().isEmpty()) {
                            break;
                        }
                        if (candidate.trim().startsWith("- ")) {
                            parentIdx = p;
                            break;
                        }
                    }
                    int endIdx = parentIdx + 1;
                    while (endIdx < lines.size()) {
                        String next = lines.get(endIdx);
                        if (next == null || next.trim().isEmpty() || next.trim().startsWith("- ")) {
                            break;
                        }
                        endIdx++;
                    }
                    removeStart = parentIdx;
                    removeEnd = endIdx;
                    break;
                }
            }
        } else if (content != null && !content.trim().isEmpty()) {
            String targetBody = content.trim();
            for (int i = 0; i < lines.size(); i++) {
                String current = lines.get(i);
                if (current != null && matchesExactBlockBody(current, targetBody)) {
                    int endIdx = i + 1;
                    while (endIdx < lines.size()) {
                        String next = lines.get(endIdx);
                        if (next == null || next.trim().isEmpty() || next.trim().startsWith("- ")) {
                            break;
                        }
                        endIdx++;
                    }
                    removeStart = i;
                    removeEnd = endIdx;
                    break;
                }
            }
        }

        if (removeStart >= 0 && removeEnd > removeStart) {
            lines.subList(removeStart, removeEnd).clear();
            return true;
        }
        return false;
    }

    private static boolean matchesExactBlockBody(String line, String targetBody) {
        String trimmed = line.trim();
        if (!trimmed.startsWith("- ")) {
            return false;
        }
        String body = trimmed.substring(2).trim();
        if (body.equals(targetBody)) {
            return true;
        }
        if (body.startsWith("TODO ")) {
            return body.substring(5).trim().equals(targetBody);
        }
        if (body.startsWith("DONE ")) {
            return body.substring(5).trim().equals(targetBody);
        }
        if (body.startsWith("#expense ")) {
            return body.substring(9).trim().equals(targetBody);
        }
        Matcher m = JOURNAL_TIME_PATTERN.matcher(body);
        if (m.matches()) {
            return m.group(3).trim().equals(targetBody);
        }
        return false;
    }

    public static boolean deleteEntryFromFile(File journalFile, String logseqId, String content) {
        if (journalFile == null || !journalFile.exists()) {
            return false;
        }

        try (RandomAccessFile raf = new RandomAccessFile(journalFile, "rw");
             FileChannel channel = raf.getChannel();
             FileLock lock = channel.lock()) {

            List<String> lines = readLinesFromOpenFile(journalFile);
            if (deleteEntryFromLines(lines, logseqId, content)) {
                return atomicWriteLines(journalFile, lines);
            }
            return false;
        } catch (Exception e) {
            System.err.println("LogseqSync: deleteEntryFromFile failed: " + e.getMessage());
            return false;
        }
    }

    private static List<String> readLinesFromOpenFile(File journalFile) throws Exception {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(journalFile), "UTF-8"))) {
            String l;
            while ((l = reader.readLine()) != null) {
                lines.add(l);
            }
        }
        return lines;
    }

    private static boolean atomicWriteLines(File journalFile, List<String> lines) {
        File parent = journalFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File tempFile = new File(parent, journalFile.getName() + ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                for (String line : lines) {
                    fos.write((line + "\n").getBytes("UTF-8"));
                }
                fos.flush();
                fos.getFD().sync();
            }
            try {
                Files.move(tempFile.toPath(), journalFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (Exception atomicEx) {
                if (tempFile.renameTo(journalFile)) {
                    return true;
                }
                Files.move(tempFile.toPath(), journalFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return true;
            }
        } catch (Exception e) {
            System.err.println("LogseqSync: atomicWriteLines failed: " + e.getMessage());
            if (tempFile.exists()) {
                tempFile.delete();
            }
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

        LocalDate baseDate = parseJournalDate(fileName);
        boolean isToday = baseDate.equals(LocalDate.now());
        ZoneId zone = ZoneId.systemDefault();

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
            long timestamp = isToday
                    ? System.currentTimeMillis()
                    : baseDate.atTime(12, 0).atZone(zone).toInstant().toEpochMilli();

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
                        timestamp = baseDate.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli();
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

    private static LocalDate parseJournalDate(String fileName) {
        if (fileName != null && fileName.endsWith(".md")) {
            String datePart = fileName.substring(0, fileName.length() - 3);
            try {
                return LocalDate.parse(datePart, FILE_DATE_FORMATTER);
            } catch (Exception ignored) {
            }
        }
        return LocalDate.now();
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
            return false;
        }

        if (oldContent != null && !oldContent.trim().isEmpty()) {
            String targetOld = oldContent.trim();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line != null && matchesExactBlockBody(line, targetOld)) {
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
        LocalTime time = Instant.ofEpochMilli(timestamp > 0 ? timestamp : System.currentTimeMillis())
                .atZone(ZoneId.systemDefault())
                .toLocalTime();
        return indent + "- " + time.format(TIME_FORMATTER) + " " + newContent;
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

            List<String> lines = readLinesFromOpenFile(journalFile);
            if (updateEntryContentInLines(lines, type, logseqId, oldContent, newContent, status, timestamp)) {
                return atomicWriteLines(journalFile, lines);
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
