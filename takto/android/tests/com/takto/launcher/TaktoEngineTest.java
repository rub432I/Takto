package com.takto.launcher;

import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.ui.TaktoPager;
import com.takto.launcher.util.IconPackManager;
import com.takto.launcher.util.LogseqSync;
import com.takto.launcher.util.MathEvaluator;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.TermuxBridge;
import com.takto.launcher.util.UnitConverter;
import com.takto.launcher.util.WeatherService;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/**
 * TaktoEngineTest: Deterministic test suite for production launcher logic.
 * Tests offline math parsing, expense extraction, prefix routing,
 * and calls the REAL production LogseqSync file synchronization methods.
 */
public class TaktoEngineTest {

    private static int testsRun = 0;
    private static int testsPassed = 0;

    public static void main(String[] args) {
        System.out.println("Running Takto Engine Deterministic Test Suite...");

        testMathEvaluator();
        testMathDetection();
        testExpenseParser();
        testLogseqFormatting();
        testProductionLogseqSyncDirectly();
        testMultiDayAndSubstringDisambiguation();
        testJournalParsingAndReadLines();
        testEntryContentEditing();
        testIdOnlyDeleteAndExactBodyFallback();
        testPagerTargetCalculation();
        testUnitConverter();
        testBudgetFormatting();
        testTagAndCsvHelpers();
        testTermuxBridge();
        testDtgAndWorldClock();
        testWeatherFormatting();
        testIconPackParsing();

        System.out.println("=================================================================");
        System.out.println("TEST RESULTS: " + testsPassed + " / " + testsRun + " PASSED (0 FAILURES)");
        System.out.println("=================================================================");
    }

    private static void assertEquals(String expected, String actual, String testName) {
        testsRun++;
        if (expected == null && actual == null) {
            testsPassed++;
            return;
        }
        if (expected != null && expected.equals(actual)) {
            testsPassed++;
        } else {
            System.err.println("FAILED: " + testName + " | Expected: '" + expected + "', Got: '" + actual + "'");
            throw new RuntimeException("Assertion failure in " + testName);
        }
    }

    private static void assertEquals(double expected, double actual, double delta, String testName) {
        testsRun++;
        if (Math.abs(expected - actual) <= delta) {
            testsPassed++;
        } else {
            System.err.println("FAILED: " + testName + " | Expected: " + expected + ", Got: " + actual);
            throw new RuntimeException("Assertion failure in " + testName);
        }
    }

    private static void assertTrue(boolean condition, String testName) {
        testsRun++;
        if (condition) {
            testsPassed++;
        } else {
            System.err.println("FAILED: " + testName + " | Expected true, Got false");
            throw new RuntimeException("Assertion failure in " + testName);
        }
    }

    private static void assertFalse(boolean condition, String testName) {
        testsRun++;
        if (!condition) {
            testsPassed++;
        } else {
            System.err.println("FAILED: " + testName + " | Expected false, Got true");
            throw new RuntimeException("Assertion failure in " + testName);
        }
    }

    private static void testMathEvaluator() {
        assertEquals("4", MathEvaluator.evaluate("2 + 2"), "Math: 2 + 2");
        assertEquals("14", MathEvaluator.evaluate("2 + 3 * 4"), "Math: Precedence");
        assertEquals("20", MathEvaluator.evaluate("(2 + 3) * 4"), "Math: Parentheses");
        assertEquals("10", MathEvaluator.evaluate("((2 + 3) * (4 - 2))"), "Math: Nested parentheses");
        assertEquals("2.5", MathEvaluator.evaluate("10 / 4"), "Math: Decimals");
        assertEquals("256", MathEvaluator.evaluate("2 ^ 8"), "Math: Exponentiation");
        assertEquals("3", MathEvaluator.evaluate("15 % 4"), "Math: Modulo");
        assertEquals("2400", MathEvaluator.evaluate("1,200 * 2"), "Math: Thousands comma");
        assertEquals("5", MathEvaluator.evaluate("-5 + 10"), "Math: Unary minus");
        assertEquals(null, MathEvaluator.evaluate("10 / 0"), "Math: Division by zero");
    }

