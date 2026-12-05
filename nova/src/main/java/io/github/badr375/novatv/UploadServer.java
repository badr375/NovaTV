package io.github.badr375.novatv;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phone Upload: a tiny web server that lets a phone on the same network send images to the TV. It exists only while
 * the person has turned it on in Import Artwork, and it is built to be boring and strict:
 * <ul>
 * <li>Bound to the TV's own network address, never to all interfaces; stops by itself after 10 minutes, after a
 * transfer, after 5 wrong codes, or when the screen closes.</li>
 * <li>A random 6-digit pairing code (shown on the TV, also inside its QR code after '#', which browsers never send);
 * one phone pairs, gets a 128-bit token and must use it, from the same address, for every later request.</li>
 * <li>Nothing is received until the person chooses Allow on the TV for that phone's list of files.</li>
 * <li>Limits: 20 files, 40 MB each, 300 MB in all, JPEG, PNG or WebP only; every file is checked again and re-encoded
 * by the caller before it is kept. Request headers are bounded, sockets time out, one connection at a time.</li>
 * <li>No logs, no cookies; the code and token are never written anywhere. Host and Origin are checked, so other web
 * pages cannot reach it through the phone's browser (DNS rebinding, cross-site requests).</li>
 * </ul>
 * Pure Java (java.net), so the whole protocol is unit-tested against a real socket.
 */
final class UploadServer {
    static final int MAX_FILES = 20;
    static final long MAX_FILE = 40L * 1024 * 1024;
    static final long MAX_TOTAL = 300L * 1024 * 1024;
    static final int MAX_TRIES = 5;
    static final long LIFETIME_MS = 10 * 60 * 1000L;

    static final String USE_ART = "art";
    static final String USE_WALLPAPER = "wallpaper";

    /** Server states, as the TV shows them. */
    static final int WAITING = 0;
    static final int ASKING = 1;
    static final int RECEIVING = 2;
    static final int DONE = 3;
    static final int STOPPED = 4;

    /** Why the server stopped. */
    static final String STOP_USER = "user";
    static final String STOP_TIMEOUT = "timeout";
    static final String STOP_TRIES = "tries";
    static final String STOP_DONE = "done";
    static final String STOP_ERROR = "error";

    interface Listener {
        /** A paired phone asks to send these files. Answer with {@link #allow()} or {@link #deny()}. */
        void onOffer(Offer offer);

        /**
         * One file arrived in {@code temp} and passed the size and type checks. Check it fully and keep it; return
         * a short description ("1920 × 1080") or null to refuse it. Called on the server thread.
         */
        String onFile(File temp, int index, String name, String use);

        void onProgress(int filesDone, int filesTotal, long bytesDone, long bytesTotal);

        void onFinished(int imported);

        void onStopped(String reason);
    }

    /** What a phone offers to send. */
    static final class Offer {
        final String address;
        final String use;
        final List<String> names;
        final List<Long> sizes;
        final long total;

        Offer(String address, String use, List<String> names, List<Long> sizes) {
            this.address = address;
            this.use = use;
            this.names = Collections.unmodifiableList(names);
            this.sizes = Collections.unmodifiableList(sizes);
            long t = 0;
            for (long s : sizes) t += s;
            total = t;
        }

        int count() {
            return names.size();
        }
    }

    private final File tempDir;
    private final Listener listener;
    private final SecureRandom random;
    private final Map<String, byte[]> pages;
    private final String code;
    private final Object lock = new Object();

    private ServerSocket socket;
    private Thread thread;
    private String host;
    private volatile int state = WAITING;
    private volatile boolean running;
    private long deadline;
    private int triesLeft = MAX_TRIES;
    private String token;
    private String deniedToken;
    private String peer;
    private Offer offer;
    private boolean allowed;
    private boolean[] received;
    private int imported;
    private int filesDone;
    private long bytesDone;

