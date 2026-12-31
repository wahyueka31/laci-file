package id.laci.filemanager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal FTP / explicit-FTPS client written directly on sockets.
 * Pure Java (no Android APIs) so it can be unit-tested on a desktop JVM
 * against a local FTP server. Supports passive (EPSV/PASV) and active
 * (PORT) data connections, LIST parsing (Unix + Windows), RETR/STOR with
 * progress + pause/cancel, MKD/RMD/DELE/RNFR/RNTO.
 */
public class FtpClient {
    public static class Entry {
        public String name;
        public boolean dir;
        public long size;
        public long modified; // epoch millis, 0 if unknown
        public Entry(String n, boolean d, long s, long m) {
            name = n; dir = d; size = s; modified = m;
        }
    }

    public interface Progress {
        void onProgress(long done, long total);
    }

    private Socket control;
    private BufferedReader in;
    private OutputStream out;
    private Charset charset = Charset.forName("UTF-8");
    private String host;
    private int timeoutMs = 30000;
    private boolean ftps;
    private boolean passive = true;
    private String lastReply = "";

    /** Test hook: lets unit tests inject in-memory fake sockets. */
    public interface SocketMaker {
        Socket control();
        Socket data(String host, int port) throws IOException;
    }
    public static SocketMaker socketMaker;

    public String lastReply() { return lastReply; }

    public void connect(String host, int port, boolean ftps, boolean passive,
                        String user, String pass, boolean anonymous,
                        String encoding, int timeoutSec) throws IOException {
        this.host = host;
        this.ftps = ftps;
        this.passive = passive;
        this.timeoutMs = Math.max(5, timeoutSec) * 1000;
        try { charset = Charset.forName(encoding == null || encoding.isEmpty() ? "UTF-8" : encoding); }
        catch (Exception e) { charset = Charset.forName("UTF-8"); }

        control = socketMaker != null ? socketMaker.control() : new Socket();
        control.connect(new InetSocketAddress(host, port), timeoutMs);
        control.setSoTimeout(timeoutMs);
        openStreams();
        expect(220);
        if (ftps) {
            command("AUTH TLS");
            expect(234);
            SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket ssl = (SSLSocket) f.createSocket(control, host, port, true);
            ssl.setSoTimeout(timeoutMs);
            ssl.startHandshake();
            control = ssl;
            openStreams();
            command("PBSZ 0"); expect(200);
            command("PROT P"); expect(200);
        }
        try { command("OPTS UTF8 ON"); readReply(); } catch (Exception ignored) { }
        command("USER " + (anonymous ? "anonymous" : user));
        int code = readReply();
        if (code == 331) {
            command("PASS " + (anonymous ? "anonymous@laci.file" : (pass == null ? "" : pass)));
            expect(230);
        } else if (code != 230) {
            throw new IOException("Login failed: " + lastReply);
        }
        command("TYPE I"); expect(200);
    }

    private void openStreams() throws IOException {
        in = new BufferedReader(new InputStreamReader(control.getInputStream(), charset));
        out = control.getOutputStream();
    }

    private void command(String cmd) throws IOException {
        out.write((cmd + "\r\n").getBytes(charset));
        out.flush();
    }

    /** Reads a (possibly multi-line) reply, returns the 3-digit code. */
    private int readReply() throws IOException {
        String line = in.readLine();
        if (line == null) throw new IOException("Connection closed by server");
        lastReply = line;
        if (line.length() < 3) throw new IOException("Bad reply: " + line);
        int code;
        try { code = Integer.parseInt(line.substring(0, 3)); }
        catch (NumberFormatException e) { throw new IOException("Bad reply: " + line); }
        if (line.length() > 3 && line.charAt(3) == '-') {
            String end = line.substring(0, 3) + " ";
            while ((line = in.readLine()) != null) {
                lastReply = line;
                if (line.startsWith(end)) break;
            }
        }
        return code;
    }

    private void expect(int want) throws IOException {
        int got = readReply();
        if (got != want) throw new IOException("Expected " + want + ", got: " + lastReply);
    }

