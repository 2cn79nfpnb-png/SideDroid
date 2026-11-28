package com.sidedroid.core;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import java.net.InetAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds an iPhone on the same Wi-Fi through Bonjour.
 *
 * iOS advertises two services that matter here:
 *   _remotepairing._tcp  — the RPPairing listener the tunnel dials (random port)
 *   _apple-mobdev2._tcp  — Wi-Fi sync / lockdownd style access
 *
 * NsdManager only resolves one service at a time, so lookups are queued.
 */
public final class DeviceDiscovery {

    public static final class Device {
        public final String name;
        public final String ip;
        public final int port;
        public final String type;

        Device(String name, String ip, int port, String type) {
            this.name = name;
            this.ip = ip;
            this.port = port;
            this.type = type;
        }

        public String label() {
            return name + "  ·  " + ip + ":" + port + "  ·  " + type;
        }
    }

    public interface Callback {
        void onDevice(Device device);

        void onNote(String note);
    }

    private static final String TYPE_PAIRING = "_remotepairing._tcp.";
    private static final String TYPE_SYNC = "_apple-mobdev2._tcp.";

    private static NsdManager manager;
    private static Callback callback;
    private static final List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
    private static final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    private static final List<String> seen = new ArrayList<>();
    private static boolean resolving;
    private static Handler handler;

    private DeviceDiscovery() {
    }

    public static synchronized void start(Context context, Callback cb) {
        stop();
        callback = cb;
        manager = (NsdManager) context.getApplicationContext()
                .getSystemService(Context.NSD_SERVICE);
        handler = new Handler(Looper.getMainLooper());
        if (manager == null) {
            cb.onNote("这台设备没有 NSD 服务");
            return;
        }
        discover(TYPE_PAIRING, "RPPairing");
        discover(TYPE_SYNC, "Wi-Fi 同步");
        handler.postDelayed(() -> {
            if (callback != null) callback.onNote("搜索结束");
        }, 6000);
    }

    public static synchronized void stop() {
        if (manager != null) {
            for (NsdManager.DiscoveryListener l : listeners) {
                try {
                    manager.stopServiceDiscovery(l);
                } catch (Exception ignored) {
                    // Already stopped.
                }
            }
        }
        listeners.clear();
        pending.clear();
        seen.clear();
        resolving = false;
        callback = null;
        manager = null;
    }

    private static void discover(final String type, final String label) {
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override
            public void onDiscoveryStarted(String serviceType) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo info) {
                synchronized (DeviceDiscovery.class) {
                    pending.add(info);
                    pump();
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo info) {
            }

            @Override
            public void onDiscoveryStopped(String serviceType) {
            }

            @Override
            public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                note(label + " 启动失败：" + errorCode);
            }

            @Override
            public void onStopDiscoveryFailed(String serviceType, int errorCode) {
            }
        };
        listeners.add(listener);
        try {
            manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
        } catch (Exception e) {
            note(label + " 不可用：" + e.getMessage());
        }
    }

    private static void pump() {
        if (resolving || pending.isEmpty() || manager == null) return;
        final NsdServiceInfo info = pending.poll();
        resolving = true;
        try {
            manager.resolveService(info, new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    synchronized (DeviceDiscovery.class) {
                        resolving = false;
                        pump();
                    }
                }

                @Override
                public void onServiceResolved(NsdServiceInfo serviceInfo) {
                    String ip = addressOf(serviceInfo);
                    String type = serviceInfo.getServiceType();
                    String label = type != null && type.contains("remotepairing")
                            ? "RPPairing" : "Wi-Fi 同步";
                    if (ip != null && !ip.isEmpty()) {
                        String key = ip + ":" + serviceInfo.getPort();
                        synchronized (DeviceDiscovery.class) {
                            if (!seen.contains(key)) {
                                seen.add(key);
                                if (callback != null) {
                                    callback.onDevice(new Device(serviceInfo.getServiceName(),
                                            ip, serviceInfo.getPort(), label));
                                }
                            }
                        }
                    }
                    synchronized (DeviceDiscovery.class) {
                        resolving = false;
                        pump();
                    }
                }
            });
        } catch (Exception e) {
            resolving = false;
            note("解析失败：" + e.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private static String addressOf(NsdServiceInfo info) {
        try {
            InetAddress host = info.getHost();
            if (host != null) return host.getHostAddress();
        } catch (Exception ignored) {
            // Fall through to the newer API.
        }
        return null;
    }

    private static void note(String text) {
        if (callback != null) callback.onNote(text);
    }
}
