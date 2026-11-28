package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.TextUtils;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;
import org.telegram.utils.proxy.RelayProxyCatalog;
import org.telegram.utils.proxy.RelayProxyRecovery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

public final class RelayProxyController implements NotificationCenter.NotificationCenterDelegate {
    private static final RelayProxyController INSTANCE = new RelayProxyController();
    private static final String AUTO = "relay_proxy_auto";
    private static final String CONNECTION_CHOSEN = "relay_connection_chosen";
    private static final String WORKING = "relay_proxy_working";
    private static final String MANAGED = "relay_proxy_managed";
    private static final String LAST_REFRESH = "relay_proxy_refresh_elapsed";
    private static final String CATALOG = "https://iwizard7.github.io/MTProxy_list/best.txt";
    private static final long REFRESH_INTERVAL = 5 * 60_000;
    private static final long RETRY_DELAY = 10_000;
    private static final int MAX_CATALOG_ENTRIES = 5;
    private static final String CACHED_CATALOG = "relay_proxy_cached_catalog";
    private static final String SEEDS =
            "tg://proxy?server=156.229.160.116&port=5203&secret=eea09f796ed6891c5b7afb9d9019e9a350617a7572652e6d6963726f736f66742e636f6d\n"
            + "tg://proxy?server=65.109.210.26&port=8443&secret=104462821249bd7ac519130220c25d09\n"
            + "tg://proxy?server=194.120.230.40&port=443&secret=dd79e7010200010007f0030386e24c3add";
    private static final List<RelayProxyCatalog.Entry> BUILT_IN = RelayProxyCatalog.read(SEEDS);

    private final Runnable inspectConnection = this::begin;
    private final Runnable advanceConnection = this::tryNext;
    private final Runnable connectionDeadline = this::finishWindow;
    private RelayProxyRecovery recovery;
    private boolean recoveryScheduled;
    private boolean attemptScheduled;
    private boolean fetching;
    private boolean unavailable;
    private boolean applying;
    private boolean proxyRejected;

    private RelayProxyController() {}

