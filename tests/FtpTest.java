import id.laci.filemanager.FtpClient;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Desktop JVM test for FtpClient against a local pyftpdlib server. */
public class FtpTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args[0]);

        // LIST parsing unit checks
        FtpClient.Entry e1 = FtpClient.parseListLine(
                "drwxr-xr-x 2 user group 4096 Dec 31 09:42 foto-2026");
        check("parse unix dir", e1 != null && e1.dir && e1.name.equals("foto-2026"));
        FtpClient.Entry e2 = FtpClient.parseListLine(
                "-rw-r--r-- 1 user group 3355443 Dec 31 2026 IMG_2041.jpg");
        check("parse unix file", e2 != null && !e2.dir && e2.size == 3355443
                && e2.name.equals("IMG_2041.jpg"));
        FtpClient.Entry e3 = FtpClient.parseListLine(
                "12-31-26  09:42AM       <DIR>          backup");
        check("parse windows dir", e3 != null && e3.dir && e3.name.equals("backup"));
        FtpClient.Entry e4 = FtpClient.parseListLine(
                "12-31-26  09:42AM              12345 catatan.txt");
        check("parse windows file", e4 != null && !e4.dir && e4.size == 12345);
        check("parse total line null", FtpClient.parseListLine("total 12") == null);

        for (boolean passive : new boolean[]{true, false}) {
            String mode = passive ? "passive" : "active";
            FtpClient c = new FtpClient();
            c.connect("127.0.0.1", port, false, passive, "testuser", "testpass123", false, "UTF-8", 15);
            check(mode + " connect+login", c.isConnected());
            String pwd = c.pwd();
            check(mode + " pwd", pwd != null && pwd.startsWith("/"));

            String dir = "/test-" + mode;
            try { c.deleteRecursive(dir, true); } catch (Exception ignored) { }
            c.mkdir(dir);
            List<FtpClient.Entry> root = c.list("/");
            boolean found = false;
            for (FtpClient.Entry e : root) if (e.name.equals("test-" + mode) && e.dir) found = true;
            check(mode + " mkdir+list", found);

            byte[] data = new byte[200000];
            for (int i = 0; i < data.length; i++) data[i] = (byte) (i % 251);
            final long[] prog = {0};
            c.upload(new ByteArrayInputStream(data), dir + "/data.bin", data.length,
                    new FtpClient.Progress() {
                        public void onProgress(long d, long t) { prog[0] = d; }
                    }, new AtomicBoolean(false), new AtomicBoolean(false));
            check(mode + " upload progress", prog[0] == data.length);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            c.download(dir + "/data.bin", bos, data.length, null, null, null);
            byte[] got = bos.toByteArray();
            boolean same = got.length == data.length;
            if (same) for (int i = 0; i < data.length; i++) if (got[i] != data[i]) { same = false; break; }
            check(mode + " download identical", same);

            c.rename(dir + "/data.bin", dir + "/renamed.bin");
            check(mode + " rename+exists", c.exists(dir + "/renamed.bin")
                    && !c.exists(dir + "/data.bin"));

            // pause/cancel path: cancel immediately should abort
            boolean cancelled = false;
            try {
                c.upload(new ByteArrayInputStream(data), dir + "/cancel.bin", data.length,
                        null, new AtomicBoolean(true), new AtomicBoolean(false));
            } catch (Exception ex) {
                cancelled = "Cancelled".equals(ex.getMessage());
            }
            check(mode + " upload cancel", cancelled);
            // reconnect because cancel may desync control channel
            c.quit();
            c = new FtpClient();
            c.connect("127.0.0.1", port, false, passive, "testuser", "testpass123", false, "UTF-8", 15);
            c.deleteRecursive(dir, true);
            check(mode + " deleteRecursive", !c.exists(dir));
            c.quit();
        }

        // anonymous login
        FtpClient anon = new FtpClient();
        anon.connect("127.0.0.1", port, false, true, "", "", true, "UTF-8", 15);
        check("anonymous login", anon.isConnected());
        List<FtpClient.Entry> anonList = anon.list("/");
        check("anonymous list", anonList != null);
        anon.quit();

        // wrong password must fail
        boolean rejected = false;
        try {
            FtpClient bad = new FtpClient();
            bad.connect("127.0.0.1", port, false, true, "testuser", "wrong", false, "UTF-8", 15);
            bad.quit();
        } catch (Exception ex) {
            rejected = true;
        }
        check("wrong password rejected", rejected);

        System.out.println("RESULT passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
