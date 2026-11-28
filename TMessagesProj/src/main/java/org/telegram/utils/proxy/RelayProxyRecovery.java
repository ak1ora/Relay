package org.telegram.utils.proxy;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class RelayProxyRecovery {
    public static final long WINDOW_MS = 10_000;
    private static final long ATTEMPT_MS = 1_750;

    private final long deadline;
    private final ArrayDeque<RelayProxyCatalog.Entry> candidates = new ArrayDeque<>();
    private final Set<String> seen = new HashSet<>();

    public RelayProxyRecovery(long now, String current, List<RelayProxyCatalog.Entry> entries) {
        deadline = now + WINDOW_MS;
        seen.add(current);
        int first = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).link().equals(current)) {
                first = i + 1;
                break;
            }
        }
        addCandidates(entries.subList(first, entries.size()));
        addCandidates(entries.subList(0, first));
    }

    public void addCandidates(List<RelayProxyCatalog.Entry> entries) {
        for (RelayProxyCatalog.Entry entry : entries) {
            if (seen.add(entry.link())) {
                candidates.add(entry);
            }
        }
    }

    public RelayProxyCatalog.Entry poll() {
        return candidates.poll();
    }

    public long remaining(long now) {
        return Math.max(0, deadline - now);
    }

    public long nextDelay(long now) {
        return Math.min(ATTEMPT_MS, remaining(now));
    }
}