    private int cmd(String c) throws IOException { command(c); return readReply(); }

    public boolean isConnected() { return control != null && control.isConnected() && !control.isClosed(); }

    public void quit() {
        try { if (isConnected()) { command("QUIT"); } } catch (Exception ignored) { }
        try { if (control != null) control.close(); } catch (Exception ignored) { }
        control = null;
    }

    // ---- data connection -------------------------------------------------
    private Socket openData() throws IOException {
        if (passive) {
            // Try EPSV first, fall back to PASV.
            int code = cmd("EPSV");
            if (code == 229) {
                Matcher m = Pattern.compile("\\(\\|\\|\\|(\\d+)\\|\\)").matcher(lastReply);
                if (m.find()) return dataSocket(host, Integer.parseInt(m.group(1)));
            }
            code = cmd("PASV");
            if (code != 227) throw new IOException("PASV failed: " + lastReply);
            Matcher m = Pattern.compile("(\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)").matcher(lastReply);
            if (!m.find()) throw new IOException("Bad PASV reply: " + lastReply);
            String ip = m.group(1) + "." + m.group(2) + "." + m.group(3) + "." + m.group(4);
            int port = Integer.parseInt(m.group(5)) * 256 + Integer.parseInt(m.group(6));
            // Many NAT servers advertise a LAN IP; prefer the control host if
            // the advertised IP is private but the host is not.
            if (isPrivate(ip) && !isPrivate(host) && !isIpLiteral(host)) ip = host;
            return dataSocket(ip, port);
        } else {
            ServerSocket ss = new ServerSocket(0);
            ss.setSoTimeout(timeoutMs);
            InetAddress local = control.getLocalAddress();
            byte[] a = local.getAddress();
            int p = ss.getLocalPort();
            String arg = (a[0] & 0xff) + "," + (a[1] & 0xff) + "," + (a[2] & 0xff) + ","
                    + (a[3] & 0xff) + "," + (p / 256) + "," + (p % 256);
            int code = cmd("PORT " + arg);
            if (code != 200) { ss.close(); throw new IOException("PORT failed: " + lastReply); }
            pendingServer = ss;
            return null; // accepted after the transfer command is sent
        }
    }

    private ServerSocket pendingServer;

    private Socket acceptData() throws IOException {
        if (pendingServer == null) return null;
        Socket s = pendingServer.accept();
        pendingServer.close();
        pendingServer = null;
        s.setSoTimeout(timeoutMs);
        return wrapData(s);
    }

    private Socket dataSocket(String h, int port) throws IOException {
        if (socketMaker != null) return wrapData(socketMaker.data(h, port));
        Socket s = new Socket();
        s.connect(new InetSocketAddress(h, port), timeoutMs);
        s.setSoTimeout(timeoutMs);
        return wrapData(s);
    }

    private Socket wrapData(Socket s) throws IOException {
        if (!ftps) return s;
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket ssl = (SSLSocket) f.createSocket(s, host, s.getPort(), true);
        ssl.setSoTimeout(timeoutMs);
        // Reuse the control session when possible (required by some servers).
        try {
            // Best effort only; Android/desktop may still negotiate a new session.
            ssl.startHandshake();
        } catch (IOException e) {
            throw new IOException("FTPS data TLS failed: " + e.getMessage());
        }
        return ssl;
    }

    private static boolean isIpLiteral(String h) {
        return h != null && h.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");
    }
    private static boolean isPrivate(String ip) {
        return ip.startsWith("10.") || ip.startsWith("192.168.")
                || ip.matches("172\\.(1[6-9]|2\\d|3[01])\\..*") || ip.startsWith("127.");
    }