    private static void testMathDetection() {
        assertTrue(MathEvaluator.isPotentialMath("2+2"), "Detect: 2+2");
        assertTrue(MathEvaluator.isPotentialMath("25 * 40 + 12"), "Detect: Expression");
        assertTrue(MathEvaluator.isPotentialMath("(100 - 20) / 4"), "Detect: Grouping");
        assertTrue(MathEvaluator.isPotentialMath("1,200 + 50"), "Detect: With commas");

        assertFalse(MathEvaluator.isPotentialMath(""), "Reject: Empty string");
        assertFalse(MathEvaluator.isPotentialMath(null), "Reject: Null");
        assertFalse(MathEvaluator.isPotentialMath("1234"), "Reject: Plain number");
        assertFalse(MathEvaluator.isPotentialMath("instagram"), "Reject: App name");
        assertFalse(MathEvaluator.isPotentialMath("j my note"), "Reject: Journal prefix");
        assertFalse(MathEvaluator.isPotentialMath("t buy groceries"), "Reject: Task prefix");
        assertFalse(MathEvaluator.isPotentialMath("$ 50 lunch"), "Reject: Expense prefix");
    }

    private static void testExpenseParser() {
        assertEquals(1200.0, TaktoDbHelper.parseExpenseAmount("$ 1,200 rent"), 0.001, "Expense: $ 1,200 rent");
        assertEquals(15.50, TaktoDbHelper.parseExpenseAmount("$15.50 lunch"), 0.001, "Expense: $15.50 lunch");
        assertEquals(50.0, TaktoDbHelper.parseExpenseAmount("50 groceries"), 0.001, "Expense: 50 groceries");
        assertEquals(-30.0, TaktoDbHelper.parseExpenseAmount("-$30 refund"), 0.001, "Expense: -$30 refund");
        assertEquals(0.0, TaktoDbHelper.parseExpenseAmount("invalid text"), 0.001, "Expense: Invalid text");
    }

    private static void testLogseqFormatting() {
        String block = LogseqSync.formatLogseqBlock("task", "buy milk", "todo", 0, "uuid-123");
        assertTrue(block.contains("- TODO buy milk"), "Logseq: Header TODO");
        assertTrue(block.contains("id:: uuid-123"), "Logseq: Block id property");

        String expBlock = LogseqSync.formatLogseqBlock("expense", "50 coffee", "logged", 0, null);
        assertTrue(expBlock.startsWith("- #expense 50 coffee"), "Logseq: Expense format");
    }

    private static void testProductionLogseqSyncDirectly() {
        try {
            File tempFile = File.createTempFile("takto_prod_test", ".md");
            tempFile.deleteOnExit();

            // 1. Call REAL production appendEntryToFile
            boolean app1 = LogseqSync.appendEntryToFile(tempFile, "journal", "Morning reflection", "logged", System.currentTimeMillis(), "id-j1");
            boolean app2 = LogseqSync.appendEntryToFile(tempFile, "task", "Submit tax documents", "todo", System.currentTimeMillis(), "id-t1");
            boolean app3 = LogseqSync.appendEntryToFile(tempFile, "expense", "45 dinner", "logged", System.currentTimeMillis(), "id-e1");

            assertTrue(app1, "ProdSync: append journal");
            assertTrue(app2, "ProdSync: append task");
            assertTrue(app3, "ProdSync: append expense");

            List<String> lines = readLines(tempFile);
            assertTrue(lines.size() >= 5, "ProdSync: Lines written including id properties");

            // 2. Call REAL production updateTaskStatusInFile
            boolean updated = LogseqSync.updateTaskStatusInFile(tempFile, "id-t1", "Submit tax documents", true);
            assertTrue(updated, "ProdSync: Update task to DONE via logseqId");

            lines = readLines(tempFile);
            boolean foundDone = false;
            boolean foundOldTodo = false;
            for (String l : lines) {
                if (l.contains("- DONE Submit tax documents")) foundDone = true;
                if (l.contains("- TODO Submit tax documents")) foundOldTodo = true;
            }
            assertTrue(foundDone, "ProdSync: - DONE present in file");
            assertFalse(foundOldTodo, "ProdSync: - TODO replaced");

            // 3. Call REAL production deleteEntryFromFile
            boolean deleted = LogseqSync.deleteEntryFromFile(tempFile, "id-e1", "45 dinner");
            assertTrue(deleted, "ProdSync: Delete expense entry via logseqId");

            lines = readLines(tempFile);
            for (String l : lines) {
                assertFalse(l.contains("45 dinner"), "ProdSync: Expense line removed from file");
                assertFalse(l.contains("id-e1"), "ProdSync: Expense block id property removed");
            }

            tempFile.delete();
        } catch (Exception e) {
            throw new RuntimeException("Production LogseqSync test failed", e);
        }
    }

