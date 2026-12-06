package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The Phone Upload protocol, end to end over a real socket on this machine. */
public class UploadServerTest {
    private final List<String> events = Collections.synchronizedList(new ArrayList<String>());
    private UploadServer server;
    private File dir;
    private int port;
    private String host;

    private final UploadServer.Listener listener = new UploadServer.Listener() {
        @Override
        public void onOffer(UploadServer.Offer offer) {
            events.add("offer " + offer.count() + " " + offer.use + " " + offer.total);
        }

        @Override
        public String onFile(File temp, int index, String name, String use) {
            events.add("file " + index + " " + name + " " + temp.length());
            return "ok";
        }

        @Override
        public void onProgress(int filesDone, int filesTotal, long bytesDone, long bytesTotal) {
        }

        @Override
        public void onFinished(int imported) {
            events.add("finished " + imported);
        }

        @Override
        public void onStopped(String reason) {
            events.add("stopped " + reason);
        }
    };

    @Before
    public void setUp() throws Exception {
        dir = Files.createTempDirectory("upload").toFile();
        Map<String, byte[]> pages = new HashMap<>();
        pages.put("/", "<html>page</html>".getBytes(StandardCharsets.UTF_8));
        server = new UploadServer(dir, listener, new SecureRandom(), pages);
        InetAddress lo = InetAddress.getLoopbackAddress();
        port = server.start(lo, 18080);
        host = lo.getHostAddress() + ":" + port;
    }

    @After
    public void tearDown() {
        server.stop(UploadServer.STOP_USER);
        File[] left = dir.listFiles();
        assertTrue("no temporary files are left behind", left == null || left.length == 0);
        dir.delete();
    }

    private static final class Response {
        int status;
        String head;
        String body;
    }

