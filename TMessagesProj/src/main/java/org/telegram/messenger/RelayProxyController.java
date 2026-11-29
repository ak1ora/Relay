package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Keep;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RelayProxyController implements NotificationCenter.NotificationCenterDelegate {
    private static final RelayProxyController INSTANCE = new RelayProxyController();
    private static final String AUTO = "relay_proxy_auto";
    private static final String CONNECTION_CHOSEN = "relay_connection_chosen";
    private static final String MIGRATED = "relay_proxy_local_migrated";
    private static final String LEGACY_MANAGED = "relay_proxy_managed";
    private static final String LOOPBACK = "127.0.0.1";
    // Keep native connections on loopback while the listener starts.
    private static final int STARTUP_PORT = 9;
    private static final long CONNECTION_TIMEOUT = 15_000;

    private final ExecutorService runner = Executors.newSingleThreadExecutor();
    private final Runnable deadline = this::checkAfterTimeout;
    private volatile int localPort = STARTUP_PORT;
    private String secret;
    private LocalSession session;
    private int status = R.string.Connecting;

    private RelayProxyController() {}

    private static SharedPreferences settings() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
    }

    // Migrate before the native managers read the old selected proxy.
    static void seedFirstLaunch() {
        SharedPreferences preferences = settings();
        if (preferences.getBoolean(MIGRATED, false)) {
            return;
        }

        boolean enabled = preferences.getBoolean("proxy_enabled", false);
        boolean automatic = preferences.getBoolean(AUTO, false) && enabled;
        boolean firstPrivateLaunch = !BuildConfig.RELAY_PUBLIC && !preferences.contains(AUTO)
                && !preferences.contains("proxy_enabled") && !preferences.contains("proxy_ip");
        String managed = preferences.getString(LEGACY_MANAGED, "");
        boolean managedSelected = !managed.isEmpty()
                && managed.equals(ProxySettings.fromSharedPreferences(preferences).getLink());

        SharedPreferences.Editor editor = preferences.edit().putBoolean(MIGRATED, true)
                .putBoolean(AUTO, automatic || firstPrivateLaunch)
                .remove("relay_proxy_working").remove("relay_proxy_cached_catalog")
                .remove("relay_proxy_refresh_elapsed");
        if (automatic || firstPrivateLaunch || managedSelected) {
            clearSelectedProxy(editor);
            editor.putBoolean("proxy_enabled", automatic || firstPrivateLaunch);
        }
        if (automatic) {
            editor.putBoolean(CONNECTION_CHOSEN, true);
        }
        editor.apply();
    }

    static void start() {
        String managed = settings().getString(LEGACY_MANAGED, "");
        if (!managed.isEmpty()) {
            SharedConfig.loadProxyList();
            if (SharedConfig.proxyList.removeIf(info -> managed.equals(info.settings.getLink()))) {
                SharedConfig.saveProxyList();
            }
            settings().edit().remove(LEGACY_MANAGED).apply();
        }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(INSTANCE, NotificationCenter.didUpdateConnectionState);
        }
        if (isAutomatic() && INSTANCE.session == null) {
            INSTANCE.startSession(false);
        }
    }

    public static boolean isAutomatic() {
        SharedPreferences preferences = settings();
        return preferences.getBoolean(AUTO, false) && preferences.getBoolean("proxy_enabled", false);
    }

    public static boolean needsConnectionChoice() {
        return BuildConfig.RELAY_PUBLIC && !settings().getBoolean(CONNECTION_CHOSEN, false)
                && !settings().getBoolean("proxy_enabled", false);
    }

    public static void recordConnectionChoice() {
        settings().edit().putBoolean(CONNECTION_CHOSEN, true).apply();
    }

    public static int status() {
        return isAutomatic() ? INSTANCE.status : R.string.RelayProxyOff;
    }

    public static void useAutomatic() {
        if (!isAutomatic()) {
            SharedConfig.loadProxyList();
            SharedConfig.currentProxy = null;
            SharedPreferences.Editor editor = settings().edit().putBoolean(AUTO, true)
                    .putBoolean("proxy_enabled", true).putBoolean(CONNECTION_CHOSEN, true);
            clearSelectedProxy(editor);
            editor.apply();
        }
        retry();
    }

    public static void useDirect() {
        settings().edit().putBoolean("proxy_enabled", false).apply();
        ConnectionsManager.setProxySettings(false, null);
        notifySettingsChanged();
    }

    public static void retry() {
        if (isAutomatic()) {
            INSTANCE.startSession(true);
        }
    }

    public static void onUserProxyChanged() {
        if (settings().getBoolean(AUTO, false)) {
            settings().edit().putBoolean(AUTO, false).apply();
            INSTANCE.stopSession();
        }
    }

    public static void onProxyRejected() {
        if (INSTANCE.localPort != STARTUP_PORT && !isConnected(connectionState())) {
            INSTANCE.setStatus(R.string.RelayTelegramUnreachable);
        }
    }

    public static ProxySettings localSettings() {
        return ProxySettings.builder().setType(ProxySettings.Type.MTPROTO).setAddress(LOOPBACK)
                .setPort(INSTANCE.localPort).setSecret("dd" + INSTANCE.secret()).build();
    }

    private synchronized String secret() {
        if (secret == null) {
            byte[] bytes = new byte[16];
            Utilities.random.nextBytes(bytes);
            secret = Utilities.bytesToHex(bytes).toLowerCase(Locale.ROOT);
        }
        return secret;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (account != UserConfig.selectedAccount || !isAutomatic() || localPort == STARTUP_PORT) {
            return;
        }
        int state = connectionState();
        if (isConnected(state)) {
            AndroidUtilities.cancelRunOnUIThread(deadline);
            setStatus(R.string.Connected);
        } else if (state == ConnectionsManager.ConnectionStateWaitingForNetwork) {
            AndroidUtilities.cancelRunOnUIThread(deadline);
            setStatus(R.string.WaitingForNetwork);
        } else if (status == R.string.Connected || status == R.string.WaitingForNetwork) {
            markConnecting();
        }
    }

    private static int connectionState() {
        return ConnectionsManager.getInstance(UserConfig.selectedAccount).getConnectionState();
    }

    private static boolean isConnected(int state) {
        return state == ConnectionsManager.ConnectionStateConnected
                || state == ConnectionsManager.ConnectionStateUpdating;
    }

    private void startSession(boolean applyStartupSettings) {
        stopSession();
        if (applyStartupSettings) {
            ConnectionsManager.setRelayProxySettings(localSettings());
        }
        status = R.string.Connecting;
        notifySettingsChanged();
        markConnecting();
        session = new LocalSession();
        runner.execute(session::run);
    }

    private void stopSession() {
        AndroidUtilities.cancelRunOnUIThread(deadline);
        localPort = STARTUP_PORT;
        if (session != null) {
            session.stop();
            session = null;
        }
    }

    private void checkAfterTimeout() {
        if (!isAutomatic() || session == null) {
            return;
        }
        if (localPort == STARTUP_PORT) {
            setStatus(R.string.RelayProxyStarting);
            return;
        }
        int state = connectionState();
        if (isConnected(state)) {
            setStatus(R.string.Connected);
        } else if (state == ConnectionsManager.ConnectionStateWaitingForNetwork) {
            setStatus(R.string.WaitingForNetwork);
        } else {
            setStatus(R.string.RelayTelegramUnreachable);
        }
    }

    private void markConnecting() {
        AndroidUtilities.cancelRunOnUIThread(deadline);
        setStatus(R.string.Connecting);
        AndroidUtilities.runOnUIThread(deadline, CONNECTION_TIMEOUT);
    }

    private void setStatus(int value) {
        if (status != value) {
            status = value;
            notifySettingsChanged();
        }
    }

    private static void clearSelectedProxy(SharedPreferences.Editor editor) {
        editor.remove("proxy_ip").remove("proxy_port").remove("proxy_type")
                .remove("proxy_user").remove("proxy_pass").remove("proxy_secret");
    }

    private static void notifySettingsChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }

    @Keep
    public static final class LocalSession {
        private volatile PyObject proxy;
        private volatile boolean stopped;

        // Chaquopy re-extracts missing files, but can reuse a truncated file on upgrade.
        private static void removeEmptyRuntimeFiles(File directory) throws IOException {
            File[] files = directory.listFiles();
            if (files == null) {
                return;
            }
            for (File file : files) {
                if (file.isDirectory()) {
                    removeEmptyRuntimeFiles(file);
                } else if (file.length() == 0) {
                    String name = file.getName();
                    if ((name.endsWith(".imy") || name.endsWith(".so") || name.endsWith(".pem")) && !file.delete()) {
                        throw new IOException("Could not restore Python runtime file " + name);
                    }
                }
            }
        }

        private void run() {
            try {
                if (stopped) {
                    return;
                }
                if (!Python.isStarted()) {
                    Context context = ApplicationLoader.applicationContext;
                    removeEmptyRuntimeFiles(new File(context.getFilesDir(), "chaquopy"));
                    Python.start(new AndroidPlatform(context));
                }
                proxy = Python.getInstance().getModule("relay_proxy").callAttr("Session");
                proxy.callAttr("run", INSTANCE.secret(), this);
            } catch (Exception | LinkageError e) {
                FileLog.e(e);
            } finally {
                proxy = null;
                AndroidUtilities.runOnUIThread(() -> {
                    if (INSTANCE.session == this && isAutomatic()) {
                        INSTANCE.stopSession();
                        ConnectionsManager.setRelayProxySettings(localSettings());
                        INSTANCE.setStatus(R.string.RelayProxyUnavailable);
                    }
                });
            }
        }

        private void stop() {
            stopped = true;
            PyObject active = proxy;
            if (active != null) {
                Utilities.globalQueue.postRunnable(() -> active.callAttr("stop"));
            }
        }

        public boolean isStopped() {
            return stopped;
        }

        public void onListening(int port) {
            AndroidUtilities.runOnUIThread(() -> {
                if (INSTANCE.session == this && isAutomatic()) {
                    INSTANCE.localPort = port;
                    ConnectionsManager.setRelayProxySettings(localSettings());
                    INSTANCE.markConnecting();
                }
            });
        }
    }
}
