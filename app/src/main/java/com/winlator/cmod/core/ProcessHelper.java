package com.winlator.cmod.core;

import android.os.Process;
import android.util.Log;

import com.winlator.cmod.BuildConfig;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public abstract class ProcessHelper {
    private static final String TAG = "ProcessHelper";
    public static final boolean PRINT_DEBUG = BuildConfig.DEBUG;
    private static final ArrayList<Callback<String>> debugCallbacks = new ArrayList<>();
    // Capture only bounded child output for tracked launches and publish it only on failure.
    private static final int MAX_FAILURE_OUTPUT_LINES = 80;
    private static final int MAX_FAILURE_OUTPUT_LINE_LENGTH = 1200;
    private static final Deque<String> failureOutput = new ArrayDeque<>();
    private static final Object failureOutputLock = new Object();
    private static final byte SIGCONT = 18;
    private static final byte SIGSTOP = 19;
    private static final byte SIGTERM = 15;
    private static final byte SIGKILL = 9;

    public static void suspendProcess(int pid) {
        Process.sendSignal(pid, SIGSTOP);
        debugLog("Process suspended with pid: " + pid);
    }

    public static void resumeProcess(int pid) {
        Process.sendSignal(pid, SIGCONT);
        debugLog("Process resumed with pid: " + pid);
    }

    public static void terminateProcess(int pid) {
        Process.sendSignal(pid, SIGTERM);
        debugLog("Process terminated with pid: " + pid);
    }

    public static void killProcess(int pid) {
        Process.sendSignal(pid, SIGKILL);
        debugLog("Process killed with pid: " + pid);
    }

    public static void terminateAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            terminateProcess(Integer.parseInt(process));
        }
    }

    public static void killAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            killProcess(Integer.parseInt(process));
        }
    }

    /** From Bannerlator: run {@code command} like exec() and block until it exits or {@code timeoutMs} passes (then kill it). */
    public static int execAndWait(String command, String[] envp, File workingDir, long timeoutMs) {
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final int[] status = {-1};
        int pid = exec(command, envp, workingDir, (s) -> { status[0] = s; done.countDown(); });
        if (pid <= 0) return -1;
        try {
            if (!done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                killProcess(pid);
                return -1;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return -1;
        }
        return status[0];
    }

    /** From Bannerlator: terminate every wine process, wait up to {@code graceMs}, then kill survivors when asked. */
    public static void terminateAllWineProcessesAndWait(int graceMs, boolean forceKill) {
        resumeAllWineProcesses();
        terminateAllWineProcesses();
        long start = System.currentTimeMillis();
        while (!listRunningWineProcesses().isEmpty() && System.currentTimeMillis() - start < graceMs) {
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
        if (forceKill) {
            for (String process : listRunningWineProcesses()) killProcess(Integer.parseInt(process));
        }
    }

    public static void pauseAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            suspendProcess(Integer.parseInt(process));
        }
    }

    public static void resumeAllWineProcesses() {
        for (String process : listRunningWineProcesses()) {
            resumeProcess(Integer.parseInt(process));
        }
    }

    public static int exec(String command) {
        return exec(command, null);
    }

    public static int exec(String command, String[] envp) {
        return exec(command, envp, null);
    }

    public static int exec(String command, String[] envp, File workingDir) {
        return exec(command, envp, workingDir, null);
    }

    public static int exec(String command, String[] envp, File workingDir, Callback<Integer> terminationCallback) {
        // Environment values can contain secrets. Log only the command in debug builds.
        debugLog("Starting child command: " + command);

        // A termination callback means the caller tracks this process (Wine/Box64 or a prefix-update
        // helper). Drain its pipes into a small ring buffer so a non-zero exit can be diagnosed even
        // when optional Wine/Box64 debug logging is disabled. Successful launches discard the buffer.
        final boolean captureFailureOutput = terminationCallback != null;
        if (captureFailureOutput) clearFailureOutput();

        // Store env vars for future use
        EnvironmentManager.setEnvVars(envp);

        int pid = -1;
        try {
            debugLog("Splitting command: " + command);
            String[] splitCommand = splitCommand(command);
            if (splitCommand.length == 0 || splitCommand[0] == null || splitCommand[0].isEmpty()) {
                throw new IOException("The runtime launch command is empty.");
            }
            debugLog("Split command result: " + Arrays.toString(splitCommand));
            debugLog("Starting process...");
            ProcessBuilder pb = new ProcessBuilder(splitCommand);
            pb.directory(workingDir);
            pb.environment().putAll(EnvironmentManager.getEnvVars());

            boolean hasDebugCallbacks;
            synchronized (debugCallbacks) {
                hasDebugCallbacks = !debugCallbacks.isEmpty();
            }
            if (!hasDebugCallbacks && !captureFailureOutput) {
                File nullFile = new File("/dev/null");
                pb.redirectError(nullFile);
                pb.redirectOutput(nullFile);
            }

            java.lang.Process process = pb.start();

            // Accessing hidden field
            debugLog("Accessing hidden field to get PID");
            Field pidField = process.getClass().getDeclaredField("pid");
            pidField.setAccessible(true);
            pid = pidField.getInt(process);
            pidField.setAccessible(false);
            debugLog("Process started with pid: " + pid);

            if (hasDebugCallbacks || captureFailureOutput) {
                CountDownLatch readersDone = captureFailureOutput ? new CountDownLatch(2) : null;
                createDebugThread(process.getInputStream(), captureFailureOutput, "stdout", readersDone);
                createDebugThread(process.getErrorStream(), captureFailureOutput, "stderr", readersDone);
                if (terminationCallback != null) {
                    createWaitForThread(process, terminationCallback, readersDone, captureFailureOutput);
                }
            } else if (terminationCallback != null) {
                createWaitForThread(process, terminationCallback, null, false);
            }
        }
        catch (Exception e) {
            clearFailureOutput();
            Log.e(TAG, "Error executing command: " + command, e);
        }
        return pid;
    }

    static String formatAffinityMask(int mask) {
        return Integer.toHexString(mask);
    }

    public static boolean setLinuxAffinity(int linuxPid, int mask) {
        if (linuxPid <= 0 || mask == 0) return false;
        try {
            java.lang.Process p = Runtime.getRuntime().exec(new String[]{
                "/system/bin/taskset", "-a", "-p", formatAffinityMask(mask), Integer.toString(linuxPid)
            });
            return p.waitFor() == 0;
        } catch (Exception e) {
            Log.w("ProcessHelper", "setLinuxAffinity failed pid=" + linuxPid, e);
            return false;
        }
    }

    private static void debugLog(String message) {
        if (PRINT_DEBUG) Log.d(TAG, message);
    }

    private static void createDebugThread(
            final InputStream inputStream,
            final boolean captureForFailure,
            final String streamName,
            final CountDownLatch readersDone) {
        AppExecutors.executeBackground(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (PRINT_DEBUG) System.out.println(line);
                    if (captureForFailure) appendFailureOutput(streamName + ": " + line);
                    synchronized (debugCallbacks) {
                        if (!debugCallbacks.isEmpty()) {
                            for (Callback<String> callback : debugCallbacks) callback.call(line);
                        }
                    }
                }
            }
            catch (IOException e) {
                Log.e(TAG, "Error reading child " + streamName, e);
            } finally {
                if (readersDone != null) readersDone.countDown();
            }
        });
    }

    private static void createWaitForThread(
            java.lang.Process process,
            final Callback<Integer> terminationCallback,
            final CountDownLatch readersDone,
            final boolean captureForFailure) {
        AppExecutors.executeBackground(() -> {
            try {
                int status = process.waitFor();
                if (readersDone != null) {
                    try {
                        // Let both pipes reach EOF before emitting the failure report.
                        readersDone.await(1500, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (captureForFailure) {
                    if (status != 0) dumpFailureOutput(status);
                    clearFailureOutput();
                }
                terminationCallback.call(status);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                Log.e(TAG, "Error waiting for child process termination", e);
            } catch (Throwable error) {
                Log.e(TAG, "Child process termination callback failed", error);
            }
        });
    }

    private static void appendFailureOutput(String line) {
        if (line == null) return;
        String boundedLine = line.length() > MAX_FAILURE_OUTPUT_LINE_LENGTH
                ? line.substring(0, MAX_FAILURE_OUTPUT_LINE_LENGTH) + "…"
                : line;
        synchronized (failureOutputLock) {
            while (failureOutput.size() >= MAX_FAILURE_OUTPUT_LINES) failureOutput.removeFirst();
            failureOutput.addLast(boundedLine);
        }
    }

    private static void dumpFailureOutput(int status) {
        ArrayList<String> lines = new ArrayList<>();
        synchronized (failureOutputLock) {
            lines.addAll(failureOutput);
        }
        Log.e(TAG, "Tracked Wine/Box64 child exited with code " + status
                + "; last " + lines.size() + " stdout/stderr lines follow.");
        if (lines.isEmpty()) {
            Log.e(TAG, "Child produced no captured stdout/stderr before exit.");
            return;
        }
        for (String line : lines) Log.e(TAG, "Child[" + status + "] " + line);
    }

    private static void clearFailureOutput() {
        synchronized (failureOutputLock) {
            failureOutput.clear();
        }
    }

    public static void removeAllDebugCallbacks() {
        synchronized (debugCallbacks) {
            debugCallbacks.clear();
            debugLog("All debug callbacks removed");
        }
    }

    public static void addDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            if (!debugCallbacks.contains(callback)) debugCallbacks.add(callback);
            debugLog("Added debug callback: " + callback.toString());
        }
    }

    public static void removeDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            debugCallbacks.remove(callback);
            debugLog("Removed debug callback: " + callback.toString());
        }
    }

    public static String[] splitCommand(String command) {
        ArrayList<String> result = new ArrayList<>();
        boolean startedQuotes = false;
        String value = "";
        char currChar, nextChar;
        for (int i = 0, count = command.length(); i < count; i++) {
            currChar = command.charAt(i);

            if (startedQuotes) {
                if (currChar == '"') {
                    startedQuotes = false;
                    if (!value.isEmpty()) {
                        value += '"';
                        result.add(value);
                        value = "";
                    }
                }
                else value += currChar;
            }
            else if (currChar == '"') {
                startedQuotes = true;
                value += '"';
            }
            else {
                nextChar = i < count-1 ? command.charAt(i+1) : '\0';
                if (currChar == ' ' || (currChar == '\\' && nextChar == ' ')) {
                    if (currChar == '\\') {
                        value += ' ';
                        i++;
                    }
                    else if (!value.isEmpty()) {
                        result.add(value);
                        value = "";
                    }
                }
                else {
                    value += currChar;
                    if (i == count-1) {
                        result.add(value);
                        value = "";
                    }
                }
            }
        }

        return result.toArray(new String[0]);
    }

    public static String getAffinityMaskAsHexString(String cpuList) {
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return Integer.toHexString(affinityMask);
    }

    public static int getAffinityMask(String cpuList) {
        if (cpuList == null || cpuList.isEmpty()) return 0;
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return affinityMask;
    }

    public static int getAffinityMask(boolean[] cpuList) {
        int affinityMask = 0;
        for (int i = 0; i < cpuList.length; i++) {
            if (cpuList[i]) affinityMask |= (int)Math.pow(2, i);
        }
        return affinityMask;
    }

    public static int getAffinityMask(int from, int to) {
        int affinityMask = 0;
        for (int i = from; i < to; i++) affinityMask |= (int)Math.pow(2, i);
        return affinityMask;
    }

    public static ArrayList<String> listRunningWineProcesses(){
        File proc = new File("/proc");
        String[] filters = {"wine", "exe", "box86", "box64", "fex", "pulseaudio", "wineserver", "Xvfb", "Xwayland"};
        String[] allPids;
        ArrayList<String> filteredPids = new ArrayList<String>();
        List<String> filterList = Arrays.asList(filters);
        allPids = proc.list(new FilenameFilter(){
            public boolean accept(File proc, String filename){
                return new File(proc, filename).isDirectory() && filename.matches("[0-9]+");
            }
        });

        if (allPids == null) return filteredPids;

        for (int index = 0; index < allPids.length; index++){
            String data = "";
            try (FileInputStream fr = new FileInputStream(proc + "/" + allPids[index] + "/stat");
                 BufferedReader br = new BufferedReader(new InputStreamReader(fr))) {
                data = br.readLine();
            }
            catch (IOException e) {}
            if (data != null) {
                for (String filter : filterList) {
                    if (data.contains(filter)) {
                        filteredPids.add(allPids[index]);
                        break;
                    }
                }
            }
        }
        return filteredPids;
    }
}