    private Response call(String method, String path, String hostHeader, String token, byte[] body,
                          Long declaredLength) throws Exception {
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            s.setSoTimeout(10000);
            StringBuilder req = new StringBuilder(method + " " + path + " HTTP/1.1\r\n");
            if (hostHeader != null) req.append("Host: ").append(hostHeader).append("\r\n");
            if (token != null) req.append("X-Nova-Token: ").append(token).append("\r\n");
            long len = declaredLength != null ? declaredLength : body != null ? body.length : -1;
            if (len >= 0) req.append("Content-Length: ").append(len).append("\r\n");
            req.append("\r\n");
            OutputStream out = s.getOutputStream();
            out.write(req.toString().getBytes(StandardCharsets.US_ASCII));
            if (body != null) out.write(body);
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
            String text = new String(all.toByteArray(), StandardCharsets.UTF_8);
            Response r = new Response();
            int split = text.indexOf("\r\n\r\n");
            r.head = text.substring(0, split);
            r.body = text.substring(split + 4);
            r.status = Integer.parseInt(r.head.substring(9, 12));
            return r;
        }
    }

    private Response call(String method, String path, String token, String body) throws Exception {
        return call(method, path, host, token, body == null ? null : body.getBytes(StandardCharsets.UTF_8), null);
    }

    private static String field(String json, String key) {
        Matcher m = Pattern.compile("\"" + key + "\":\"?([^\",}]*)").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static byte[] jpeg(int size) {
        byte[] b = new byte[size];
        b[0] = (byte) 0xff;
        b[1] = (byte) 0xd8;
        b[2] = (byte) 0xff;
        return b;
    }

    @Test
    public void servesThePageOnlyToItsOwnAddress() throws Exception {
        Response page = call("GET", "/", null, null);
        assertEquals(200, page.status);
        assertEquals("<html>page</html>", page.body);
        assertTrue(page.head.contains("Content-Security-Policy: default-src 'none'"));
        assertTrue(page.head.contains("Cache-Control: no-store"));
        assertEquals("another host name (DNS rebinding)", 403,
                call("GET", "/", "evil.example:" + port, null, null, null).status);
        assertEquals("no host", 403, call("GET", "/", null, null, null, null).status);
        assertEquals(404, call("GET", "/../secret", null, null).status);
        assertTrue(server.url().endsWith("/#" + server.code()));
    }

    @Test
    public void wholeTransferNeedsCodeApprovalAndToken() throws Exception {
        Response wrong = call("POST", "/api/pair", null, server.code().equals("000000") ? "111111" : "000000");
        assertEquals(403, wrong.status);
        assertEquals("4", field(wrong.body, "left"));
        Response paired = call("POST", "/api/pair", null, server.code());
        assertEquals(200, paired.status);
        String token = field(paired.body, "token");
        assertNotNull(token);
        assertEquals("128-bit token", 32, token.length());
        assertEquals("one phone at a time", 409, call("POST", "/api/pair", null, server.code()).status);

        assertEquals(401, call("GET", "/api/status", "bad", null).status);
        assertEquals("waiting", field(call("GET", "/api/status", token, null).body, "state"));

        String tooMany = "{\"use\":\"art\",\"files\":[{\"name\":\"a.jpg\",\"size\":41943041}]}";
        assertEquals(400, call("POST", "/api/offer", token, tooMany).status);
        String offer = "{\"use\":\"art\",\"files\":[{\"name\":\"../../a.jpg\",\"size\":100},"
                + "{\"name\":\"b.txt\",\"size\":50}]}";
        assertEquals(200, call("POST", "/api/offer", token, offer).status);
        assertEquals("offer 2 art 150", events.get(0));
        assertEquals(UploadServer.ASKING, server.state());

        byte[] img = jpeg(100);
        assertEquals("nothing before Allow", 401,
                call("PUT", "/api/file?i=0", host, token, img, null).status);
        server.allow();
        assertEquals("allowed", field(call("GET", "/api/status", token, null).body, "state"));

        assertEquals("size must match the offer", 400,
                call("PUT", "/api/file?i=0", host, token, jpeg(99), null).status);
        assertEquals("only images", 415,
                call("PUT", "/api/file?i=1", host, token, new byte[50], null).status);
        assertEquals(200, call("PUT", "/api/file?i=0", host, token, img, null).status);
        assertTrue(events.contains("file 0 a.jpg 100"));
        assertEquals("each file once", 400, call("PUT", "/api/file?i=0", host, token, img, null).status);
        assertEquals("no token", 401, call("PUT", "/api/file?i=1", host, null, jpeg(50), null).status);

        assertEquals(200, call("POST", "/api/finish", token, "").status);
        assertTrue(events.contains("finished 1"));
        assertTrue(events.contains("stopped done"));
        assertFalse(server.running());
    }

    @Test
    public void denyingSendsThePhoneAwayAndLetsAnotherPair() throws Exception {
        String token = field(call("POST", "/api/pair", null, server.code()).body, "token");
        assertEquals(200, call("POST", "/api/offer", token,
                "{\"use\":\"wallpaper\",\"files\":[{\"name\":\"w.png\",\"size\":10}]}").status);
        server.deny();
        assertEquals("denied", field(call("GET", "/api/status", token, null).body, "state"));
        assertEquals(401, call("POST", "/api/offer", token,
                "{\"use\":\"art\",\"files\":[{\"name\":\"w.png\",\"size\":10}]}").status);
        assertEquals(UploadServer.WAITING, server.state());
        assertEquals(200, call("POST", "/api/pair", null, server.code()).status);
    }

    @Test
    public void fiveWrongCodesTurnItOff() throws Exception {
        String bad = server.code().equals("000000") ? "111111" : "000000";
        for (int i = 0; i < UploadServer.MAX_TRIES; i++) {
            assertEquals(403, call("POST", "/api/pair", null, bad).status);
        }
        Thread.sleep(100);
        assertFalse(server.running());
        assertTrue(events.contains("stopped tries"));
    }

    @Test
    public void malformedRequestsAreRefused() throws Exception {
        assertNull(UploadServer.Request.read(new java.io.ByteArrayInputStream(
                "GET http://x/ HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII))));
        StringBuilder huge = new StringBuilder("GET / HTTP/1.1\r\n");
        for (int i = 0; i < 50; i++) huge.append("X-").append(i).append(": y\r\n");
        assertNull(UploadServer.Request.read(new java.io.ByteArrayInputStream(
                huge.append("\r\n").toString().getBytes(StandardCharsets.US_ASCII))));
        assertEquals("image", UploadServer.safeName("../.."));
        assertEquals("a.jpg", UploadServer.safeName("C:\\x\\a.jpg"));
        assertEquals("png", UploadServer.sniff(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a}, 8));
        assertNull(UploadServer.sniff(new byte[]{'G', 'I', 'F', '8'}, 4));
    }
}