    private static void testMultiDayAndSubstringDisambiguation() {
        try {
            File fileDay1 = File.createTempFile("takto_day1", ".md");
            File fileDay2 = File.createTempFile("takto_day2", ".md");
            fileDay1.deleteOnExit();
            fileDay2.deleteOnExit();

            // Yesterday's task
            LogseqSync.appendEntryToFile(fileDay1, "task", "Prepare slides", "todo", 1000, "uuid-yesterday");

            // Today's similar tasks: "buy milk" and "buy milk and eggs"
            LogseqSync.appendEntryToFile(fileDay2, "task", "buy milk", "todo", 2000, "uuid-milk");
            LogseqSync.appendEntryToFile(fileDay2, "task", "buy milk and eggs", "todo", 3000, "uuid-milk-eggs");

            // Toggle yesterday's task using its file and id
            boolean updatedPast = LogseqSync.updateTaskStatusInFile(fileDay1, "uuid-yesterday", "Prepare slides", true);
            assertTrue(updatedPast, "MultiDay: Update past day task");

            List<String> day1Lines = readLines(fileDay1);
            boolean day1Done = false;
            for (String l : day1Lines) {
                if (l.contains("- DONE Prepare slides")) day1Done = true;
            }
            assertTrue(day1Done, "MultiDay: Yesterday file updated to - DONE");

            // Toggle "buy milk" in today's file: MUST NOT flip "buy milk and eggs"
            boolean milkUpdated = LogseqSync.updateTaskStatusInFile(fileDay2, "uuid-milk", "buy milk", true);
            assertTrue(milkUpdated, "Disambig: Update buy milk");

            List<String> day2Lines = readLines(fileDay2);
            boolean foundMilkDone = false;
            boolean foundEggsStillTodo = false;
            for (String l : day2Lines) {
                if (l.contains("- DONE buy milk") && !l.contains("eggs")) foundMilkDone = true;
                if (l.contains("- TODO buy milk and eggs")) foundEggsStillTodo = true;
            }
            assertTrue(foundMilkDone, "Disambig: 'buy milk' is DONE");
            assertTrue(foundEggsStillTodo, "Disambig: 'buy milk and eggs' remains TODO");

            fileDay1.delete();
            fileDay2.delete();
        } catch (Exception e) {
            throw new RuntimeException("Multi-day and disambiguation test failed", e);
        }
    }

