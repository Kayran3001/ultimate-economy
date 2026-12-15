package fr.ueco;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class Money {
    private static final String[] UNITS = {"", "K", "M", "B", "T", "Q"};

    public static String compact(long v) {
        int u = 0;
        long div = 1;
        while (u < UNITS.length - 1 && v / div >= 1000) { div *= 1000; u++; }
        return BigDecimal.valueOf(v).divide(BigDecimal.valueOf(div), 2, RoundingMode.DOWN)
                .stripTrailingZeros().toPlainString() + UNITS[u];
    }

    public static String format(long v) { return compact(v) + " " + Config.s.currencySymbol; }

    /** Accepte 500, 15.5k, 250M, 1,2B. Retourne -1 si invalide. */
    public static long parse(String text) {
        String t = text.trim().toUpperCase().replace(',', '.');
        if (!t.matches("\\d{1,18}(\\.\\d{1,3})?[KMBTQ]?")) return -1;
        long mult = 1;
        char last = t.charAt(t.length() - 1);
        if (Character.isLetter(last)) {
            for (int i = "KMBTQ".indexOf(last); i >= 0; i--) mult *= 1000;
            t = t.substring(0, t.length() - 1);
        }
        try {
            return new BigDecimal(t).multiply(BigDecimal.valueOf(mult)).setScale(0, RoundingMode.DOWN).longValueExact();
        } catch (ArithmeticException e) {
            return -1;
        }
    }

    public static long times(long price, long qty) {
        try { return Math.multiplyExact(price, qty); } catch (ArithmeticException e) { return Long.MAX_VALUE; }
    }

    public static long plus(long a, long b) {
        long r = a + b;
        return r < 0 ? Long.MAX_VALUE : r;
    }
}