    /** {@code pages}: path to file for the web page ("/", "/app.js", "/app.css"). */
    UploadServer(File tempDir, Listener listener, SecureRandom random, Map<String, byte[]> pages) {
        this.tempDir = tempDir;
        this.listener = listener;
        this.random = random;
        this.pages = new HashMap<>(pages);
        this.code = newCode(random);
    }

    static String newCode(SecureRandom random) {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
    }

    /** Starts listening on {@code address}, port {@code preferred} or the next free one up to +10. Returns the port. */
    int start(InetAddress address, int preferred) throws IOException {
        IOException last = null;
        for (int p = preferred; p <= preferred + 10; p++) {
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(address, p), 4);
                socket = s;
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (socket == null) throw last != null ? last : new IOException("no port");
        socket.setSoTimeout(1000);
        String ip = address.getHostAddress();
        host = (ip.indexOf(':') >= 0 ? "[" + ip + "]" : ip) + ":" + socket.getLocalPort();
        deadline = System.currentTimeMillis() + LIFETIME_MS;
        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "nova-upload");
        thread.setDaemon(true);
        thread.start();
        return socket.getLocalPort();
    }

    String code() {
        return code;
    }

    /** "192.168.1.50:8080". */
    String host() {
        return host;
    }

    /** The address to scan: the pairing code rides after '#', which the browser keeps to itself. */
    String url() {
        return "http://" + host + "/#" + code;
    }

    int state() {
        return state;
    }

    boolean running() {
        return running;
    }

    void allow() {
        synchronized (lock) {
            if (offer == null || state != ASKING) return;
            allowed = true;
            state = RECEIVING;
        }
    }

    /** Refuses the offer: that phone is told no, its token stops working, and another phone may pair. */
    void deny() {
        synchronized (lock) {
            if (state != ASKING) return;
            deniedToken = token;
            token = null;
            peer = null;
            offer = null;
            allowed = false;
            state = WAITING;
        }
    }

    void stop(String reason) {
        boolean was;
        synchronized (lock) {
            was = running;
            running = false;
            if (state != DONE) state = STOPPED;
            token = null;
        }
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
        if (was) listener.onStopped(reason);
    }

    private void loop() {
        while (running) {
            if (System.currentTimeMillis() > deadline) {
                stop(STOP_TIMEOUT);
                break;
            }
            Socket s;
            try {
                s = socket.accept();
            } catch (SocketTimeoutException e) {
                continue;
            } catch (IOException e) {
                if (running) stop(STOP_ERROR);
                break;
            }
            try {
                s.setSoTimeout(15000);
                handle(s);
            } catch (IOException | RuntimeException ignored) {
                // A broken connection only ends that request.
            } finally {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------ HTTP

    /** One parsed request: method, path, query and lower-case headers. Bodies are read by the handler. */
    static final class Request {
        String method;
        String path;
        final Map<String, String> query = new HashMap<>();
        final Map<String, String> headers = new HashMap<>();

        long contentLength() {
            String v = headers.get("content-length");
            if (v == null) return -1;
            try {
                return Long.parseLong(v.trim());
            } catch (NumberFormatException e) {
                return -2;
            }
        }

        /** Reads the request line and headers: at most 8 KB and 40 headers. Null on anything malformed. */
        static Request read(InputStream in) throws IOException {
            Request r = new Request();
            String line = line(in, 2048);
            if (line == null) return null;
            String[] parts = line.split(" ");
            if (parts.length != 3 || !parts[2].startsWith("HTTP/1.")) return null;
            r.method = parts[0];
            String target = parts[1];
            if (!target.startsWith("/")) return null;
            int q = target.indexOf('?');
            r.path = q >= 0 ? target.substring(0, q) : target;
            if (q >= 0) {
                for (String pair : target.substring(q + 1).split("&")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) r.query.put(pair.substring(0, eq), pair.substring(eq + 1));
                }
            }
            int total = line.length();
            for (int n = 0; ; n++) {
                String h = line(in, 4096);
                if (h == null) return null;
                if (h.isEmpty()) break;
                total += h.length();
                if (n >= 40 || total > 8192) return null;
                int colon = h.indexOf(':');
                if (colon <= 0) return null;
                r.headers.put(h.substring(0, colon).trim().toLowerCase(Locale.ROOT), h.substring(colon + 1).trim());
            }
            return r;
        }

        private static String line(InputStream in, int max) throws IOException {
            StringBuilder b = new StringBuilder();
            while (true) {
                int c = in.read();
                if (c < 0) return null;
                if (c == '\n') break;
                if (c != '\r') b.append((char) c);
                if (b.length() > max) return null;
            }
            return b.toString();
        }
    }

    private void handle(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream(), 16 * 1024);
        OutputStream out = s.getOutputStream();
        Request r = Request.read(in);
        if (r == null) {
            send(out, 400, "application/json", json("error", "Bad request"));
            return;
        }
        // Only requests addressed to this TV by its address: no other host name may lead here.
        String h = r.headers.get("host");
        if (h == null || !h.equalsIgnoreCase(host)) {
            send(out, 403, "application/json", json("error", "Forbidden"));
            return;
        }
        String origin = r.headers.get("origin");
        if (origin != null && !origin.equalsIgnoreCase("http://" + host)) {
            send(out, 403, "application/json", json("error", "Forbidden"));
            return;
        }
        String from = s.getInetAddress().getHostAddress();
        if ("GET".equals(r.method) && !r.path.startsWith("/api/")) {
            byte[] page = pages.get(r.path);
            if (page == null) {
                send(out, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String type = r.path.endsWith(".js") ? "text/javascript" : r.path.endsWith(".css") ? "text/css"
                    : "text/html";
            send(out, 200, type + "; charset=utf-8", page);
            return;
        }
        switch (r.method + " " + r.path) {
            case "POST /api/pair":
                pair(r, in, out, from);
                break;
            case "POST /api/offer":
                offer(r, in, out, from);
                break;
            case "GET /api/status":
                status(r, out, from);
                break;
            case "PUT /api/file":
                file(r, in, out, from);
                break;
            case "POST /api/finish":
                finish(r, out, from);
                break;
            default:
                send(out, 404, "application/json", json("error", "Not found"));
        }
    }

    private void pair(Request r, InputStream in, OutputStream out, String from) throws IOException {
        String body = body(r, in, 64);
        if (body == null) {
            send(out, 400, "application/json", json("error", "Bad request"));
            return;
        }
        String typed = body.trim();
        String answer;
        int status;
        boolean stopAfter = false;
        synchronized (lock) {
            if (!running || state == DONE || state == STOPPED) {
                status = 410;
                answer = "{\"error\":\"stopped\"}";
            } else if (token != null) {
                // One phone at a time.
                status = 409;
                answer = "{\"error\":\"busy\"}";
            } else if (MessageDigest.isEqual(typed.getBytes(StandardCharsets.UTF_8),
                    code.getBytes(StandardCharsets.UTF_8))) {
                byte[] t = new byte[16];
                random.nextBytes(t);
                token = hex(t);
                peer = from;
                deniedToken = null;
                status = 200;
                answer = "{\"token\":\"" + token + "\"}";
            } else {
                triesLeft--;
                status = 403;
                answer = "{\"error\":\"wrong\",\"left\":" + Math.max(0, triesLeft) + "}";
                stopAfter = triesLeft <= 0;
            }
        }
        if (status == 403) {
            // Slows guessing down further.
            try {
                Thread.sleep(800);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        send(out, status, "application/json", answer.getBytes(StandardCharsets.UTF_8));
        if (stopAfter) stop(STOP_TRIES);
    }

    /** True for a request carrying the paired phone's token, from the paired phone's address. */
    private boolean authorised(Request r, String from) {
        String t = r.headers.get("x-nova-token");
        return t != null && token != null && peer != null && peer.equals(from)
                && MessageDigest.isEqual(t.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    private void offer(Request r, InputStream in, OutputStream out, String from) throws IOException {
        String body = body(r, in, 16 * 1024);
        Offer o;
        String problem;
        synchronized (lock) {
            if (!running) {
                send(out, 410, "application/json", json("error", "stopped"));
                return;
            }
            if (!authorised(r, from)) {
                send(out, 401, "application/json", json("error", "Pair again"));
                return;
            }
            if (offer != null) {
                send(out, 409, "application/json", json("error", "Already offered"));
                return;
            }
            o = parseOffer(body, from);
            problem = o == null ? "Bad list of files" : check(o);
            if (problem == null) {
                offer = o;
                received = new boolean[o.count()];
                state = ASKING;
            }
        }
        if (problem != null) {
            send(out, 400, "application/json", json("error", problem));
            return;
        }
        send(out, 200, "application/json", "{\"state\":\"waiting\"}".getBytes(StandardCharsets.UTF_8));
        listener.onOffer(o);
    }

    static Offer parseOffer(String body, String from) {
        if (body == null) return null;
        try {
            Map<String, Object> m = Json.object(Json.parse(body));
            String use = Json.str(m, "use");
            if (!USE_ART.equals(use) && !USE_WALLPAPER.equals(use)) return null;
            List<String> names = new ArrayList<>();
            List<Long> sizes = new ArrayList<>();
            for (Object f : Json.list(m.get("files"))) {
                Map<String, Object> e = Json.object(f);
                double size = Json.num(e, "size", -1);
                if (size < 1 || size != Math.floor(size)) return null;
                names.add(safeName(Json.str(e, "name")));
                sizes.add((long) size);
            }
            return new Offer(from, use, names, sizes);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Null when the offer is within the limits, or the reason it is not. */
    static String check(Offer o) {
        if (o.count() == 0) return "No files";
        if (o.count() > MAX_FILES) return "At most 20 images at a time";
        for (long size : o.sizes) {
            if (size > MAX_FILE) return "An image is larger than 40 MB";
        }
        if (o.total > MAX_TOTAL) return "At most 300 MB at a time";
        return null;
    }

    /** A file name safe to show: no path, no control characters, at most 80 characters. */
    static String safeName(String name) {
        if (name == null) return "image";
        String n = name;
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n.length() && b.length() < 80; k++) {
            char c = n.charAt(k);
            if (c >= 0x20 && c != 0x7f && c != '<' && c != '>' && c != '"' && c != '\\') b.append(c);
        }
        String clean = b.toString().trim();
        return clean.isEmpty() || clean.equals(".") || clean.equals("..") ? "image" : clean;
    }

    private void status(Request r, OutputStream out, String from) throws IOException {
        String t = r.headers.get("x-nova-token");
        String answer;
        synchronized (lock) {
            if (t != null && deniedToken != null && MessageDigest.isEqual(t.getBytes(StandardCharsets.UTF_8),
                    deniedToken.getBytes(StandardCharsets.UTF_8))) {
                answer = "denied";
            } else if (!running || state == STOPPED) {
                answer = "stopped";
            } else if (!authorised(r, from)) {
                send(out, 401, "application/json", json("error", "Pair again"));
                return;
            } else if (state == DONE) {
                answer = "done";
            } else if (allowed) {
                answer = "allowed";
            } else {
                answer = "waiting";
            }
        }
        send(out, 200, "application/json", ("{\"state\":\"" + answer + "\"}").getBytes(StandardCharsets.UTF_8));
    }

    private void file(Request r, InputStream in, OutputStream out, String from) throws IOException {
        int index;
        long expected;
        String name;
        String use;
        synchronized (lock) {
            if (!authorised(r, from) || !allowed || offer == null || state != RECEIVING) {
                send(out, 401, "application/json", json("error", "Not allowed"));
                return;
            }
            try {
                index = Integer.parseInt(r.query.get("i"));
            } catch (NumberFormatException e) {
                index = -1;
            }
            if (index < 0 || index >= offer.count() || received[index]) {
                send(out, 400, "application/json", json("error", "Unexpected file"));
                return;
            }
            expected = offer.sizes.get(index);
            name = offer.names.get(index);
            use = offer.use;
        }
        long length = r.contentLength();
        if (length <= 0 || length != expected || length > MAX_FILE) {
            send(out, 400, "application/json", json("error", "Size does not match"));
            return;
        }
        File temp = File.createTempFile("upload-", ".part", tempDir);
        try {
            byte[] head = new byte[16];
            int headLen = 0;
            long left = length;
            byte[] buf = new byte[64 * 1024];
            try (OutputStream os = new FileOutputStream(temp)) {
                while (left > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) throw new IOException("short body");
                    if (headLen < head.length) {
                        int k = Math.min(n, head.length - headLen);
                        System.arraycopy(buf, 0, head, headLen, k);
                        headLen += k;
                    }
                    os.write(buf, 0, n);
                    left -= n;
                    synchronized (lock) {
                        if (!running) throw new IOException("stopped");
                    }
                    listener.onProgress(filesDone, offer.count(), bytesDone + (length - left), offer.total);
                }
            }
            if (sniff(head, headLen) == null) {
                send(out, 415, "application/json", json("error", "Only JPG, PNG and WebP images"));
                return;
            }
            String kept = listener.onFile(temp, index, name, use);
            synchronized (lock) {
                received[index] = true;
                filesDone++;
                bytesDone += length;
                if (kept != null) imported++;
            }
            listener.onProgress(filesDone, offer.count(), bytesDone, offer.total);
            if (kept == null) {
                send(out, 422, "application/json", json("error", name + " could not be read as an image"));
            } else {
                send(out, 200, "application/json", "{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
            }
        } finally {
            if (temp.exists() && !temp.delete()) temp.deleteOnExit();
        }
    }

    private void finish(Request r, OutputStream out, String from) throws IOException {
        int count;
        synchronized (lock) {
            if (!authorised(r, from) || !allowed) {
                send(out, 401, "application/json", json("error", "Not allowed"));
                return;
            }
            state = DONE;
            count = imported;
        }
        send(out, 200, "application/json", "{\"state\":\"done\"}".getBytes(StandardCharsets.UTF_8));
        listener.onFinished(count);
        stop(STOP_DONE);
    }

    /** "jpeg", "png" or "webp" from a file's first bytes; null for anything else. */
    static String sniff(byte[] b, int n) {
        if (n >= 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) return "jpeg";
        if (n >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G' && b[4] == 0x0d
                && b[5] == 0x0a && b[6] == 0x1a && b[7] == 0x0a) {
            return "png";
        }
        if (n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E'
                && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private static String body(Request r, InputStream in, int max) throws IOException {
        long n = r.contentLength();
        if (n < 0 || n > max) return null;
        byte[] b = new byte[(int) n];
        int off = 0;
        while (off < n) {
            int k = in.read(b, off, (int) n - off);
            if (k < 0) return null;
            off += k;
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    private static byte[] json(String key, String value) {
        return ("{" + Json.quote(key) + ":" + Json.quote(value) + "}").getBytes(StandardCharsets.UTF_8);
    }

    private static void send(OutputStream out, int status, String type, byte[] body) throws IOException {
        String reason = status == 200 ? "OK" : status == 404 ? "Not Found" : status == 403 ? "Forbidden" : "Error";
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        String h = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "X-Frame-Options: DENY\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; "
                + "img-src 'self' blob:; connect-src 'self'; form-action 'none'; frame-ancestors 'none'; "
                + "base-uri 'none'\r\n"
                + "Connection: close\r\n\r\n";
        head.write(h.getBytes(StandardCharsets.US_ASCII));
        out.write(head.toByteArray());
        out.write(body);
        out.flush();
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x & 0xff));
        return s.toString();
    }
}
