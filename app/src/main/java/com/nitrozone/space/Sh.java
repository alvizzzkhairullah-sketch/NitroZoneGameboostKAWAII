
package com.nitrozone.space;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Persistent root shell + helper to call the Nitro Zone module CLI. */
final class Sh {
    static final String NZ = "sh /data/adb/modules/nitrozone/bin/nz ";
    private static final ExecutorService EX = Executors.newSingleThreadExecutor();
    private static java.lang.Process proc;
    private static BufferedWriter in;
    private static BufferedReader out;

    static volatile String lastErr = "";
    private static final String[] SU = {"su"};

    static void bg(Runnable r) {
        EX.execute(r);
    }

    private static void ensure() throws Exception {
        if (proc != null) {
            boolean alive = false;
            try {
                proc.exitValue();
            } catch (IllegalThreadStateException e) {
                alive = true;
            }
            if (alive) return;
            proc = null;
        }

        Exception fail = null;

        for (String su : SU) {
            try {
                ProcessBuilder pb = new ProcessBuilder(su);
                pb.redirectErrorStream(true);
                proc = pb.start();
                fail = null;
                break;
            } catch (Exception e) {
                fail = e;
                proc = null;
            }
        }

        if (proc == null) {
            throw fail != null ? fail : new Exception("su tidak ditemukan");
        }

        in = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream()));
        out = new BufferedReader(new InputStreamReader(proc.getInputStream()));
    }

    private static void reset() {
        try {
            if (proc != null) proc.destroy();
        } catch (Exception ignored) {
        }
        proc = null;
    }

    static synchronized String run(String cmd) {
        try {
            ensure();
            in.write("{ " + cmd + "\n} </dev/null 2>&1\necho\necho __NZ_END__\n");
            in.flush();

            StringBuilder sb = new StringBuilder();
            String l;

            while ((l = out.readLine()) != null) {
                if (l.equals("__NZ_END__")) {
                    lastErr = "";
                    return sb.toString().trim();
                }
                sb.append(l).append('\n');
            }
        } catch (Exception e) {
            lastErr = e.toString();
            reset();
            return "";
        }

        lastErr = "shell root berhenti (izin root ditolak?)";
        reset();
        return "";
    }

    static String nz(String args) {
        return run(NZ + args);
    }

    static String lastLine(String s) {
        if (s == null) return "";
        int i = s.lastIndexOf('\n');
        return (i >= 0 ? s.substring(i + 1) : s).trim();
    }
}
