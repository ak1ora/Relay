package org.telegram.utils.proxy;

import java.util.List;

public final class RelayProxyRecoveryTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    public static void main(String[] args) {
        List<RelayProxyCatalog.Entry> entries = RelayProxyCatalog.read(
                proxy("8.8.8.8") + "\n" + proxy("1.1.1.1") + "\n" + proxy("9.9.9.9"));
        RelayProxyRecovery recovery = new RelayProxyRecovery(1_000, proxy("1.1.1.1"), entries);
        require(recovery.nextDelay(1_000) == 1_750, "switch after 1.75 seconds");
        require(recovery.nextDelay(9_750) == 1_250, "last slot is bounded by deadline");
        require(recovery.remaining(11_000) == 0, "connection window closes at ten seconds");
        require(recovery.remaining(11_100) == 0, "late callbacks cannot extend the window");

        require(recovery.poll().address.equals("9.9.9.9"), "continue after the current proxy");
        recovery.addCandidates(RelayProxyCatalog.read(proxy("9.9.9.9") + "\n" + proxy("1.0.0.1")));
        require(recovery.poll().address.equals("8.8.8.8"), "wrap through earlier proxies");
        require(recovery.poll().address.equals("1.0.0.1"), "append fresh catalog proxies");
        require(recovery.poll() == null, "skip the current proxy and duplicate entries");

        RelayProxyRecovery external = new RelayProxyRecovery(0, proxy("4.4.4.4"), entries);
        require(external.poll().address.equals("8.8.8.8"), "unknown current proxy keeps priority order");
        System.out.println("RelayProxyRecovery tests passed");
    }

    private static String proxy(String address) {
        return "tg://proxy?server=" + address + "&port=443&secret=" + SECRET;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
