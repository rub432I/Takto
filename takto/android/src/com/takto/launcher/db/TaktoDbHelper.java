package com.takto.launcher.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import com.takto.launcher.util.LogseqSync;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takto Local Dual-Write Database Helper
 * Offline-first SQLite persistence with stable Logseq block UUIDs and non-destructive schema migrations.
 */
public class TaktoDbHelper extends SQLiteOpenHelper {

    private static final String DATABASE_NAME = "takto.db";
    private static final int DATABASE_VERSION = 5;

    public static final String TABLE_ENTRIES = "entries";
    public static final String TABLE_RECENT_QUERIES = "recent_queries";
    public static final String TABLE_CONVERSATIONS = "conversations";
    public static final String COL_ID = "id";
    public static final String COL_TYPE = "type";                 // journal, task, expense
    public static final String COL_CONTENT = "content";
    public static final String COL_TIMESTAMP = "timestamp";         // epoch millis
    public static final String COL_STATUS = "status";               // todo, done, logged
    public static final String COL_NUMERIC_VALUE = "numeric_value"; // parsed expense amount
    public static final String COL_LOGSEQ_FILE = "logseq_file";     // journal file name (e.g. 2026_11_23.md)
    public static final String COL_LOGSEQ_ID = "logseq_id";         // stable Logseq block UUID (tasks)
    public static final String COL_SYNCED = "synced";               // 1 = written to Logseq, 0 = pending retry

    private static final Pattern EXPENSE_PATTERN = Pattern.compile("[-+]?\\s*[$€£¥]?\\s*([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)");

    public static class Entry {
        public long id;
        public String type;
        public String content;
        public long timestamp;
        public String status;
        public double numericValue;
        public String logseqFile;
        public String logseqId;

        public Entry(long id, String type, String content, long timestamp, String status, double numericValue, String logseqFile, String logseqId) {
            this.id = id;
            this.type = type;
            this.content = content;
            this.timestamp = timestamp;
            this.status = status;
            this.numericValue = numericValue;
            this.logseqFile = logseqFile;
            this.logseqId = logseqId;
        }

        public boolean isTask() {
            return "task".equalsIgnoreCase(type);
        }

        public boolean isDone() {
            return "done".equalsIgnoreCase(status);
        }
    }

    public static class Stats {
        public int noteCount;
        public int activeTaskCount;
        public int completedTaskCount;
        public double expenseTotal;
        public double weeklyExpenseTotal;
        public double monthlyExpenseTotal;
    }

    private static TaktoDbHelper instance;

    public static synchronized TaktoDbHelper getInstance(Context context) {
        if (instance == null) {
            instance = new TaktoDbHelper(context.getApplicationContext());
        }
        return instance;
    }

