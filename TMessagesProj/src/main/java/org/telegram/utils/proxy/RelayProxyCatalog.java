package org.telegram.utils.proxy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class RelayProxyCatalog {
    private static final Pattern DECIMAL = Pattern.compile("0|[1-9][0-9]{0,2}");
    private static final Pattern PORT = Pattern.compile("[1-9][0-9]{0,4}");
    private static final Pattern SECRET = Pattern.compile(
            "(?:[0-9a-fA-F]{32}|[dD][dD][0-9a-fA-F]{32}|[eE][eE][0-9a-fA-F]{32}(?:[0-9a-fA-F]{2}){1,253})");

    private RelayProxyCatalog() {}

    public static final class Entry {
        public final String address;
        public final int port;
        public final String secret;

        private Entry(String address, int port, String secret) {
            this.address = address;
            this.port = port;
            this.secret = secret;
        }

        public String endpoint() {
            return address + ":" + port;
        }

        public String link() {
            return "tg://proxy?server=" + address + "&port=" + port + "&secret=" + secret;
        }
    }

    public static List<Entry> read(String body) {
        List<Entry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String line : body.split("\\r?\\n", 21)) {
            Entry entry = parse(line.trim());
            if (entry != null && seen.add(entry.endpoint())) {
                entries.add(entry);
            }
            if (entries.size() == 20) {
                break;
            }
        }
        return entries;
    }

    private static Entry parse(String line) {
        int query = line.indexOf('?');
        if (query < 0 || line.length() > 640) {
            return null;
        }
        String link = line.substring(0, query);
        if (!link.equals("tg://proxy") && !link.equals("https://t.me/proxy")) {
            return null;
        }
        String address = null;
        String port = null;
        String secret = null;
        String[] params = line.substring(query + 1).split("&", 4);
        if (params.length != 3) {
            return null;
        }
        for (String param : params) {
            if (param.startsWith("server=") && address == null) {
                address = param.substring(7);
            } else if (param.startsWith("port=") && port == null) {
                port = param.substring(5);
            } else if (param.startsWith("secret=") && secret == null) {
                secret = param.substring(7);
            } else {
                return null;
            }
        }
        if (address == null || port == null || secret == null || !isPublicIpv4(address)
                || !PORT.matcher(port).matches() || !SECRET.matcher(secret).matches()) {
            return null;
        }
        int portNumber = Integer.parseInt(port);
        return portNumber <= 65535 ? new Entry(address, portNumber, secret.toLowerCase(Locale.ROOT)) : null;
    }

    private static boolean isPublicIpv4(String address) {
        String[] parts = address.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < parts.length; i++) {
            if (!DECIMAL.matcher(parts[i]).matches()) {
                return false;
            }
            octets[i] = Integer.parseInt(parts[i]);
            if (octets[i] > 255) {
                return false;
            }
        }
        int a = octets[0], b = octets[1], c = octets[2];
        return a != 0 && a != 10 && a != 127 && a < 224
                && !(a == 100 && b >= 64 && b <= 127)
                && !(a == 169 && b == 254)
                && !(a == 172 && b >= 16 && b <= 31)
                && !(a == 192 && (b == 168 || b == 0 && (c == 0 || c == 2) || b == 88 && c == 99))
                && !(a == 198 && (b == 18 || b == 19 || b == 51 && c == 100))
                && !(a == 203 && b == 0 && c == 113);
    }
}
