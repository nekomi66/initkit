package com.dirty.init.initkit;

public final class DeviceStats {
    public String deviceModel = "";
    public String androidVersion = "";
    public String kernelVersion = "";
    public String selinuxMode = "未知";
    public String adbPort = "";
    public boolean channelExists = false;

    public int cpu0CurKhz = 0;
    public int cpu0MaxKhz = 0;
    public int cpu1CurKhz = 0;
    public int cpu1MaxKhz = 0;
    public int cpu2CurKhz = 0;
    public int cpu2MaxKhz = 0;

    public float tempCelsius = -1f;
    public long memTotalMb = 0;
    public long memAvailMb = 0;
    public int batteryPct = -1;
    public boolean batteryCharging = false;
    public float batteryTempC = -1f;

    public int memUsedPercent() {
        if (memTotalMb <= 0) return 0;
        long used = Math.max(0, memTotalMb - memAvailMb);
        return (int) Math.min(100, (used * 100) / memTotalMb);
    }

    public boolean isAdbTcpActive() {
        return "5555".equals(adbPort) || (adbPort != null && !adbPort.isEmpty() && !"-1".equals(adbPort) && !"0".equals(adbPort));
    }

    public static String fmtGhz(int khz) {
        if (khz <= 0) return "--";
        return String.format("%.2f GHz", khz / 1_000_000.0);
    }
}
