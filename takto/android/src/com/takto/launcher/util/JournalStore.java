package com.takto.launcher.util;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.util.List;

/**
 * JournalStore: Unified storage abstraction over direct File I/O and Android SAF.
 */
public interface JournalStore {

    boolean append(String fileName, String type, String content, String status, long timestamp, String logseqId);

    boolean updateTaskStatus(String fileName, String logseqId, String content, boolean isDone);

    boolean updateContent(String fileName, String type, String logseqId, String oldContent, String newContent, String status, long timestamp);

    boolean delete(String fileName, String logseqId, String content);

    List<String> readLines(String fileName);

    static JournalStore forContext(Context context) {
        Uri treeUri = LogseqSync.getPersistedSafUri(context);
        if (treeUri != null) {
            return new SafJournalStore(context.getContentResolver(), treeUri);
        }
        return new FileJournalStore(LogseqSync.getJournalsDirectory(context));
    }

    class FileJournalStore implements JournalStore {
        private final File journalsDir;

        public FileJournalStore(File journalsDir) {
            this.journalsDir = journalsDir;
        }

        @Override
        public boolean append(String fileName, String type, String content, String status, long timestamp, String logseqId) {
            return LogseqSync.appendEntryToFile(new File(journalsDir, fileName), type, content, status, timestamp, logseqId);
        }

        @Override
        public boolean updateTaskStatus(String fileName, String logseqId, String content, boolean isDone) {
            return LogseqSync.updateTaskStatusInFile(new File(journalsDir, fileName), logseqId, content, isDone);
        }

        @Override
        public boolean updateContent(String fileName, String type, String logseqId, String oldContent, String newContent, String status, long timestamp) {
            return LogseqSync.updateEntryContentInFile(new File(journalsDir, fileName), type, logseqId, oldContent, newContent, status, timestamp);
        }

        @Override
        public boolean delete(String fileName, String logseqId, String content) {
            return LogseqSync.deleteEntryFromFile(new File(journalsDir, fileName), logseqId, content);
        }

        @Override
        public List<String> readLines(String fileName) {
            return LogseqSync.readLines(new File(journalsDir, fileName));
        }
    }

    class SafJournalStore implements JournalStore {
        private final ContentResolver cr;
        private final Uri treeUri;

        public SafJournalStore(ContentResolver cr, Uri treeUri) {
            this.cr = cr;
            this.treeUri = treeUri;
        }

        @Override
        public boolean append(String fileName, String type, String content, String status, long timestamp, String logseqId) {
            Uri docUri = SafStorageManager.findOrCreateFile(cr, treeUri, "journals", fileName);
            String block = LogseqSync.formatLogseqBlock(type, content, status, timestamp, logseqId);
            return SafStorageManager.appendBlock(cr, treeUri, "journals", fileName, docUri, block);
        }

        @Override
        public boolean updateTaskStatus(String fileName, String logseqId, String content, boolean isDone) {
            Uri docUri = SafStorageManager.findOrCreateFile(cr, treeUri, "journals", fileName);
            return SafStorageManager.updateTaskStatus(cr, treeUri, "journals", fileName, docUri, logseqId, content, isDone);
        }

        @Override
        public boolean updateContent(String fileName, String type, String logseqId, String oldContent, String newContent, String status, long timestamp) {
            Uri docUri = SafStorageManager.findOrCreateFile(cr, treeUri, "journals", fileName);
            return SafStorageManager.updateEntryContent(cr, treeUri, "journals", fileName, docUri, type, logseqId, oldContent, newContent, status, timestamp);
        }

        @Override
        public boolean delete(String fileName, String logseqId, String content) {
            Uri docUri = SafStorageManager.findOrCreateFile(cr, treeUri, "journals", fileName);
            return SafStorageManager.deleteEntry(cr, treeUri, "journals", fileName, docUri, logseqId, content);
        }

        @Override
        public List<String> readLines(String fileName) {
            Uri docUri = SafStorageManager.findFile(cr, treeUri, "journals", fileName);
            return SafStorageManager.readLines(cr, docUri);
        }
    }
}
