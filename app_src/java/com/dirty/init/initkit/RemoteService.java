package com.dirty.init.initkit;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class RemoteService {
    public static final String REPO_OWNER = "nekomi66";
    public static final String REPO_NAME = "initkit";
    public static final String REPO_URL = "https://github.com/nekomi66/initkit";
    public static final String RELEASES_URL = REPO_URL + "/releases";
    public static final String CHANGELOG_URL = REPO_URL + "/blob/main/CHANGELOG.md";
    public static final String ISSUES_URL = REPO_URL + "/issues";
    public static final String UPSTREAM_URL = "https://github.com/chenwentao123456/dirtyinit";
    public static final String UPSTREAM_TOOL_URL = "https://github.com/chenwentao123456/dirtyinit-tool";

    public static final String NOTICE_URL =
            "https://raw.githubusercontent.com/nekomi66/initkit/main/txt/notice.txt";
    public static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/nekomi66/initkit/releases/latest";

    public static final class Notice {
        public boolean enabled = true;
        public String id = "";
        public String title = "系统公告";
        public String date = "";
        public String body = "";
    }

    public static final class UpdateInfo {
        public String latestVersion = "";
        public String releaseTitle = "";
        public String notes = "";
        public String releaseUrl = REPO_URL + "/releases";
        public String apkUrl = "";
        public boolean hasUpdate = false;
    }

    public interface NoticeCallback {
        void onResult(Notice notice, String error);
    }

    public interface UpdateCallback {
        void onResult(UpdateInfo info, String error);
    }

    public static void fetchNoticeAsync(NoticeCallback cb) {
        Thread t = new Thread(() -> {
            try {
                String raw = httpGet(NOTICE_URL, 8000);
                Notice n = parseNotice(raw);
                if (cb != null) cb.onResult(n, null);
            } catch (Throwable e) {
                if (cb != null) cb.onResult(null, e.getMessage());
            }
        }, "initkit-notice");
        t.setDaemon(true);
        t.start();
    }

    public static Notice parseNotice(String raw) {
        Notice n = new Notice();
        if (raw == null) {
            n.enabled = false;
            return n;
        }
        String text = raw.replace("\r\n", "\n").trim();
        if (text.isEmpty()) {
            n.enabled = false;
            return n;
        }
        int sep = text.indexOf("\n---\n");
        if (sep >= 0) {
            String header = text.substring(0, sep);
            n.body = text.substring(sep + 5).trim();
            for (String line : header.split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                String k = line.substring(0, eq).trim().toLowerCase();
                String v = line.substring(eq + 1).trim();
                if ("enabled".equals(k)) {
                    n.enabled = !"false".equalsIgnoreCase(v) && !"0".equals(v);
                } else if ("id".equals(k)) {
                    n.id = v;
                } else if ("title".equals(k)) {
                    if (!v.isEmpty()) n.title = v;
                } else if ("date".equals(k)) {
                    n.date = v;
                }
            }
        } else {
            // Plain text fallback
            n.title = "仓库公告";
            n.body = text;
            n.id = String.valueOf(text.hashCode());
        }
        if (n.body.isEmpty()) {
            n.enabled = false;
        }
        return n;
    }

    public static void checkUpdateAsync(String currentVersion, UpdateCallback cb) {
        Thread t = new Thread(() -> {
            try {
                String raw = httpGet(LATEST_RELEASE_API, 9000);
                JSONObject json = new JSONObject(raw);
                UpdateInfo info = new UpdateInfo();
                info.latestVersion = json.optString("tag_name", "").trim();
                info.releaseTitle = json.optString("name", info.latestVersion).trim();
                info.notes = json.optString("body", "").trim();
                info.releaseUrl = json.optString("html_url", REPO_URL + "/releases");

                JSONArray assets = json.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "");
                        String dl = a.optString("browser_download_url", "");
                        if (name.startsWith("InitKit") && name.endsWith(".apk")) {
                            info.apkUrl = dl;
                            break;
                        }
                        if (info.apkUrl.isEmpty() && name.endsWith(".apk")) {
                            info.apkUrl = dl;
                        }
                    }
                }
                info.hasUpdate = compareSemver(info.latestVersion, currentVersion) > 0;
                if (cb != null) cb.onResult(info, null);
            } catch (Throwable e) {
                if (cb != null) cb.onResult(null, e.getMessage());
            }
        }, "initkit-update");
        t.setDaemon(true);
        t.start();
    }

    public static int compareSemver(String remote, String local) {
        int[] r = parseVer(remote);
        int[] l = parseVer(local);
        for (int i = 0; i < 3; i++) {
            if (r[i] != l[i]) return Integer.compare(r[i], l[i]);
        }
        return 0;
    }

    private static int[] parseVer(String s) {
        int[] out = {0, 0, 0};
        if (s == null) return out;
        String clean = s.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) {
            clean = clean.substring(1);
        }
        int dash = clean.indexOf('-');
        if (dash >= 0) clean = clean.substring(0, dash);
        String[] parts = clean.split("\\.");
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            try {
                out[i] = Integer.parseInt(parts[i].replaceAll("[^0-9]", ""));
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(timeoutMs);
        conn.setReadTimeout(timeoutMs);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "InitKit-Android/2.2.1");
        conn.setRequestProperty("Accept", "application/vnd.github+json, text/plain, */*");
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            throw new RuntimeException("HTTP " + code);
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
        } finally {
            conn.disconnect();
        }
        return sb.toString();
    }
}
