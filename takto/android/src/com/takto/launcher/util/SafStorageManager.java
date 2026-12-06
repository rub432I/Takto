package com.takto.launcher.util;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * SafStorageManager: Pure native Android Storage Access Framework (SAF) document engine.
 * Reads, appends, and updates Logseq Markdown files under a user-persisted tree URI
 * without requiring AndroidX or DocumentFile libraries.
 */
public class SafStorageManager {

    public static Uri findFile(ContentResolver cr, Uri treeUri, String subDirName, String fileName) {
        try {
            String treeDocId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId);

            Uri parentDirUri = rootDocUri;
            if (subDirName != null && !subDirName.trim().isEmpty()) {
                parentDirUri = findChildDocument(cr, treeUri, rootDocUri, subDirName.trim());
            }
            if (parentDirUri == null) {
                return null;
            }
            return findChildDocument(cr, treeUri, parentDirUri, fileName);
        } catch (Exception e) {
            System.err.println("SafStorageManager: findFile failed for " + fileName + ": " + e.getMessage());
            return null;
        }
    }

    public static Uri findOrCreateFile(ContentResolver cr, Uri treeUri, String subDirName, String fileName) {
        try {
            String treeDocId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId);

            Uri parentDirUri = rootDocUri;
            if (subDirName != null && !subDirName.trim().isEmpty()) {
                parentDirUri = findOrCreateDirectory(cr, treeUri, rootDocUri, subDirName.trim());
            }

            if (parentDirUri == null) {
                return null;
            }

            // Search for existing file
            Uri existingFile = findChildDocument(cr, treeUri, parentDirUri, fileName);
            if (existingFile != null) {
                return existingFile;
            }

            // Create new file
            return DocumentsContract.createDocument(cr, parentDirUri, "text/markdown", fileName);
        } catch (Exception e) {
            System.err.println("SafStorageManager: findOrCreateFile failed for " + fileName + ": " + e.getMessage());
            return null;
        }
    }

    private static Uri findOrCreateDirectory(ContentResolver cr, Uri treeUri, Uri parentDocUri, String dirName) {
        try {
            Uri existing = findChildDocument(cr, treeUri, parentDocUri, dirName);
            if (existing != null) {
                return existing;
            }
            return DocumentsContract.createDocument(cr, parentDocUri, DocumentsContract.Document.MIME_TYPE_DIR, dirName);
        } catch (Exception e) {
            System.err.println("SafStorageManager: findOrCreateDirectory failed for " + dirName + ": " + e.getMessage());
            return null;
        }
    }

    public static Uri findChildDocument(ContentResolver cr, Uri treeUri, Uri parentDocUri, String targetName) {
        String parentDocId = DocumentsContract.getDocumentId(parentDocUri);
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);

        String[] projection = new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
        };

        Cursor cursor = null;
        try {
            cursor = cr.query(childrenUri, projection, null, null, null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    String docId = cursor.getString(0);
                    String name = cursor.getString(1);
                    if (targetName.equalsIgnoreCase(name)) {
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("SafStorageManager: findChildDocument query failed: " + e.getMessage());
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    public static synchronized boolean appendBlock(ContentResolver cr, Uri docUri, String blockText) {
        return appendBlock(cr, null, null, null, docUri, blockText);
    }

    public static synchronized boolean appendBlock(
            ContentResolver cr, Uri treeUri, String subDirName, String fileName, Uri docUri, String blockText) {
        if (cr == null || docUri == null || blockText == null) return false;
        try {
            List<String> lines = readLines(cr, docUri);
            for (String line : blockText.split("\n", -1)) {
                lines.add(line);
            }
            return writeSafe(cr, treeUri, subDirName, fileName, docUri, lines);
        } catch (Exception e) {
            System.err.println("SafStorageManager: appendBlock failed: " + e.getMessage());
            return false;
        }
    }

    public static synchronized boolean updateTaskStatus(ContentResolver cr, Uri docUri, String logseqId, String taskContent, boolean isDone) {
        return updateTaskStatus(cr, null, null, null, docUri, logseqId, taskContent, isDone);
    }

    public static synchronized boolean updateTaskStatus(
            ContentResolver cr, Uri treeUri, String subDirName, String fileName,
            Uri docUri, String logseqId, String taskContent, boolean isDone) {
        if (cr == null || docUri == null) return false;
        try {
            List<String> lines = readLines(cr, docUri);
            if (lines.isEmpty()) return false;
            if (LogseqSync.updateTaskStatusInLines(lines, logseqId, taskContent, isDone)) {
                return writeSafe(cr, treeUri, subDirName, fileName, docUri, lines);
            }
            return false;
        } catch (Exception e) {
            System.err.println("SafStorageManager: updateTaskStatus failed: " + e.getMessage());
            return false;
        }
    }

    public static synchronized boolean updateEntryContent(
            ContentResolver cr,
            Uri docUri,
            String type,
            String logseqId,
            String oldContent,
            String newContent,
            String status,
            long timestamp) {
        return updateEntryContent(cr, null, null, null, docUri, type, logseqId, oldContent, newContent, status, timestamp);
    }

    public static synchronized boolean updateEntryContent(
            ContentResolver cr,
            Uri treeUri,
            String subDirName,
            String fileName,
            Uri docUri,
            String type,
            String logseqId,
            String oldContent,
            String newContent,
            String status,
            long timestamp) {
        if (cr == null || docUri == null) return false;
        try {
            List<String> lines = readLines(cr, docUri);
            if (lines.isEmpty()) return false;
            if (LogseqSync.updateEntryContentInLines(lines, type, logseqId, oldContent, newContent, status, timestamp)) {
                return writeSafe(cr, treeUri, subDirName, fileName, docUri, lines);
            }
            return false;
        } catch (Exception e) {
            System.err.println("SafStorageManager: updateEntryContent failed: " + e.getMessage());
            return false;
        }
    }

    public static synchronized boolean deleteEntry(ContentResolver cr, Uri docUri, String logseqId, String content) {
        return deleteEntry(cr, null, null, null, docUri, logseqId, content);
    }

    public static synchronized boolean deleteEntry(
            ContentResolver cr, Uri treeUri, String subDirName, String fileName,
            Uri docUri, String logseqId, String content) {
        if (cr == null || docUri == null) return false;
        try {
            List<String> lines = readLines(cr, docUri);
            if (lines.isEmpty()) return false;
            if (LogseqSync.deleteEntryFromLines(lines, logseqId, content)) {
                return writeSafe(cr, treeUri, subDirName, fileName, docUri, lines);
            }
            return false;
        } catch (Exception e) {
            System.err.println("SafStorageManager: deleteEntry failed: " + e.getMessage());
            return false;
        }
    }

    public static List<String> readLines(ContentResolver cr, Uri docUri) {
        List<String> list = new ArrayList<>();
        if (cr == null || docUri == null) {
            return list;
        }
        try (InputStream is = cr.openInputStream(docUri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
            String l;
            while ((l = reader.readLine()) != null) {
                list.add(l);
            }
        } catch (Exception e) {
            System.err.println("SafStorageManager: readLines failed: " + e.getMessage());
        }
        return list;
    }

    private static boolean writeSafe(
            ContentResolver cr,
            Uri treeUri,
            String subDirName,
            String fileName,
            Uri targetDocUri,
            List<String> lines) {
        if (treeUri != null && fileName != null && !fileName.trim().isEmpty()) {
            Uri tempUri = null;
            try {
                String treeDocId = DocumentsContract.getTreeDocumentId(treeUri);
                Uri parentDirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId);
                if (subDirName != null && !subDirName.trim().isEmpty()) {
                    parentDirUri = findOrCreateDirectory(cr, treeUri, parentDirUri, subDirName.trim());
                }
                if (parentDirUri != null) {
                    String tempName = fileName + ".tmp";
                    Uri existingTemp = findChildDocument(cr, treeUri, parentDirUri, tempName);
                    if (existingTemp != null) {
                        DocumentsContract.deleteDocument(cr, existingTemp);
                    }
                    tempUri = DocumentsContract.createDocument(cr, parentDirUri, "text/markdown", tempName);
                    if (tempUri != null && writeAllLines(cr, tempUri, lines)) {
                        if (targetDocUri != null) {
                            DocumentsContract.deleteDocument(cr, targetDocUri);
                        }
                        Uri renamed = DocumentsContract.renameDocument(cr, tempUri, fileName);
                        if (renamed != null) {
                            return true;
                        }
                    }
                }
            } catch (Exception ignored) {
                if (tempUri != null) {
                    try {
                        DocumentsContract.deleteDocument(cr, tempUri);
                    } catch (Exception ignored2) {
                    }
                }
            }
        }
        return writeAllLines(cr, targetDocUri, lines);
    }

    private static boolean writeAllLines(ContentResolver cr, Uri docUri, List<String> lines) {
        try (OutputStream os = cr.openOutputStream(docUri, "wt")) {
            if (os == null) return false;
            for (String l : lines) {
                os.write((l + "\n").getBytes("UTF-8"));
            }
            os.flush();
            return true;
        } catch (Exception e) {
            System.err.println("SafStorageManager: writeAllLines failed: " + e.getMessage());
            return false;
        }
    }
}
