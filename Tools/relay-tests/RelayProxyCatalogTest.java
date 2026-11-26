package org.telegram.utils.proxy;

public final class RelayProxyCatalogTest {
    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    public static void main(String[] args) throws Exception {
        String valid = link("8.8.8.8", "443", SECRET);
        var entries = RelayProxyCatalog.read("bad\n" + valid + "\n"
                + valid.replace("tg://proxy", "https://t.me/proxy") + "\n"
                + link("1.1.1.1", "8443", "dd" + SECRET));
        require(entries.size() == 2, "accept valid links and deduplicate by endpoint");
        require(entries.get(1).port == 8443, "keep catalog order");
        require(RelayProxyCatalog.read("tg://proxy?secret=" + SECRET
                + "&port=443&server=8.8.8.8").size() == 1, "accept reordered parameters");

        for (String address : new String[]{"127.0.0.1", "192.168.1.1", "10.1.2.3", "172.16.0.1",
                "169.254.169.254", "100.64.0.1", "198.18.0.1", "203.0.113.1", "224.0.0.1",
                "8.08.8.8", "8.8.8.256", "localhost", "example.org"}) {
            require(RelayProxyCatalog.read(link(address, "443", SECRET)).isEmpty(), address);
        }

        require(RelayProxyCatalog.read(link("8.8.8.8", "65536", SECRET)).isEmpty(), "invalid port");
        require(RelayProxyCatalog.read(valid + "&port=444").isEmpty(), "duplicate parameter");
        require(RelayProxyCatalog.read(link("8.8.8.8", "443", "dd1234")).isEmpty(), "short secret");
        require(RelayProxyCatalog.read(link("8.8.8.8", "443", "ee" + SECRET + "74657374")).size() == 1,
                "valid TLS secret");
        require(RelayProxyCatalog.read(link("8.8.8.8", "443", "ee" + SECRET + "1")).isEmpty(),
                "odd hexadecimal input");
        require(RelayProxyCatalog.read(valid.replace("tg://proxy", "https://evil.example/proxy")).isEmpty(),
                "reject unrelated URL sources");
        require(RelayProxyCatalog.read(valid + "#anchor").isEmpty(), "reject fragment");
        System.out.println("RelayProxyCatalog tests passed");
    }

    private static String link(String address, String port, String secret) {
        return "tg://proxy?server=" + address + "&port=" + port + "&secret=" + secret;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
