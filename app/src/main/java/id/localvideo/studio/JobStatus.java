package id.localvideo.studio;

import android.content.Context;

import id.localvideo.studio.core.Props;

import java.io.IOException;
import java.util.Properties;

/** Status satu pekerjaan, ditulis proses mesin dan dibaca layar aplikasi. */
final class JobStatus {
    static final String RUNNING = "running";
    static final String DONE = "done";
    static final String ERROR = "error";
    static final String CANCELLED = "cancelled";

    String state = "";
    String stage = "";
    long completed;
    long total;
    String message = "";
    String resultId = "";
    long startedAt;
    long updatedAt;
    int thermal;

    static JobStatus read(Context c) {
        Properties p = Props.load(Paths.status(c));
        JobStatus s = new JobStatus();
        s.state = p.getProperty("state", "");
        s.stage = p.getProperty("stage", "");
        s.completed = number(p, "completed");
        s.total = number(p, "total");
        s.message = p.getProperty("message", "");
        s.resultId = p.getProperty("resultId", "");
        s.startedAt = number(p, "startedAt");
        s.updatedAt = number(p, "updatedAt");
        s.thermal = (int) number(p, "thermal");
        return s;
    }

    synchronized void write(Context c) {
        updatedAt = System.currentTimeMillis();
        Properties p = new Properties();
        p.setProperty("state", state);
        p.setProperty("stage", stage);
        p.setProperty("completed", Long.toString(completed));
        p.setProperty("total", Long.toString(total));
        p.setProperty("message", message);
        p.setProperty("resultId", resultId);
        p.setProperty("startedAt", Long.toString(startedAt));
        p.setProperty("updatedAt", Long.toString(updatedAt));
        p.setProperty("thermal", Integer.toString(thermal));
        try {
            Props.save(p, Paths.status(c));
        } catch (IOException ignored) {
            // Penyimpanan penuh: layar akan mendeteksi proses berhenti.
        }
    }

    private static long number(Properties p, String key) {
        try {
            return Long.parseLong(p.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