    private static void testJournalParsingAndReadLines() {
        try {
            File tmpJournal = File.createTempFile("2026_12_06", ".md");
            LogseqSync.appendEntryToFile(tmpJournal, "task", "ship bidirectional sync", "todo", 0, "uuid-sync-1");
            LogseqSync.appendEntryToFile(tmpJournal, "task", "old completed task", "done", 0, "uuid-sync-2");
            LogseqSync.appendEntryToFile(tmpJournal, "expense", "$18.50 ramen", "logged", 0, "uuid-sync-3");
            LogseqSync.appendEntryToFile(tmpJournal, "journal", "called Alice", "logged", 0, "uuid-sync-4");

            List<String> fileLines = LogseqSync.readLines(tmpJournal);
            assertTrue(fileLines.size() >= 8, "ReadLines: read appended blocks from file");

            // Also append an external Logseq block without id:: and a multi-property block
            fileLines.add("- TODO external task without id");
            fileLines.add("");
            fileLines.add("  - DONE indented task with extra prop");
            fileLines.add("    collapsed:: true");
            fileLines.add("    id:: uuid-sync-5");
            fileLines.add("- 09:45 morning standup");

            List<LogseqSync.ParsedEntry> parsed = LogseqSync.parseJournalLines("2026_12_06.md", fileLines);
            assertEquals("7", String.valueOf(parsed.size()), "ParseJournal: parsed 7 entries");

            assertEquals("task", parsed.get(0).type, "ParseJournal[0]: type");
            assertEquals("todo", parsed.get(0).status, "ParseJournal[0]: status");
            assertEquals("ship bidirectional sync", parsed.get(0).content, "ParseJournal[0]: content");
            assertEquals("uuid-sync-1", parsed.get(0).logseqId, "ParseJournal[0]: id");

            assertEquals("done", parsed.get(1).status, "ParseJournal[1]: done status");
            assertEquals("uuid-sync-2", parsed.get(1).logseqId, "ParseJournal[1]: id");

            assertEquals("expense", parsed.get(2).type, "ParseJournal[2]: expense type");
            assertEquals("$18.50 ramen", parsed.get(2).content, "ParseJournal[2]: expense content");
            assertEquals("uuid-sync-3", parsed.get(2).logseqId, "ParseJournal[2]: id");

            assertEquals("journal", parsed.get(3).type, "ParseJournal[3]: journal type");
            assertEquals("called Alice", parsed.get(3).content, "ParseJournal[3]: journal content");
            assertEquals("uuid-sync-4", parsed.get(3).logseqId, "ParseJournal[3]: id");

            assertEquals("task", parsed.get(4).type, "ParseJournal[4]: external task type");
            assertEquals("external task without id", parsed.get(4).content, "ParseJournal[4]: external content");
            assertEquals(null, parsed.get(4).logseqId, "ParseJournal[4]: null id");

            assertEquals("done", parsed.get(5).status, "ParseJournal[5]: multi-prop done");
            assertEquals("uuid-sync-5", parsed.get(5).logseqId, "ParseJournal[5]: multi-prop id");

            assertEquals("journal", parsed.get(6).type, "ParseJournal[6]: timed note type");
            assertEquals("morning standup", parsed.get(6).content, "ParseJournal[6]: timed note content");

            tmpJournal.delete();
        } catch (Exception e) {
            throw new RuntimeException("Journal parsing and readLines test failed", e);
        }
    }

