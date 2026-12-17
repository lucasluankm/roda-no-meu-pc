package com.lucas.rodanomeupc;

/** Compara versões no formato v1.2.3 / 1.2 sem depender do Android. */
public final class VersionCompare {
    private VersionCompare() {}

    public static int compare(String left, String right) {
        int[] a = parse(left);
        int[] b = parse(right);
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int av = i < a.length ? a[i] : 0;
            int bv = i < b.length ? b[i] : 0;
            if (av != bv) return av < bv ? -1 : 1;
        }
        return 0;
    }

    private static int[] parse(String version) {
        if (version == null) return new int[0];
        String clean = version.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) clean = clean.substring(1);
        int suffix = clean.indexOf('-');
        if (suffix >= 0) clean = clean.substring(0, suffix);
        if (clean.isEmpty()) return new int[0];
        String[] pieces = clean.split("\\.");
        int[] numbers = new int[pieces.length];
        for (int i = 0; i < pieces.length; i++) {
            String digits = pieces[i].replaceAll("[^0-9]", "");
            numbers[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        }
        return numbers;
    }
}
