package com.dirty.init.initkit;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class LocalApiServer {
    public interface Bridge {
        JSONObject getStatusJson();
        void execCommand(String cmd, InitShellClient.Callback cb);
        String triggerDeploy(String payloadKey);
        void runHwAction(String action, InitShellClient.Callback cb);
    }

    private final Config config;
    private final Bridge bridge;
    private volatile ServerSocket server;
    private volatile boolean running = false;

    public LocalApiServer(Config config, Bridge bridge) {
        this.config = config;
        this.bridge = bridge;
    }

    public boolean isRunning() {
        return running;
    }

    public synchronized boolean start() {
        if (running) return true;
        int port = config.getApiPort();
        try {
            server = new ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"));
            running = true;
            Thread t = new Thread(this::acceptLoop, "initkit-api");
            t.setDaemon(true);
            t.start();
            return true;
        } catch (Throwable e) {
            running = false;
            return false;
        }
    }

    public synchronized void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (Exception ignored) {
        }
        server = null;
    }

    private void acceptLoop() {
        while (running && server != null && !server.isClosed()) {
            try {
                Socket sock = server.accept();
                Thread worker = new Thread(() -> handle(sock), "initkit-api-req");
                worker.setDaemon(true);
                worker.start();
            } catch (Exception ignored) {
                if (!running) break;
            }
        }
    }

    private void handle(Socket sock) {
        try (Socket s = sock) {
            s.setSoTimeout(15000);
            BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String reqLine = br.readLine();
            if (reqLine == null) return;
            String[] parts = reqLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "GET";
            String path = parts.length > 1 ? parts[1] : "/";

            int contentLength = 0;
            String auth = "";
            String line;
            while ((line = br.readLine()) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    String k = line.substring(0, colon).trim().toLowerCase();
                    String v = line.substring(colon + 1).trim();
                    if ("content-length".equals(k)) {
                        try { contentLength = Integer.parseInt(v); } catch (Exception ignored) {}
                    } else if ("authorization".equals(k)) {
                        auth = v;
                    }
                }
            }

            String expected = "Bearer " + config.getApiToken();
            if (!expected.equals(auth)) {
                sendJson(s.getOutputStream(), 401, "{\"ok\":false,\"error\":\"unauthorized\"}");
                return;
            }

            String body = "";
            if (contentLength > 0 && contentLength <= 65536) {
                char[] buf = new char[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = br.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body = new String(buf, 0, read);
            }

            if ("/ping".equals(path)) {
                sendJson(s.getOutputStream(), 200, "{\"ok\":true,\"app\":\"InitKit\",\"version\":\"2.2.1\"}");
            } else if ("/status".equals(path)) {
                sendJson(s.getOutputStream(), 200, bridge.getStatusJson().toString());
            } else if ("POST".equals(method) && "/exec".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                String cmd = req.optString("cmd", "");
                CountDownLatch latch = new CountDownLatch(1);
                AtomicReference<String> outRef = new AtomicReference<>("");
                AtomicReference<Boolean> okRef = new AtomicReference<>(false);
                bridge.execCommand(cmd, (out, ok) -> {
                    outRef.set(out != null ? out : "");
                    okRef.set(ok);
                    latch.countDown();
                });
                latch.await(14, TimeUnit.SECONDS);
                JSONObject resp = new JSONObject();
                resp.put("ok", okRef.get());
                resp.put("output", outRef.get());
                sendJson(s.getOutputStream(), 200, resp.toString());
            } else if ("POST".equals(method) && "/deploy".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                String payload = req.optString("payload", "chan");
                String msg = bridge.triggerDeploy(payload);
                JSONObject resp = new JSONObject();
                resp.put("ok", true);
                resp.put("message", msg);
                sendJson(s.getOutputStream(), 200, resp.toString());
            } else if ("POST".equals(method) && "/hw".equals(path)) {
                JSONObject req = body.isEmpty() ? new JSONObject() : new JSONObject(body);
                String action = req.optString("action", "status");
                CountDownLatch latch = new CountDownLatch(1);
                AtomicReference<String> outRef = new AtomicReference<>("");
                AtomicReference<Boolean> okRef = new AtomicReference<>(false);
                bridge.runHwAction(action, (out, ok) -> {
                    outRef.set(out != null ? out : "");
                    okRef.set(ok);
                    latch.countDown();
                });
                latch.await(14, TimeUnit.SECONDS);
                JSONObject resp = new JSONObject();
                resp.put("ok", okRef.get());
                resp.put("output", outRef.get());
                sendJson(s.getOutputStream(), 200, resp.toString());
            } else {
                sendJson(s.getOutputStream(), 404, "{\"ok\":false,\"error\":\"not_found\"}");
            }
        } catch (Throwable ignored) {
        }
    }

    private void sendJson(OutputStream out, int code, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "OK" : (code == 401 ? "Unauthorized" : "Not Found");
        String header = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }
}