    private static void testEntryContentEditing() {
        try {
            File tmpJournal = File.createTempFile("2026_12_06_edit", ".md");
            long ts = 1796515200000L; // deterministic timestamp
            LogseqSync.appendEntryToFile(tmpJournal, "task", "buy milk", "todo", ts, "uuid-edit-1");
            LogseqSync.appendEntryToFile(tmpJournal, "task", "buy milk and eggs", "todo", ts, "uuid-edit-2");
            LogseqSync.appendEntryToFile(tmpJournal, "expense", "$12 coffee", "logged", ts, "uuid-edit-3");
            LogseqSync.appendEntryToFile(tmpJournal, "journal", "initial note", "logged", ts, "uuid-edit-4");

            boolean taskEdited = LogseqSync.updateEntryContentInFile(
                    tmpJournal, "task", "uuid-edit-1", "buy milk", "buy oat milk", "todo", ts);
            assertTrue(taskEdited, "Edit: task updated by id::");

            boolean expEdited = LogseqSync.updateEntryContentInFile(
                    tmpJournal, "expense", "uuid-edit-3", "$12 coffee", "$15 matcha", "logged", ts);
            assertTrue(expEdited, "Edit: expense updated by id::");

            boolean noteEdited = LogseqSync.updateEntryContentInFile(
                    tmpJournal, "journal", "uuid-edit-4", "initial note", "revised note", "logged", ts);
            assertTrue(noteEdited, "Edit: journal note updated by id::");

            List<LogseqSync.ParsedEntry> parsed = LogseqSync.parseJournalLines(
                    "2026_12_06.md", LogseqSync.readLines(tmpJournal));
            assertEquals("4", String.valueOf(parsed.size()), "Edit: still 4 entries");
            assertEquals("buy oat milk", parsed.get(0).content, "Edit: task 1 updated");
            assertEquals("buy milk and eggs", parsed.get(1).content, "Edit: task 2 untouched");
            assertEquals("$15 matcha", parsed.get(2).content, "Edit: expense updated");
            assertEquals("revised note", parsed.get(3).content, "Edit: journal note updated");

            tmpJournal.delete();
        } catch (Exception e) {
            throw new RuntimeException("Entry content editing test failed", e);
        }
    }

    private static void testIdOnlyDeleteAndExactBodyFallback() {
        try {
            File tmp = File.createTempFile("2026_12_06_del", ".md");
            long ts = 1796515200000L;
            LogseqSync.appendEntryToFile(tmp, "task", "buy milk", "todo", ts, "uuid-milk-1");
            LogseqSync.appendEntryToFile(tmp, "task", "buy milk and eggs", "todo", ts, "uuid-milk-2");
            LogseqSync.appendEntryToFile(tmp, "journal", "buy milk", "logged", ts, null);

            // Note without id:: should not emit id:: clutter
            String noteBlock = LogseqSync.formatLogseqBlock("journal", "clean note", "logged", ts, null);
            assertFalse(noteBlock.contains("id::"), "Format: no id:: when logseqId is null");

            // Delete task 1 by ID -> must NOT delete task 2 or journal note containing "buy milk"
            boolean deletedById = LogseqSync.deleteEntryFromFile(tmp, "uuid-milk-1", "buy milk");
            assertTrue(deletedById, "IdDelete: deleted uuid-milk-1");

            List<LogseqSync.ParsedEntry> afterIdDelete = LogseqSync.parseJournalLines(
                    "2026_12_06.md", LogseqSync.readLines(tmp));
            assertEquals("2", String.valueOf(afterIdDelete.size()), "IdDelete: 2 entries remain");
            assertEquals("buy milk and eggs", afterIdDelete.get(0).content, "IdDelete: 'buy milk and eggs' preserved");
            assertEquals("buy milk", afterIdDelete.get(1).content, "IdDelete: journal 'buy milk' preserved");

            // Legacy delete (null id) -> must match exact body ("buy milk"), NOT "buy milk and eggs"
            boolean deletedLegacy = LogseqSync.deleteEntryFromFile(tmp, null, "buy milk");
            assertTrue(deletedLegacy, "LegacyDelete: deleted exact body 'buy milk'");

            List<LogseqSync.ParsedEntry> afterLegacyDelete = LogseqSync.parseJournalLines(
                    "2026_12_06.md", LogseqSync.readLines(tmp));
            assertEquals("1", String.valueOf(afterLegacyDelete.size()), "LegacyDelete: 1 entry remains");
            assertEquals("buy milk and eggs", afterLegacyDelete.get(0).content, "LegacyDelete: 'buy milk and eggs' preserved");

            tmp.delete();
        } catch (Exception e) {
            throw new RuntimeException("ID-only delete test failed", e);
        }
    }

