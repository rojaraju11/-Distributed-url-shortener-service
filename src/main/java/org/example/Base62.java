package org.example;

final class Base62 {
    private static final String DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";

    static String encode(long id) {
        if (id <= 0) throw new IllegalArgumentException();
        StringBuilder code = new StringBuilder();
        while (id > 0) {
            code.append(DIGITS.charAt((int) (id % 62)));
            id /= 62;
        }
        return code.reverse().toString();
    }

    // Zero is never allocated. Reject aliases and overflow before querying H2.
    static long decode(String code) {
        if (code.isEmpty() || code.length() > 11 || code.startsWith("0")) return 0;
        long id = 0;
        for (char c : code.toCharArray()) {
            int digit = DIGITS.indexOf(c);
            if (digit < 0 || id > (Long.MAX_VALUE - digit) / 62) return 0;
            id = id * 62 + digit;
        }
        return id;
    }
}