    // ---- operations ------------------------------------------------------
    public List<Entry> list(String path) throws IOException {
        Socket data = openData();
        int code = cmd("LIST " + (path == null || path.isEmpty() ? "" : path));
        if (code != 150 && code != 125) {
            closeQuiet(data);
            if (code == 550) return new ArrayList<Entry>();
            throw new IOException("LIST failed: " + lastReply);
        }
        if (data == null) data = acceptData();
        List<Entry> result = new ArrayList<Entry>();
        BufferedReader br = new BufferedReader(new InputStreamReader(data.getInputStream(), charset));
        String line;
        while ((line = br.readLine()) != null) {
            Entry e = parseListLine(line);
            if (e != null && !e.name.equals(".") && !e.name.equals("..")) result.add(e);
        }
        data.close();
        expect(226);
        return result;
    }

    public void download(String remote, OutputStream dest, long total,
                         Progress progress, AtomicBoolean cancel, AtomicBoolean pause)
            throws IOException {
        Socket data = openData();
        int code = cmd("RETR " + remote);
        if (code != 150 && code != 125) { closeQuiet(data); throw new IOException("RETR failed: " + lastReply); }
        if (data == null) data = acceptData();
        InputStream din = data.getInputStream();
        byte[] buf = new byte[65536];
        long done = 0;
        int n;
        while ((n = din.read(buf)) > 0) {
            waitIfPaused(pause, cancel);
            if (cancel != null && cancel.get()) {
                data.close();
                try { readReply(); } catch (Exception ignored) { }
                throw new IOException("Cancelled");
            }
            dest.write(buf, 0, n);
            done += n;
            if (progress != null) progress.onProgress(done, total);
        }
        dest.flush();
        data.close();
        expect(226);
    }

    public void upload(InputStream src, String remote, long total,
                       Progress progress, AtomicBoolean cancel, AtomicBoolean pause)
            throws IOException {
        Socket data = openData();
        int code = cmd("STOR " + remote);
        if (code != 150 && code != 125) { closeQuiet(data); throw new IOException("STOR failed: " + lastReply); }
        if (data == null) data = acceptData();
        OutputStream dout = data.getOutputStream();
        byte[] buf = new byte[65536];
        long done = 0;
        int n;
        while ((n = src.read(buf)) > 0) {
            waitIfPaused(pause, cancel);
            if (cancel != null && cancel.get()) {
                data.close();
                try { readReply(); } catch (Exception ignored) { }
                throw new IOException("Cancelled");
            }
            dout.write(buf, 0, n);
            done += n;
            if (progress != null) progress.onProgress(done, total);
        }
        dout.flush();
        data.close();
        expect(226);
    }

    private void waitIfPaused(AtomicBoolean pause, AtomicBoolean cancel) throws IOException {
        while (pause != null && pause.get()) {
            if (cancel != null && cancel.get()) return;
            try { Thread.sleep(200); } catch (InterruptedException e) { throw new IOException("Interrupted"); }
        }
    }

    public void mkdir(String path) throws IOException {
        int code = cmd("MKD " + path);
        if (code != 257 && code != 250) throw new IOException("MKD failed: " + lastReply);
    }

    public void deleteFile(String path) throws IOException {
        int code = cmd("DELE " + path);
        if (code != 250) throw new IOException("DELE failed: " + lastReply);
    }

    public void removeDir(String path) throws IOException {
        int code = cmd("RMD " + path);
        if (code != 250) throw new IOException("RMD failed: " + lastReply);
    }

    public void deleteRecursive(String path, boolean dir) throws IOException {
        if (!dir) { deleteFile(path); return; }
        for (Entry e : list(path)) {
            deleteRecursive(join(path, e.name), e.dir);
        }
        removeDir(path);
    }

    public void rename(String from, String to) throws IOException {
        int code = cmd("RNFR " + from);
        if (code != 350) throw new IOException("RNFR failed: " + lastReply);
        code = cmd("RNTO " + to);
        if (code != 250) throw new IOException("RNTO failed: " + lastReply);
    }

    public boolean exists(String path) {
        try {
            String parent = parentOf(path);
            String name = nameOf(path);
            for (Entry e : list(parent)) if (e.name.equals(name)) return true;
            return false;
        } catch (Exception e) { return false; }
    }

    public String pwd() throws IOException {
        int code = cmd("PWD");
        if (code != 257) throw new IOException("PWD failed: " + lastReply);
        Matcher m = Pattern.compile("\"([^\"]*)\"").matcher(lastReply);
        return m.find() ? m.group(1) : "/";
    }