    private static void testPagerTargetCalculation() {
        assertEquals("0", String.valueOf(TaktoPager.computeTargetPage(1, 3, 1080, 1080, 900f, 400)), "Pager: fling right -> page 0");
        assertEquals("2", String.valueOf(TaktoPager.computeTargetPage(1, 3, 1080, 1080, -900f, 400)), "Pager: fling left -> page 2");
        assertEquals("0", String.valueOf(TaktoPager.computeTargetPage(0, 3, 0, 1080, 900f, 400)), "Pager: clamp at 0");
        assertEquals("2", String.valueOf(TaktoPager.computeTargetPage(2, 3, 2160, 1080, -900f, 400)), "Pager: clamp at max");
        assertEquals("2", String.valueOf(TaktoPager.computeTargetPage(1, 3, 1700, 1080, 0f, 400)), "Pager: midpoint snap to 2");
        assertEquals("1", String.valueOf(TaktoPager.computeTargetPage(1, 3, 1400, 1080, 0f, 400)), "Pager: midpoint snap stays 1");
        assertEquals("1", String.valueOf(TaktoPager.computeTargetPage(1, 3, 500, 0, 0f, 400)), "Pager: zero width safe");
    }

    private static void testUnitConverter() {
        assertEquals("6.2137 mi", UnitConverter.convert(10, "km_mi"), "Unit: km -> mi");
        assertEquals("10 km", UnitConverter.convert(6.21371, "mi_km"), "Unit: mi -> km");
        assertEquals("22.0462 lb", UnitConverter.convert(10, "kg_lb"), "Unit: kg -> lb");
        assertEquals("10 kg", UnitConverter.convert(22.0462, "lb_kg"), "Unit: lb -> kg");
        assertEquals("212 °F", UnitConverter.convert(100, "c_f"), "Unit: C -> F");
        assertEquals("0 °C", UnitConverter.convert(32, "f_c"), "Unit: F -> C");
        assertEquals("10 in", UnitConverter.convert(25.4, "cm_in"), "Unit: cm -> in");
        assertEquals("25.4 cm", UnitConverter.convert(10, "in_cm"), "Unit: in -> cm");
    }

    private static void testBudgetFormatting() {
        assertEquals("WEEK: $12.50  //  MONTH: $45.00",
                TaktoPrefs.formatExpenseBreakdown(12.5, 45.0, 0.0),
                "Budget: no budget set");
        assertEquals("WEEK: $20.00  //  MONTH: $250.00 / $500 (50%)",
                TaktoPrefs.formatExpenseBreakdown(20.0, 250.0, 500.0),
                "Budget: half used");
        assertEquals("WEEK: $50.00  //  MONTH: $600.00 / $500 (120%)",
                TaktoPrefs.formatExpenseBreakdown(50.0, 600.0, 500.0),
                "Budget: over budget");
    }

    private static void testTagAndCsvHelpers() {
        assertEquals("#food", TaktoDbHelper.extractPrimaryTag("12.50 #food lunch"), "Tag: extract #food");
        assertEquals("#travel", TaktoDbHelper.extractPrimaryTag("#expense 40 #Travel bus"), "Tag: skip #expense, lowercase");
        assertEquals("untagged", TaktoDbHelper.extractPrimaryTag("15 coffee"), "Tag: untagged fallback");

        String csv = TaktoDbHelper.formatCsvRow(7L, 1700000000000L, "expense", "logged", 12.5, "Coffee, \"latte\"");
        boolean hasEscaped = csv.contains("\"12.50\"") || csv.contains(",12.50,\"Coffee, \"\"latte\"\"\"");
        assertEquals("true", String.valueOf(csv.startsWith("7,") && csv.endsWith(",12.50,\"Coffee, \"\"latte\"\"\"")), "CSV: row escaping");
    }

