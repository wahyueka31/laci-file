import id.laci.filemanager.FtpClient;
import java.io.*;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-memory stub FTP server test: verifies FtpClient command flow
 * (login, PASV, LIST, STOR, RETR, MKD, RNFR/RNTO, DELE/RMD, cancel)
 * without real TCP sockets. For a live-server test use FtpTest.java
 * with tests/ftp_server.py (pyftpdlib).
 */
public class FtpStubTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (ok) passed++; else failed++;
    }

    static class FakeSocket extends Socket {
        final InputStream in;
        final OutputStream out;
        boolean closed;
        FakeSocket(InputStream in, OutputStream out) { this.in = in; this.out = out; }
        @Override public void connect(SocketAddress a, int t) { }
        @Override public void setSoTimeout(int t) { }
        @Override public InputStream getInputStream() { return in; }
        @Override public OutputStream getOutputStream() { return out; }
        @Override public boolean isConnected() { return !closed; }
        @Override public boolean isClosed() { return closed; }
        @Override public synchronized void close() throws IOException {
            closed = true;
            try { out.close(); } catch (Exception ignored) { }
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    /** Scripted FTP server speaking over pipes. */
    static class StubServer implements Runnable {
        final PipedInputStream fromClient = new PipedInputStream(65536);
        final PipedOutputStream toClient = new PipedOutputStream();
        final Map<String, byte[]> files = new HashMap<String, byte[]>();
        final Set<String> dirs = new HashSet<String>(Arrays.asList("/", "/backup"));
        volatile PipedOutputStream dataToClient;
        volatile PipedInputStream dataFromClient;
        volatile boolean running = true;
        String rnfr;

        StubServer() throws IOException {
            files.put("/backup/catatan.txt", "halo".getBytes("UTF-8"));
            files.put("/backup/arsip.zip", new byte[12345]);
        }

        FakeSocket controlSocket() throws IOException {
            PipedInputStream clientIn = new PipedInputStream(65536);
            toClient.connect(clientIn);
            PipedOutputStream clientOut = new PipedOutputStream(fromClient);
            return new FakeSocket(clientIn, clientOut);
        }

        FakeSocket dataSocket() throws IOException {
            PipedInputStream clientIn = new PipedInputStream(65536);
            dataToClient = new PipedOutputStream(clientIn);
            dataFromClient = new PipedInputStream(65536);
            PipedOutputStream clientOut = new PipedOutputStream(dataFromClient);
            return new FakeSocket(clientIn, clientOut);
        }

        void reply(String s) throws IOException {
            toClient.write((s + "\r\n").getBytes("UTF-8"));
            toClient.flush();
        }

        public void run() {
            try {
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(fromClient, "UTF-8"));
                reply("220 Stub FTP ready");
                String line;
                while (running && (line = r.readLine()) != null) {
                    String cmd = line.split(" ")[0].toUpperCase(Locale.US);
                    String arg = line.length() > cmd.length() ? line.substring(cmd.length() + 1) : "";
                    if (cmd.equals("OPTS")) reply("200 OK");
                    else if (cmd.equals("USER")) reply(arg.equals("testuser") || arg.equals("anonymous") ? "331 Password required" : "530 Unknown user");
                    else if (cmd.equals("PASS")) reply(arg.equals("testpass123") || arg.contains("@") ? "230 Logged in" : "530 Wrong password");
                    else if (cmd.equals("TYPE")) reply("200 Type set");
                    else if (cmd.equals("PWD")) reply("257 \"/\" is current directory");
                    else if (cmd.equals("EPSV")) reply("502 EPSV not implemented");
                    else if (cmd.equals("PASV")) reply("227 Entering Passive Mode (127,0,0,1,156,65)");
                    else if (cmd.equals("LIST")) {
                        reply("150 Opening data connection");
                        String path = arg.isEmpty() ? "/" : arg;
                        StringBuilder sb = new StringBuilder();
                        for (String d : dirs) {
                            if (!d.equals(path) && parent(d).equals(path)) {
                                sb.append("drwxr-xr-x 2 u g 4096 Dec 31 09:42 ")
                                  .append(name(d)).append("\r\n");
                            }
                        }
                        for (Map.Entry<String, byte[]> e : files.entrySet()) {
                            if (parent(e.getKey()).equals(path)) {
                                sb.append("-rw-r--r-- 1 u g ").append(e.getValue().length)
                                  .append(" Dec 31 09:42 ").append(name(e.getKey())).append("\r\n");
                            }
                        }
                        dataToClient.write(sb.toString().getBytes("UTF-8"));
                        dataToClient.close();
                        reply("226 Transfer complete");
                    } else if (cmd.equals("RETR")) {
                        byte[] data = files.get(arg);
                        if (data == null) { reply("550 Not found"); }
                        else {
                            reply("150 Opening data connection");
                            dataToClient.write(data);
                            dataToClient.close();
                            reply("226 Transfer complete");
                        }
                    } else if (cmd.equals("STOR")) {
                        reply("150 Opening data connection");
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        try {
                            while ((n = dataFromClient.read(buf)) > 0) bos.write(buf, 0, n);
                        } catch (IOException ignored) { }
                        files.put(arg, bos.toByteArray());
                        reply("226 Transfer complete");
                    } else if (cmd.equals("MKD")) {
                        dirs.add(arg);
                        reply("257 \"" + arg + "\" created");
                    } else if (cmd.equals("DELE")) {
                        reply(files.remove(arg) != null ? "250 Deleted" : "550 Not found");
                    } else if (cmd.equals("RMD")) {
                        reply(dirs.remove(arg) ? "250 Removed" : "550 Not found");
                    } else if (cmd.equals("RNFR")) {
                        rnfr = arg;
                        reply(files.containsKey(arg) || dirs.contains(arg)
                                ? "350 Ready for RNTO" : "550 Not found");
                    } else if (cmd.equals("RNTO")) {
                        if (files.containsKey(rnfr)) files.put(arg, files.remove(rnfr));
                        if (dirs.remove(rnfr)) dirs.add(arg);
                        reply("250 Renamed");
                    } else if (cmd.equals("QUIT")) {
                        reply("221 Bye");
                        break;
                    } else {
                        reply("502 Not implemented");
                    }
                }
            } catch (Exception ignored) {
            }
        }

        static String parent(String p) {
            int i = p.lastIndexOf('/');
            return i <= 0 ? "/" : p.substring(0, i);
        }
        static String name(String p) {
            return p.substring(p.lastIndexOf('/') + 1);
        }
    }

    static FtpClient connectTo(final StubServer stub, boolean anon, String pass) throws Exception {
        FtpClient.socketMaker = new FtpClient.SocketMaker() {
            public Socket control() {
                try { return stub.controlSocket(); } catch (IOException e) { throw new RuntimeException(e); }
            }
            public Socket data(String host, int port) throws IOException {
                return stub.dataSocket();
            }
        };
        Thread th = new Thread(stub);
        th.setDaemon(true);
        th.start();
        FtpClient c = new FtpClient();
        c.connect("stub.local", 21, false, true, "testuser", pass, anon, "UTF-8", 15);
        return c;
    }

    public static void main(String[] args) throws Exception {
        // LIST parsing
        FtpClient.Entry e1 = FtpClient.parseListLine("drwxr-xr-x 2 u g 4096 Dec 31 09:42 foto-2026");
        check("parse unix dir", e1 != null && e1.dir && e1.name.equals("foto-2026"));
        FtpClient.Entry e2 = FtpClient.parseListLine("-rw-r--r-- 1 u g 3355443 Dec 31 2026 IMG_2041.jpg");
        check("parse unix file", e2 != null && !e2.dir && e2.size == 3355443);
        FtpClient.Entry e3 = FtpClient.parseListLine("12-31-26  09:42AM       <DIR>          backup");
        check("parse windows dir", e3 != null && e3.dir && e3.name.equals("backup"));
        FtpClient.Entry e4 = FtpClient.parseListLine("12-31-26  09:42AM              12345 catatan.txt");
        check("parse windows file", e4 != null && !e4.dir && e4.size == 12345);
        check("parse total null", FtpClient.parseListLine("total 12") == null);

        StubServer stub = new StubServer();
        FtpClient c = connectTo(stub, false, "testpass123");
        check("login", c.isConnected());
        check("pwd", "/".equals(c.pwd()));

        List<FtpClient.Entry> root = c.list("/");
        check("list root has backup dir", root.size() == 1 && root.get(0).dir
                && root.get(0).name.equals("backup"));
        List<FtpClient.Entry> backup = c.list("/backup");
        check("list /backup 2 files", backup.size() == 2);

        byte[] data = new byte[200000];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i % 251);
        final long[] prog = {0};
        c.upload(new ByteArrayInputStream(data), "/backup/data.bin", data.length,
                new FtpClient.Progress() {
                    public void onProgress(long d, long t) { prog[0] = d; }
                }, new AtomicBoolean(false), new AtomicBoolean(false));
        check("upload + progress", prog[0] == data.length
                && stub.files.get("/backup/data.bin").length == data.length);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        c.download("/backup/data.bin", bos, data.length, null, null, null);
        check("download identical", Arrays.equals(bos.toByteArray(), data));

        c.mkdir("/backup/sub");
        check("mkdir", stub.dirs.contains("/backup/sub"));
        c.rename("/backup/data.bin", "/backup/renamed.bin");
        check("rename + exists", c.exists("/backup/renamed.bin")
                && !c.exists("/backup/data.bin"));

        boolean cancelled = false;
        try {
            c.upload(new ByteArrayInputStream(data), "/backup/cancel.bin", data.length,
                    null, new AtomicBoolean(true), new AtomicBoolean(false));
        } catch (Exception ex) {
            cancelled = "Cancelled".equals(ex.getMessage());
        }
        check("upload cancel", cancelled);
        c.quit();

        // deleteRecursive on a fresh stub connection
        StubServer stub2 = new StubServer();
        FtpClient c2 = connectTo(stub2, false, "testpass123");
        c2.deleteRecursive("/backup", true);
        check("deleteRecursive", !stub2.dirs.contains("/backup") && stub2.files.isEmpty());
        c2.quit();

        // anonymous + wrong password
        StubServer stub3 = new StubServer();
        FtpClient anon = connectTo(stub3, true, "");
        check("anonymous login", anon.isConnected());
        anon.quit();

        StubServer stub4 = new StubServer();
        boolean rejected = false;
        try {
            FtpClient bad = connectTo(stub4, false, "wrong");
            bad.quit();
        } catch (Exception ex) {
            rejected = true;
        }
        check("wrong password rejected", rejected);

        System.out.println("RESULT passed=" + passed + " failed=" + failed);
        if (failed > 0) System.exit(1);
    }
}