    public static String join(String dir, String name) {
        if (dir == null || dir.isEmpty() || dir.equals("/")) return "/" + name;
        return dir.endsWith("/") ? dir + name : dir + "/" + name;
    }
    public static String parentOf(String path) {
        if (path == null) return "/";
        int i = path.lastIndexOf('/');
        return i <= 0 ? "/" : path.substring(0, i);
    }
    public static String nameOf(String path) {
        if (path == null) return "";
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    private static void closeQuiet(Socket s) {
        try { if (s != null) s.close(); } catch (Exception ignored) { }
    }

    // ---- LIST parsing ----------------------------------------------------
    private static final Pattern UNIX = Pattern.compile(
            "^([dlbcps-])[rwxStTs-]{9}\\s+\\d+\\s+\\S+\\s+\\S+\\s+(\\d+)\\s+"
            + "(\\w{3})\\s+(\\d{1,2})\\s+(\\d{4}|\\d{1,2}:\\d{2})\\s+(.+)$");
    private static final Pattern WINDOWS = Pattern.compile(
            "^(\\d{2})-(\\d{2})-(\\d{2})\\s+(\\d{2}):(\\d{2})(AM|PM)\\s+(<DIR>|\\d+)\\s+(.+)$");

    public static Entry parseListLine(String line) {
        if (line == null) return null;
        line = line.trim();
        if (line.isEmpty() || line.startsWith("total ")) return null;
        Matcher m = UNIX.matcher(line);
        if (m.matches()) {
            boolean dir = m.group(1).equals("d");
            long size = 0;
            try { size = Long.parseLong(m.group(2)); } catch (Exception ignored) { }
            String name = m.group(6).trim();
            int arrow = name.indexOf(" -> ");
            if (arrow > 0) name = name.substring(0, arrow);
            long mod = parseUnixDate(m.group(3), m.group(4), m.group(5));
            return new Entry(name, dir, dir ? 0 : size, mod);
        }
        m = WINDOWS.matcher(line);
        if (m.matches()) {
            boolean dir = m.group(7).equals("<DIR>");
            long size = 0;
            if (!dir) { try { size = Long.parseLong(m.group(7)); } catch (Exception ignored) { } }
            int month = Integer.parseInt(m.group(1));
            int day = Integer.parseInt(m.group(2));
            int year = 2000 + Integer.parseInt(m.group(3));
            int hour = Integer.parseInt(m.group(4)) % 12 + ("PM".equals(m.group(6)) ? 12 : 0);
            int min = Integer.parseInt(m.group(5));
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.set(year, month - 1, day, hour, min, 0);
            return new Entry(m.group(8).trim(), dir, size, c.getTimeInMillis());
        }
        return null;
    }

    private static long parseUnixDate(String mon, String day, String yearOrTime) {
        String[] months = {"Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"};
        int month = 0;
        for (int i = 0; i < 12; i++) if (months[i].equalsIgnoreCase(mon)) month = i;
        java.util.Calendar c = java.util.Calendar.getInstance();
        int d = 1;
        try { d = Integer.parseInt(day); } catch (Exception ignored) { }
        if (yearOrTime.contains(":")) {
            String[] hm = yearOrTime.split(":");
            c.set(java.util.Calendar.MONTH, month);
            c.set(java.util.Calendar.DAY_OF_MONTH, d);
            c.set(java.util.Calendar.HOUR_OF_DAY, Integer.parseInt(hm[0]));
            c.set(java.util.Calendar.MINUTE, Integer.parseInt(hm[1]));
            c.set(java.util.Calendar.SECOND, 0);
            // If the date lands in the future, it belongs to last year.
            if (c.getTimeInMillis() > System.currentTimeMillis() + 86400000L) {
                c.add(java.util.Calendar.YEAR, -1);
            }
        } else {
            c.set(Integer.parseInt(yearOrTime), month, d, 0, 0, 0);
        }
        return c.getTimeInMillis();
    }
}
