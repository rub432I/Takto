package com.takto.launcher.util;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

/**
 * TermuxBridge: Dispatches interactive agy / claude / bash sessions to Termux
 * via com.termux.RUN_COMMAND, and runs lightweight sandboxed shell commands locally.
 */
public class TermuxBridge {

    public static final String TERMUX_PKG = "com.termux";
    public static final String TERMUX_RUN_SERVICE = "com.termux.app.RunCommandService";
    public static final String ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND";
    public static final String PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND";
    public static final String TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash";
    public static final String DEFAULT_WORKDIR = "/data/data/com.termux/files/home/workspace";

    public static boolean isTermuxInstalled(Context context) {
        if (context == null) return false;
        return context.getPackageManager().getLaunchIntentForPackage(TERMUX_PKG) != null;
    }

    public static boolean hasRunCommandPermission(Context context) {
        if (context == null) return false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        return context.checkSelfPermission(PERMISSION_RUN_COMMAND) == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestRunCommandPermission(Activity activity, int requestCode) {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            activity.requestPermissions(new String[]{PERMISSION_RUN_COMMAND}, requestCode);
        }
    }

    public static String shellEscapeSingle(String value) {
        if (value == null) return "''";
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    public static String buildAgentCommand(String rawInput) {
        String trimmed = rawInput != null ? rawInput.trim() : "";
        String prefix = "export PATH=\"$HOME/.local/bin:$PATH\"; ";
        if (trimmed.equals("agy") || trimmed.startsWith("agy ")) {
            String prompt = trimmed.length() > 3 ? trimmed.substring(3).trim() : "";
            return prompt.isEmpty()
                    ? prefix + "agy"
                    : prefix + "agy " + shellEscapeSingle(prompt);
        }
        if (trimmed.equals("claude") || trimmed.startsWith("claude ")) {
            String prompt = trimmed.length() > 6 ? trimmed.substring(6).trim() : "";
            return prompt.isEmpty()
                    ? prefix + "claude"
                    : prefix + "claude " + shellEscapeSingle(prompt);
        }
        if (trimmed.startsWith(">")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed.isEmpty() ? prefix + "exec bash -l" : prefix + trimmed;
    }

    public static boolean launchInTermux(Context context, String shellCommand, boolean background) {
        if (context == null || !isTermuxInstalled(context)) {
            return false;
        }
        try {
            Intent intent = new Intent(ACTION_RUN_COMMAND);
            intent.setComponent(new ComponentName(TERMUX_PKG, TERMUX_RUN_SERVICE));
            intent.putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH);
            intent.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-lc", shellCommand});
            intent.putExtra("com.termux.RUN_COMMAND_WORKDIR", DEFAULT_WORKDIR);
            intent.putExtra("com.termux.RUN_COMMAND_BACKGROUND", background);
            intent.putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean openTermuxApp(Context context) {
        if (context == null) return false;
        Intent launch = context.getPackageManager().getLaunchIntentForPackage(TERMUX_PKG);
        if (launch != null) {
            context.startActivity(launch);
            return true;
        }
        return false;
    }

    public static String runLocalShell(String command) {
        String cmd = command != null ? command.trim() : "";
        if (cmd.startsWith(">")) cmd = cmd.substring(1).trim();
        if (cmd.isEmpty()) return "";
        Process proc = null;
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", cmd);
            pb.redirectErrorStream(true);
            proc = pb.start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line;
                int lines = 0;
                while ((line = br.readLine()) != null && lines < 60) {
                    out.append(line).append('\n');
                    lines++;
                }
            }
            proc.waitFor(5, TimeUnit.SECONDS);
            String res = out.toString().trim();
            return res.isEmpty() ? "(exit " + proc.exitValue() + ")" : res;
        } catch (Exception e) {
            return "error: " + e.getMessage();
        } finally {
            if (proc != null) {
                proc.destroy();
            }
        }
    }
}