    private static void testTermuxBridge() {
        assertEquals("export PATH=\"$HOME/.local/bin:$PATH\"; agy",
                TermuxBridge.buildAgentCommand("agy"),
                "Termux: agy bare");
        assertEquals("export PATH=\"$HOME/.local/bin:$PATH\"; agy 'fix bug'",
                TermuxBridge.buildAgentCommand("agy fix bug"),
                "Termux: agy with prompt");
        assertEquals("export PATH=\"$HOME/.local/bin:$PATH\"; claude 'it'\"'\"'s ok'",
                TermuxBridge.buildAgentCommand("claude it's ok"),
                "Termux: claude single-quote escape");
        assertEquals("export PATH=\"$HOME/.local/bin:$PATH\"; ls -la",
                TermuxBridge.buildAgentCommand("> ls -la"),
                "Termux: strip > prefix");
        assertEquals("export PATH=\"$HOME/.local/bin:$PATH\"; echo 'hi' \"there\"",
                TermuxBridge.buildAgentCommand("> echo 'hi' \"there\""),
                "Termux: preserve quoted args after >");
    }

    private static void testDtgAndWorldClock() {
        // 2026-12-18T05:32:45Z
        long ts = java.time.Instant.parse("2026-12-18T05:32:45Z").toEpochMilli();
        assertEquals("18053245Z DEC 26",
                TaktoPrefs.formatMilitaryDtg(ts, java.time.ZoneId.of("UTC")),
                "DTG: UTC Zulu format with seconds");
        assertEquals("18113245F DEC 26",
                TaktoPrefs.formatMilitaryDtg(ts, java.time.ZoneId.of("Asia/Dhaka")),
                "DTG: UTC+6 Foxtrot format with seconds");
        assertEquals("K",
                TaktoPrefs.getNatoTimeZoneLetter(java.time.ZoneId.of("UTC+10"), java.time.Instant.ofEpochMilli(ts)),
                "DTG: UTC+10 skips J -> K");
        assertEquals("Y",
                TaktoPrefs.getNatoTimeZoneLetter(java.time.ZoneId.of("UTC-12"), java.time.Instant.ofEpochMilli(ts)),
                "DTG: UTC-12 -> Y");

        List<String> zones = java.util.Arrays.asList("UTC", "Asia/Tokyo");
        assertEquals("UTC 05:32  ·  TYO 14:32",
                TaktoPrefs.formatWorldClocks(ts, zones),
                "WorldClock: UTC and TYO");
    }

    private static void testWeatherFormatting() {
        assertEquals("Clear", WeatherService.weatherCodeToLabel(0), "Weather: code 0 Clear");
        assertEquals("Rain", WeatherService.weatherCodeToLabel(63), "Weather: code 63 Rain");
        assertEquals("Good", WeatherService.aqiCategory(38), "AQI: 38 Good");
        assertEquals("Mod", WeatherService.aqiCategory(85), "AQI: 85 Mod");
        WeatherService.WeatherData sample = new WeatherService.WeatherData(
                "Dhaka", 26.4, 27.0, 62, 11.2, 0, 44, 12.1, 6.5, "2026-12-18T06:35", "2026-12-18T17:15", 1000L);
        assertEquals("26°C · Clear", WeatherService.formatHeroPrimary(sample), "Weather: hero primary");
        assertEquals("AQI 44 (Good) · HUM 62% · 11 km/h", WeatherService.formatHeroMeta(sample), "Weather: hero meta");
    }

    private static void testIconPackParsing() {
        assertEquals("com.whatsapp",
                IconPackManager.extractPackageFromComponent("ComponentInfo{com.whatsapp/com.whatsapp.Main}"),
                "IconPack: extract package from ComponentInfo");
        assertEquals("null",
                String.valueOf(IconPackManager.extractPackageFromComponent("invalid")),
                "IconPack: invalid component returns null");
    }

    private static List<String> readLines(File file) throws Exception {
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String l;
            while ((l = reader.readLine()) != null) {
                lines.add(l);
            }
        }
        return lines;
    }
}