    private static SharedPreferences settings() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Context.MODE_PRIVATE);
    }

    // The native manager reads mainconfig before its network thread is started.
    static void seedFirstLaunch() {
        SharedPreferences settings = settings();
        if (settings.contains(AUTO)) {
            return;
        }
        SharedPreferences.Editor editor = settings.edit();
        boolean firstLaunch = !BuildConfig.RELAY_PUBLIC
                && !settings.contains("proxy_enabled") && !settings.contains("proxy_ip");
        editor.putBoolean(AUTO, firstLaunch);
        if (firstLaunch) {
            ProxySettings proxy = toSettings(BUILT_IN.get(0));
            proxy.toSharedPreferences(editor);
            editor.putBoolean("proxy_enabled", true).putString(MANAGED, proxy.getLink());
        }
        editor.apply();
    }

    static void start() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(INSTANCE, NotificationCenter.didUpdateConnectionState);
        }
        INSTANCE.schedule(0);
    }

    public static boolean isAutomatic() {
        return settings().getBoolean(AUTO, false) && settings().getBoolean("proxy_enabled", false);
    }

    public static int status() {
        if (!isAutomatic()) {
            return R.string.RelayProxyOff;
        }
        if (INSTANCE.unavailable) {
            return R.string.RelayProxyUnavailable;
        }
        return R.string.RelayProxyOn;
    }

    public static boolean needsConnectionChoice() {
        return BuildConfig.RELAY_PUBLIC && !settings().getBoolean(CONNECTION_CHOSEN, false)
                && !settings().getBoolean("proxy_enabled", false);
    }

    public static void recordConnectionChoice() {
        settings().edit().putBoolean(CONNECTION_CHOSEN, true).apply();
    }

    public static void useAutomatic() {
        if (isAutomatic()) {
            retry();
            return;
        }
        List<RelayProxyCatalog.Entry> saved = savedWorking();
        RelayProxyCatalog.Entry first = saved.isEmpty() ? BUILT_IN.get(0) : saved.get(0);
        INSTANCE.unavailable = false;
        INSTANCE.proxyRejected = false;
        INSTANCE.applyProxy(toSettings(first));
        INSTANCE.schedule(0);
    }

    public static void retry() {
        if (isAutomatic() && INSTANCE.recovery == null) {
            INSTANCE.cancelCycle();
            INSTANCE.unavailable = false;
            INSTANCE.schedule(0);
            notifySettingsChanged();
        }
    }

    public static void onProxyRejected() {
        if (INSTANCE.recovery != null) {
            return;
        }
        INSTANCE.proxyRejected = true;
        INSTANCE.cancelCycle();
        INSTANCE.schedule(0);
    }

    public static void onUserProxyChanged() {
        if (!INSTANCE.applying && settings().getBoolean(AUTO, false)) {
            settings().edit().putBoolean(AUTO, false).apply();
            INSTANCE.cancelCycle();
            INSTANCE.unavailable = false;
            INSTANCE.proxyRejected = false;
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (account != UserConfig.selectedAccount || !isAutomatic()) {
            return;
        }
        if (shouldRecover()) {
            if (recovery == null) {
                schedule(0);
            }
        } else if (isConnected()) {
            connected();
        } else {
            cancelCycle();
        }
    }

    private static int connectionState() {
        return ConnectionsManager.getInstance(UserConfig.selectedAccount).getConnectionState();
    }

    private static boolean isConnected() {
        int state = connectionState();
        return state == ConnectionsManager.ConnectionStateConnected
                || state == ConnectionsManager.ConnectionStateUpdating;
    }

    private boolean shouldRecover() {
        if (!isAutomatic() || !ApplicationLoader.isNetworkOnline()) {
            return false;
        }
        int state = connectionState();
        return proxyRejected || state == ConnectionsManager.ConnectionStateConnecting
                || state == ConnectionsManager.ConnectionStateConnectingToProxy;
    }

    private void schedule(long delay) {
        if (!recoveryScheduled && shouldRecover()) {
            recoveryScheduled = true;
            AndroidUtilities.runOnUIThread(inspectConnection, delay);
        }
    }

    private void begin() {
        recoveryScheduled = false;
        if (recovery != null || !shouldRecover()) {
            return;
        }
        long started = SystemClock.elapsedRealtime();
        SharedPreferences preferences = settings();
        List<RelayProxyCatalog.Entry> current = RelayProxyCatalog.read(
                ProxySettings.fromSharedPreferences(preferences).getLink());
        List<RelayProxyCatalog.Entry> entries = savedWorking();
        entries.addAll(BUILT_IN);
        entries.addAll(RelayProxyCatalog.read(preferences.getString(CACHED_CATALOG, "")));
        recovery = new RelayProxyRecovery(started, current.isEmpty() ? "" : current.get(0).link(), entries);
        long now = SystemClock.elapsedRealtime();
        AndroidUtilities.runOnUIThread(connectionDeadline, recovery.remaining(now));
        scheduleAttempt(proxyRejected ? 0 : recovery.nextDelay(now));
    }

    private void scheduleAttempt(long delay) {
        attemptScheduled = true;
        AndroidUtilities.runOnUIThread(advanceConnection, delay);
    }

    private void tryNext() {
        attemptScheduled = false;
        if (recovery == null || !continueRecovery()) {
            return;
        }
        if (recovery.remaining(SystemClock.elapsedRealtime()) == 0) {
            finishWindow();
            return;
        }

        // Fetch replacements during the remaining attempts, since a native ping needs a DC auth key.
        refresh();
        RelayProxyCatalog.Entry next = recovery.poll();
        if (next != null) {
            applyProxy(toSettings(next));
            proxyRejected = false;
            scheduleAttempt(recovery.nextDelay(SystemClock.elapsedRealtime()));
        }
    }

    private void finishWindow() {
        if (recovery == null || !continueRecovery()) {
            return;
        }
        cancelCycle();
        if (!unavailable) {
            unavailable = true;
            notifySettingsChanged();
        }
        schedule(RETRY_DELAY);
    }

    private boolean continueRecovery() {
        if (shouldRecover()) {
            return true;
        }
        if (isAutomatic() && isConnected()) {
            connected();
        } else {
            cancelCycle();
        }
        return false;
    }

    private void connected() {
        cancelCycle();
        if (unavailable) {
            unavailable = false;
            notifySettingsChanged();
        }
        ProxySettings current = ProxySettings.fromSharedPreferences(settings());
        for (RelayProxyCatalog.Entry entry : RelayProxyCatalog.read(current.getLink())) {
            cacheWorking(entry);
        }
    }

    private void refresh() {
        SharedPreferences preferences = settings();
        long now = SystemClock.elapsedRealtime();
        long last = preferences.getLong(LAST_REFRESH, -1);
        if (fetching || last >= 0 && now >= last && now - last < REFRESH_INTERVAL) {
            return;
        }
        preferences.edit().putLong(LAST_REFRESH, now).apply();
        fetching = true;
        Utilities.externalNetworkQueue.postRunnable(() -> {
            List<RelayProxyCatalog.Entry> entries = fetchCatalog();
            AndroidUtilities.runOnUIThread(() -> {
                fetching = false;
                if (entries.isEmpty()) {
                    return;
                }
                List<RelayProxyCatalog.Entry> cached = entries.subList(0, Math.min(MAX_CATALOG_ENTRIES, entries.size()));
                List<String> links = new ArrayList<>(cached.size());
                for (RelayProxyCatalog.Entry entry : cached) {
                    links.add(entry.link());
                }
                preferences.edit().putString(CACHED_CATALOG, TextUtils.join("\n", links)).apply();
                if (recovery != null) {
                    recovery.addCandidates(cached);
                    if (!attemptScheduled) {
                        tryNext();
                    }
                }
            });
        });
    }

    private static List<RelayProxyCatalog.Entry> fetchCatalog() {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) new URL(CATALOG).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(5_000);
            connection.setReadTimeout(5_000);
            if (connection.getResponseCode() != HttpsURLConnection.HTTP_OK) {
                return Collections.emptyList();
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                long deadline = SystemClock.elapsedRealtime() + 10_000;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (body.size() + read > 16_384 || SystemClock.elapsedRealtime() >= deadline) {
                        return Collections.emptyList();
                    }
                    body.write(buffer, 0, read);
                }
                return RelayProxyCatalog.read(new String(body.toByteArray(), StandardCharsets.US_ASCII));
            }
        } catch (IOException e) {
            return Collections.emptyList();
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void cancelCycle() {
        recovery = null;
        recoveryScheduled = false;
        attemptScheduled = false;
        AndroidUtilities.cancelRunOnUIThread(inspectConnection);
        AndroidUtilities.cancelRunOnUIThread(advanceConnection);
        AndroidUtilities.cancelRunOnUIThread(connectionDeadline);
    }

    private void applyProxy(ProxySettings proxy) {
        SharedPreferences settings = settings();
        SharedConfig.loadProxyList();
        SharedConfig.ProxyInfo previous = SharedConfig.currentProxy;
        SharedConfig.ProxyInfo item = new SharedConfig.ProxyInfo(proxy);
        SharedConfig.ProxyInfo active = SharedConfig.addProxy(item);
        boolean changed = previous != active || !settings.getBoolean("proxy_enabled", false);
        String managed = settings.getString(MANAGED, "");
        if (previous != null && previous != active && previous.settings.getLink().equals(managed)) {
            SharedConfig.proxyList.remove(previous);
            managed = "";
        }
        if (active == item) {
            managed = proxy.getLink();
        }
        SharedConfig.currentProxy = active;
        SharedConfig.saveProxyList();
        SharedPreferences.Editor editor = settings.edit().putBoolean(AUTO, true)
                .putBoolean("proxy_enabled", true).putString(MANAGED, managed);
        proxy.toSharedPreferences(editor);
        editor.apply();
        if (changed) {
            applying = true;
            try {
                ConnectionsManager.setProxySettings(true, proxy);
            } finally {
                applying = false;
            }
        }
        notifySettingsChanged();
    }

    private static List<RelayProxyCatalog.Entry> savedWorking() {
        return RelayProxyCatalog.read(settings().getString(WORKING, ""));
    }

    private static void cacheWorking(RelayProxyCatalog.Entry entry) {
        List<RelayProxyCatalog.Entry> saved = new ArrayList<>(savedWorking());
        StringBuilder value = new StringBuilder(entry.link());
        int size = 1;
        for (RelayProxyCatalog.Entry previous : saved) {
            if (!previous.endpoint().equals(entry.endpoint())) {
                value.append('\n').append(previous.link());
                if (++size == 3) {
                    break;
                }
            }
        }
        settings().edit().putString(WORKING, value.toString()).apply();
    }

    private static ProxySettings toSettings(RelayProxyCatalog.Entry entry) {
        return ProxySettings.builder().setType(ProxySettings.Type.MTPROTO).setAddress(entry.address)
                .setPort(entry.port).setSecret(entry.secret).build();
    }

    private static void notifySettingsChanged() {
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }
}
