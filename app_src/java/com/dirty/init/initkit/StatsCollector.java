package com.dirty.init.initkit;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public final class StatsCollector {
    private final Context ctx;
    private final String cachedModel;
    private final String cachedAndroid;
    private final String cachedKernel;

    public StatsCollector(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.cachedModel = Build.MANUFACTURER + " " + Build.MODEL;
        this.cachedAndroid = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        String k = System.getProperty("os.version");
        this.cachedKernel = (k != null && !k.isEmpty()) ? k : "aarch64";
    }

    public DeviceStats collect() {
        DeviceStats s = new DeviceStats();
        s.deviceModel = cachedModel;
        s.androidVersion = cachedAndroid;
        s.kernelVersion = cachedKernel;
        s.channelExists = new File("/dev/di_in").exists() && new File("/dev/di_out").exists();

        // CPU clusters (Kirin 990: policy0=cpu0, policy1=cpu4, policy2=cpu6; fallback to policy0/1/2)
        int[] c0 = readPolicyFreq(new String[]{
                "/sys/devices/system/cpu/cpufreq/policy0",
                "/sys/devices/system/cpu/cpu0/cpufreq"
        });
        int[] c1 = readPolicyFreq(new String[]{
                "/sys/devices/system/cpu/cpufreq/policy4",
                "/sys/devices/system/cpu/cpufreq/policy1",
                "/sys/devices/system/cpu/cpu4/cpufreq"
        });
        int[] c2 = readPolicyFreq(new String[]{
                "/sys/devices/system/cpu/cpufreq/policy6",
                "/sys/devices/system/cpu/cpufreq/policy2",
                "/sys/devices/system/cpu/cpu6/cpufreq",
                "/sys/devices/system/cpu/cpu7/cpufreq"
        });
        s.cpu0CurKhz = c0[0]; s.cpu0MaxKhz = c0[1];
        s.cpu1CurKhz = c1[0]; s.cpu1MaxKhz = c1[1];
        s.cpu2CurKhz = c2[0]; s.cpu2MaxKhz = c2[1];

        // Memory
        readMemInfo(s);

        // Battery & Battery temp
        readBattery(s);

        // SoC temp (fallback to battery temp if thermal_zone restricted by SELinux)
        s.tempCelsius = readSocTemp();
        if (s.tempCelsius < 0 && s.batteryTempC > 0) {
            s.tempCelsius = s.batteryTempC;
        }

        // ADB port & SELinux
        s.adbPort = getProp("service.adb.tcp.port");
        String enf = readFirstLine("/sys/fs/selinux/enforce");
        if ("1".equals(enf)) {
            s.selinuxMode = "Enforcing (强制)";
        } else if ("0".equals(enf)) {
            s.selinuxMode = "Permissive (宽容)";
        } else {
            s.selinuxMode = "Enforcing / 受限";
        }
        return s;
    }

    public static int[] readAvailableFreqs(int clusterIdx) {
        String[][] paths = {
                {"/sys/devices/system/cpu/cpufreq/policy0/scaling_available_frequencies",
                 "/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_frequencies"},
                {"/sys/devices/system/cpu/cpufreq/policy4/scaling_available_frequencies",
                 "/sys/devices/system/cpu/cpufreq/policy1/scaling_available_frequencies",
                 "/sys/devices/system/cpu/cpu4/cpufreq/scaling_available_frequencies"},
                {"/sys/devices/system/cpu/cpufreq/policy6/scaling_available_frequencies",
                 "/sys/devices/system/cpu/cpufreq/policy2/scaling_available_frequencies",
                 "/sys/devices/system/cpu/cpu6/cpufreq/scaling_available_frequencies"}
        };
        int[][] defaults = {
                {554000, 826000, 1095000, 1344000, 1556000, 1748000, 1954000},
                {826000, 1114000, 1402000, 1690000, 1959000, 2093000, 2362000},
                {1546000, 1805000, 2016000, 2228000, 2477000, 2669000, 2861000}
        };
        int idx = Math.max(0, Math.min(2, clusterIdx));
        for (String p : paths[idx]) {
            String line = readFirstLine(p);
            if (line != null && !line.isEmpty()) {
                String[] parts = line.trim().split("\\s+");
                List<Integer> list = new ArrayList<>();
                for (String s : parts) {
                    try {
                        int v = Integer.parseInt(s);
                        if (v > 0) list.add(v);
                    } catch (Exception ignored) {
                    }
                }
                if (!list.isEmpty()) {
                    int[] out = new int[list.size()];
                    for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
                    return out;
                }
            }
        }
        return defaults[idx];
    }

    private int[] readPolicyFreq(String[] dirs) {
        for (String d : dirs) {
            int cur = readInt(d + "/scaling_cur_freq");
            int max = readInt(d + "/scaling_max_freq");
            if (cur > 0 || max > 0) {
                return new int[]{cur, max};
            }
        }
        return new int[]{0, 0};
    }

    private void readMemInfo(DeviceStats s) {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) {
                    s.memTotalMb = parseKb(line) / 1024;
                } else if (line.startsWith("MemAvailable:")) {
                    s.memAvailMb = parseKb(line) / 1024;
                }
                if (s.memTotalMb > 0 && s.memAvailMb > 0) break;
            }
        } catch (Exception ignored) {
        }
    }

    private long parseKb(String line) {
        String[] p = line.trim().split("\\s+");
        if (p.length >= 2) {
            try {
                return Long.parseLong(p[1]);
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    private void readBattery(DeviceStats s) {
        try {
            Intent intent = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    s.batteryPct = (level * 100) / scale;
                }
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                s.batteryCharging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);
                int temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (temp > 0) {
                    s.batteryTempC = temp / 10.0f;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private float readSocTemp() {
        for (int i = 0; i < 12; i++) {
            int raw = readInt("/sys/class/thermal/thermal_zone" + i + "/temp");
            if (raw > 15000 && raw < 120000) {
                return raw / 1000.0f;
            } else if (raw > 15 && raw < 120) {
                return raw;
            }
        }
        return -1f;
    }

    private static int readInt(String path) {
        String s = readFirstLine(path);
        if (s == null || s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static String readFirstLine(String path) {
        File f = new File(path);
        if (!f.canRead()) return null;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String l = br.readLine();
            return l != null ? l.trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static String getProp(String key) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/getprop", key});
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line = br.readLine();
                p.waitFor();
                return line != null ? line.trim() : "";
            }
        } catch (Exception e) {
            return "";
        }
    }
}
