package com.fazzy.libpaste;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Версии вида "1.2", "v1.2.3", "1.2-LibPaste": сравниваются первые числа через точку. */
final class Version {
    private static final Pattern NUMBERS = Pattern.compile("\\d+(?:\\.\\d+)*");
    private static final int MAX_PARTS = 8;
    private static final int MAX_DIGITS = 9;

    private Version() {
    }

    /** Возвращает компоненты версии или null, если в строке нет пригодного номера. */
    static int[] parse(String raw) {
        if (raw == null)
            return null;
        Matcher m = NUMBERS.matcher(raw.trim());
        if (!m.find())
            return null;
        String[] parts = m.group().split("\\.");
        if (parts.length > MAX_PARTS)
            return null;
        int[] out = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].length() > MAX_DIGITS)
                    return null;
                out[i] = Integer.parseInt(parts[i]);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    static int compare(int[] a, int[] b) {
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int av = i < a.length ? a[i] : 0;
            int bv = i < b.length ? b[i] : 0;
            if (av != bv)
                return av < bv ? -1 : 1;
        }
        return 0;
    }

    static boolean isNewer(String remoteRaw, String currentRaw) {
        int[] remote = parse(remoteRaw);
        int[] current = parse(currentRaw);
        if (remote == null || current == null)
            return false;
        return compare(remote, current) > 0;
    }
}