    public TaktoDbHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        String createSql = "CREATE TABLE " + TABLE_ENTRIES + " (" +
                COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                COL_TYPE + " TEXT NOT NULL, " +
                COL_CONTENT + " TEXT NOT NULL, " +
                COL_TIMESTAMP + " INTEGER NOT NULL, " +
                COL_STATUS + " TEXT NOT NULL, " +
                COL_NUMERIC_VALUE + " REAL DEFAULT 0, " +
                COL_LOGSEQ_FILE + " TEXT, " +
                COL_LOGSEQ_ID + " TEXT, " +
                COL_SYNCED + " INTEGER DEFAULT 1" +
                ");";
        db.execSQL(createSql);
        createIndexes(db);
    }

    private void createIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_timestamp ON " + TABLE_ENTRIES + " (" + COL_TIMESTAMP + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_type_status ON " + TABLE_ENTRIES + " (" + COL_TYPE + ", " + COL_STATUS + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_logseq_id ON " + TABLE_ENTRIES + " (" + COL_LOGSEQ_ID + ");");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_synced ON " + TABLE_ENTRIES + " (" + COL_SYNCED + ");");
        createAuxTables(db);
    }

    private void createAuxTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_RECENT_QUERIES + " ("
                + "query TEXT PRIMARY KEY, "
                + "ts INTEGER NOT NULL);");
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CONVERSATIONS + " ("
                + "thread_key TEXT PRIMARY KEY, "
                + "pkg TEXT NOT NULL, "
                + "title TEXT NOT NULL, "
                + "last_text TEXT, "
                + "is_group INTEGER DEFAULT 0, "
                + "unread INTEGER DEFAULT 1, "
                + "ts INTEGER NOT NULL);");
        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS entries_fts USING fts4(content, type);");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + TABLE_ENTRIES + " ADD COLUMN " + COL_NUMERIC_VALUE + " REAL DEFAULT 0;");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_timestamp ON " + TABLE_ENTRIES + " (" + COL_TIMESTAMP + ");");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_type_status ON " + TABLE_ENTRIES + " (" + COL_TYPE + ", " + COL_STATUS + ");");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE " + TABLE_ENTRIES + " ADD COLUMN " + COL_LOGSEQ_FILE + " TEXT;");
            db.execSQL("ALTER TABLE " + TABLE_ENTRIES + " ADD COLUMN " + COL_LOGSEQ_ID + " TEXT;");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_logseq_id ON " + TABLE_ENTRIES + " (" + COL_LOGSEQ_ID + ");");
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE " + TABLE_ENTRIES + " ADD COLUMN " + COL_SYNCED + " INTEGER DEFAULT 1;");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_synced ON " + TABLE_ENTRIES + " (" + COL_SYNCED + ");");
            populateLegacyValues(db);
        }
        if (oldVersion < 5) {
            createAuxTables(db);
        }
    }

    private void populateLegacyValues(SQLiteDatabase db) {
        Cursor c = db.query(TABLE_ENTRIES,
                new String[]{COL_ID, COL_TYPE, COL_CONTENT, COL_TIMESTAMP, COL_NUMERIC_VALUE, COL_LOGSEQ_FILE},
                null, null, null, null, null);
        if (c == null) return;
        try {
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String type = c.getString(1);
                String content = c.getString(2);
                long timestamp = c.getLong(3);
                double numVal = c.isNull(4) ? 0.0 : c.getDouble(4);
                String logseqFile = c.getString(5);

                ContentValues cv = new ContentValues();
                if ("expense".equalsIgnoreCase(type) && numVal == 0.0) {
                    double parsed = parseExpenseAmount(content);
                    if (parsed != 0.0) {
                        cv.put(COL_NUMERIC_VALUE, parsed);
                    }
                }
                if (logseqFile == null || logseqFile.trim().isEmpty()) {
                    cv.put(COL_LOGSEQ_FILE, LogseqSync.formatJournalFileName(timestamp));
                }
                if (cv.size() > 0) {
                    db.update(TABLE_ENTRIES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
                }
            }
        } finally {
            c.close();
        }
    }

    public static double parseExpenseAmount(String content) {
        if (content == null || content.trim().isEmpty()) {
            return 0.0;
        }
        try {
            Matcher m = EXPENSE_PATTERN.matcher(content.trim());
            if (m.find()) {
                String match = m.group(0);
                boolean negative = match.contains("-");
                String numStr = match.replaceAll("[-+$€£¥\\s]", "").replace(",", "");
                if (!numStr.isEmpty()) {
                    double val = Double.parseDouble(numStr);
                    return negative ? -val : val;
                }
            }
        } catch (Exception ignored) {
        }
        return 0.0;
    }

    public Entry insertEntry(String type, String content, String status) {
        long timestamp = System.currentTimeMillis();
        String logseqFile = LogseqSync.formatJournalFileName(timestamp);
        String logseqId = "task".equalsIgnoreCase(type) ? UUID.randomUUID().toString() : null;
        double numVal = 0.0;
        if ("expense".equalsIgnoreCase(type)) {
            numVal = parseExpenseAmount(content);
        }

        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_TYPE, type);
        cv.put(COL_CONTENT, content);
        cv.put(COL_TIMESTAMP, timestamp);
        cv.put(COL_STATUS, status);
        cv.put(COL_NUMERIC_VALUE, numVal);
        cv.put(COL_LOGSEQ_FILE, logseqFile);
        cv.put(COL_LOGSEQ_ID, logseqId);
        cv.put(COL_SYNCED, 0);

        long id = db.insert(TABLE_ENTRIES, null, cv);
        return new Entry(id, type, content, timestamp, status, numVal, logseqFile, logseqId);
    }

    public void markEntrySynced(long id) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_SYNCED, 1);
        db.update(TABLE_ENTRIES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
    }

    public List<Entry> getPendingSyncEntries() {
        List<Entry> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_ENTRIES, null,
                COL_SYNCED + " = 0", null, null, null, COL_TIMESTAMP + " ASC");
        if (cursor != null) {
            while (cursor.moveToNext()) {
                list.add(cursorToEntry(cursor));
            }
            cursor.close();
        }
        return list;
    }

    public void toggleTaskStatus(long id, boolean isDone) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_STATUS, isDone ? "done" : "todo");
        db.update(TABLE_ENTRIES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
    }

    public void updateEntryContent(long id, String type, String newContent) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_CONTENT, newContent);
        if ("expense".equalsIgnoreCase(type)) {
            cv.put(COL_NUMERIC_VALUE, parseExpenseAmount(newContent));
        }
        db.update(TABLE_ENTRIES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
    }

    public void deleteEntry(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_ENTRIES, COL_ID + " = ?", new String[]{String.valueOf(id)});
    }

    public Entry getEntry(long id) {
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_ENTRIES, null, COL_ID + " = ?", new String[]{String.valueOf(id)}, null, null, null);
        Entry entry = null;
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                entry = cursorToEntry(cursor);
            }
            cursor.close();
        }
        return entry;
    }

    private Entry cursorToEntry(Cursor cursor) {
        long id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID));
        String type = cursor.getString(cursor.getColumnIndexOrThrow(COL_TYPE));
        String content = cursor.getString(cursor.getColumnIndexOrThrow(COL_CONTENT));
        long timestamp = cursor.getLong(cursor.getColumnIndexOrThrow(COL_TIMESTAMP));
        String status = cursor.getString(cursor.getColumnIndexOrThrow(COL_STATUS));

        double numericValue = 0.0;
        int numIdx = cursor.getColumnIndex(COL_NUMERIC_VALUE);
        if (numIdx != -1 && !cursor.isNull(numIdx)) {
            numericValue = cursor.getDouble(numIdx);
        }

        String logseqFile = null;
        int fileIdx = cursor.getColumnIndex(COL_LOGSEQ_FILE);
        if (fileIdx != -1 && !cursor.isNull(fileIdx)) {
            logseqFile = cursor.getString(fileIdx);
        }

        String logseqId = null;
        int idIdx = cursor.getColumnIndex(COL_LOGSEQ_ID);
        if (idIdx != -1 && !cursor.isNull(idIdx)) {
            logseqId = cursor.getString(idIdx);
        }

        return new Entry(id, type, content, timestamp, status, numericValue, logseqFile, logseqId);
    }

    private long getStartOfDay() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    public List<Entry> getTodayEntries() {
        return getEntriesForDate(LocalDate.now());
    }

    public List<Entry> getEntriesForDate(LocalDate date) {
        List<Entry> list = new ArrayList<>();
        LocalDate target = date != null ? date : LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        long startMillis = target.atStartOfDay(zone).toInstant().toEpochMilli();
        long endMillis = target.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();

        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_ENTRIES, null,
                COL_TIMESTAMP + " >= ? AND " + COL_TIMESTAMP + " < ?",
                new String[]{String.valueOf(startMillis), String.valueOf(endMillis)},
                null, null, COL_TIMESTAMP + " DESC");

        if (cursor != null) {
            while (cursor.moveToNext()) {
                list.add(cursorToEntry(cursor));
            }
            cursor.close();
        }
        return list;
    }

    public List<Entry> searchEntries(String query) {
        List<Entry> list = new ArrayList<>();
        if (query == null || query.trim().isEmpty()) {
            return list;
        }
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_ENTRIES, null,
                COL_CONTENT + " LIKE ?",
                new String[]{"%" + query.trim() + "%"},
                null, null, COL_TIMESTAMP + " DESC", "100");
        if (cursor != null) {
            while (cursor.moveToNext()) {
                list.add(cursorToEntry(cursor));
            }
            cursor.close();
        }
        return list;
    }

    public List<Entry> getActiveTasks() {
        List<Entry> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor cursor = db.query(TABLE_ENTRIES, null,
                COL_TYPE + " = ? AND " + COL_STATUS + " = ?",
                new String[]{"task", "todo"},
                null, null, COL_TIMESTAMP + " DESC");

        if (cursor != null) {
            while (cursor.moveToNext()) {
                list.add(cursorToEntry(cursor));
            }
            cursor.close();
        }
        return list;
    }

    public Stats getTodayStats() {
        Stats stats = new Stats();
        long startOfDay = getStartOfDay();
        String startStr = String.valueOf(startOfDay);
        SQLiteDatabase db = getReadableDatabase();

        Cursor c1 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_ENTRIES + " WHERE " + COL_TIMESTAMP + " >= ? AND " + COL_TYPE + " = 'journal'", new String[]{startStr});
        if (c1 != null) {
            if (c1.moveToFirst()) stats.noteCount = c1.getInt(0);
            c1.close();
        }

        Cursor c2 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_ENTRIES + " WHERE " + COL_TIMESTAMP + " >= ? AND " + COL_TYPE + " = 'task' AND " + COL_STATUS + " = 'todo'", new String[]{startStr});
        if (c2 != null) {
            if (c2.moveToFirst()) stats.activeTaskCount = c2.getInt(0);
            c2.close();
        }

        Cursor c3 = db.rawQuery("SELECT COUNT(*) FROM " + TABLE_ENTRIES + " WHERE " + COL_TIMESTAMP + " >= ? AND " + COL_TYPE + " = 'task' AND " + COL_STATUS + " = 'done'", new String[]{startStr});
        if (c3 != null) {
            if (c3.moveToFirst()) stats.completedTaskCount = c3.getInt(0);
            c3.close();
        }

        stats.expenseTotal = sumExpensesSince(db, startOfDay);

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();
        long startOfWeek = today.with(DayOfWeek.MONDAY).atStartOfDay(zone).toInstant().toEpochMilli();
        long startOfMonth = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        stats.weeklyExpenseTotal = sumExpensesSince(db, startOfWeek);
        stats.monthlyExpenseTotal = sumExpensesSince(db, startOfMonth);

        return stats;
    }

    private double sumExpensesSince(SQLiteDatabase db, long sinceMillis) {
        Cursor c = db.rawQuery(
                "SELECT SUM(" + COL_NUMERIC_VALUE + ") FROM " + TABLE_ENTRIES
                        + " WHERE " + COL_TIMESTAMP + " >= ? AND " + COL_TYPE + " = 'expense'",
                new String[]{String.valueOf(sinceMillis)});
        double total = 0.0;
        if (c != null) {
            if (c.moveToFirst() && !c.isNull(0)) {
                total = c.getDouble(0);
            }
            c.close();
        }
        return total;
    }

    /**
     * Reconciles parsed Logseq journal entries into SQLite.
     * Inserts newly discovered blocks and updates status/content for existing blocks.
     *
     * @return number of rows inserted or updated
     */
    public int reconcileFromLogseq(String fileName, List<LogseqSync.ParsedEntry> parsedEntries) {
        if (parsedEntries == null || parsedEntries.isEmpty()) {
            return 0;
        }

        int changes = 0;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (LogseqSync.ParsedEntry pe : parsedEntries) {
                Entry existing = findExistingForSync(db, fileName, pe);
                if (existing != null) {
                    boolean statusChanged = "task".equalsIgnoreCase(pe.type)
                            && !pe.status.equalsIgnoreCase(existing.status);
                    boolean contentChanged = pe.logseqId != null
                            && !pe.content.equals(existing.content);
                    if (statusChanged || contentChanged) {
                        ContentValues cv = new ContentValues();
                        cv.put(COL_STATUS, pe.status);
                        cv.put(COL_CONTENT, pe.content);
                        if ("expense".equalsIgnoreCase(pe.type)) {
                            cv.put(COL_NUMERIC_VALUE, parseExpenseAmount(pe.content));
                        }
                        db.update(TABLE_ENTRIES, cv, COL_ID + " = ?",
                                new String[]{String.valueOf(existing.id)});
                        changes++;
                    }
                } else {
                    double numVal = "expense".equalsIgnoreCase(pe.type)
                            ? parseExpenseAmount(pe.content)
                            : 0.0;
                    ContentValues cv = new ContentValues();
                    cv.put(COL_TYPE, pe.type);
                    cv.put(COL_CONTENT, pe.content);
                    cv.put(COL_TIMESTAMP, pe.timestamp);
                    cv.put(COL_STATUS, pe.status);
                    cv.put(COL_NUMERIC_VALUE, numVal);
                    cv.put(COL_LOGSEQ_FILE, fileName);
                    cv.put(COL_LOGSEQ_ID, pe.logseqId);
                    cv.put(COL_SYNCED, 1);
                    db.insert(TABLE_ENTRIES, null, cv);
                    changes++;
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return changes;
    }

    private Entry findExistingForSync(SQLiteDatabase db, String fileName, LogseqSync.ParsedEntry pe) {
        Cursor cursor = null;
        try {
            if (pe.logseqId != null && !pe.logseqId.isEmpty()) {
                cursor = db.query(TABLE_ENTRIES, null,
                        COL_LOGSEQ_ID + " = ?",
                        new String[]{pe.logseqId},
                        null, null, null);
            } else {
                cursor = db.query(TABLE_ENTRIES, null,
                        COL_LOGSEQ_FILE + " = ? AND " + COL_TYPE + " = ? AND " + COL_CONTENT + " = ?",
                        new String[]{fileName, pe.type, pe.content},
                        null, null, null);
            }
            if (cursor != null && cursor.moveToFirst()) {
                return cursorToEntry(cursor);
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private static final Pattern TAG_PATTERN = Pattern.compile("#([A-Za-z0-9_/-]+)");

    public static String extractPrimaryTag(String content) {
        if (content == null || content.trim().isEmpty()) {
            return "untagged";
        }
        Matcher m = TAG_PATTERN.matcher(content);
        while (m.find()) {
            String tag = m.group(1).toLowerCase(Locale.US);
            if (!"expense".equals(tag)) {
                return "#" + tag;
            }
        }
        return "untagged";
    }

    public static String formatCsvRow(long id, long timestamp, String type, String status, double numericValue, String content) {
        String isoTime = Instant.ofEpochMilli(timestamp)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return id + ","
                + csvEscape(isoTime) + ","
                + csvEscape(type) + ","
                + csvEscape(status) + ","
                + String.format(Locale.US, "%.2f", numericValue) + ","
                + csvEscape(content);
    }

    private static String csvEscape(String raw) {
        if (raw == null) return "\"\"";
        String escaped = raw.replace("\"", "\"\"");
        return "\"" + escaped + "\"";
    }

    public List<Map.Entry<String, Double>> getMonthlyExpenseTagBreakdown() {
        ZoneId zone = ZoneId.systemDefault();
        long startOfMonth = LocalDate.now().withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli();
        Map<String, Double> totals = new HashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.rawQuery(
                "SELECT " + COL_CONTENT + ", " + COL_NUMERIC_VALUE + " FROM " + TABLE_ENTRIES
                        + " WHERE " + COL_TIMESTAMP + " >= ? AND " + COL_TYPE + " = 'expense'",
                new String[]{String.valueOf(startOfMonth)});
        if (c != null) {
            try {
                while (c.moveToNext()) {
                    String content = c.getString(0);
                    double val = c.getDouble(1);
                    String tag = extractPrimaryTag(content);
                    Double cur = totals.get(tag);
                    totals.put(tag, (cur == null ? 0.0 : cur) + val);
                }
            } finally {
                c.close();
            }
        }
        List<Map.Entry<String, Double>> sorted = new ArrayList<>();
        for (Map.Entry<String, Double> e : totals.entrySet()) {
            sorted.add(new AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
        }
        Collections.sort(sorted, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());
            }
        });
        return sorted;
    }

    public int exportEntriesToCsv(File outFile) throws Exception {
        int count = 0;
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query(TABLE_ENTRIES, null, null, null, null, null, COL_TIMESTAMP + " DESC");
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(outFile, false))) {
            bw.write("id,timestamp,type,status,amount,content");
            bw.newLine();
            if (c != null) {
                while (c.moveToNext()) {
                    Entry e = cursorToEntry(c);
                    bw.write(formatCsvRow(e.id, e.timestamp, e.type, e.status, e.numericValue, e.content));
                    bw.newLine();
                    count++;
                }
            }
        } finally {
            if (c != null) c.close();
        }
        return count;
    }

    public File exportToDefaultCsv(Context ctx) throws Exception {
        String name = "takto_export_" + LocalDate.now().toString() + ".csv";
        File downloadDir = new File("/storage/emulated/0/Download");
        File targetDir = (downloadDir.exists() && downloadDir.canWrite())
                ? downloadDir
                : (ctx.getExternalFilesDir(null) != null ? ctx.getExternalFilesDir(null) : ctx.getFilesDir());
        if (!targetDir.exists()) {
            targetDir.mkdirs();
        }
        File outFile = new File(targetDir, name);
        exportEntriesToCsv(outFile);
        return outFile;
    }

    public static File getDefaultBackupDir(Context ctx) {
        File downloadDir = new File("/storage/emulated/0/Download/TaktoBackup");
        File parent = new File("/storage/emulated/0/Download");
        if (parent.exists() && parent.canWrite()) {
            if (!downloadDir.exists()) downloadDir.mkdirs();
            return downloadDir;
        }
        File fallback = new File(ctx.getExternalFilesDir(null) != null ? ctx.getExternalFilesDir(null) : ctx.getFilesDir(), "TaktoBackup");
        if (!fallback.exists()) fallback.mkdirs();
        return fallback;
    }

    public void backupDatabaseToFile(Context ctx, File destDbFile) throws Exception {
        close();
        File src = ctx.getDatabasePath(DATABASE_NAME);
        if (!src.exists()) return;
        copyFile(src, destDbFile);
    }

    public boolean restoreDatabaseFromFile(Context ctx, File srcDbFile) throws Exception {
        if (srcDbFile == null || !srcDbFile.exists()) return false;
        close();
        File dest = ctx.getDatabasePath(DATABASE_NAME);
        if (dest.getParentFile() != null && !dest.getParentFile().exists()) {
            dest.getParentFile().mkdirs();
        }
        copyFile(srcDbFile, dest);
        return true;
    }

    private static void copyFile(File src, File dst) throws Exception {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst, false)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
            out.flush();
        }
    }

    public void saveRecentQuery(String query) {
        String q = query != null ? query.trim() : "";
        if (q.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("query", q);
        cv.put("ts", System.currentTimeMillis());
        db.insertWithOnConflict(TABLE_RECENT_QUERIES, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        db.execSQL("DELETE FROM " + TABLE_RECENT_QUERIES + " WHERE query NOT IN ("
                + "SELECT query FROM " + TABLE_RECENT_QUERIES + " ORDER BY ts DESC LIMIT 20)");
    }

    public List<String> getRecentQueries() {
        List<String> list = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT query FROM " + TABLE_RECENT_QUERIES + " ORDER BY ts DESC LIMIT 20", null)) {
            if (c != null) {
                while (c.moveToNext()) list.add(c.getString(0));
            }
        }
        return list;
    }

    public void upsertConversation(String threadKey, String pkg, String title, String lastText, boolean isGroup, long ts) {
        if (threadKey == null || pkg == null) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("thread_key", threadKey);
        cv.put("pkg", pkg);
        cv.put("title", title != null ? title : pkg);
        cv.put("last_text", lastText != null ? lastText : "");
        cv.put("is_group", isGroup ? 1 : 0);
        cv.put("unread", 1);
        cv.put("ts", ts);
        db.insertWithOnConflict(TABLE_CONVERSATIONS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        db.execSQL("DELETE FROM " + TABLE_CONVERSATIONS + " WHERE thread_key NOT IN ("
                + "SELECT thread_key FROM " + TABLE_CONVERSATIONS + " ORDER BY ts DESC LIMIT 100)");
    }

    public void clearAllConversations() {
        getWritableDatabase().delete(TABLE_CONVERSATIONS, null, null);
    }
}
