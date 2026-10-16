package com.gym.payment.mpesa;

import java.util.regex.Pattern;

/** Kenyan mobile number helpers for M-Pesa. */
public final class PhoneNumbers {

    /** Safaricom/Kenyan mobile numbers in international form: 2547XXXXXXXX or 2541XXXXXXXX. */
    private static final Pattern KENYAN_MOBILE = Pattern.compile("^254(7|1)\\d{8}$");

    private PhoneNumbers() {
    }

    /**
     * Normalises 07XXXXXXXX, 01XXXXXXXX, 7XXXXXXXX, +2547XXXXXXXX or 2547XXXXXXXX to
     * 2547XXXXXXXX. Returns null if the input is not a valid Kenyan mobile number.
     */
    public static String normalizeKenyan(String input) {
        if (input == null) return null;
        String digits = input.replaceAll("[\\s\\-()+]", "");
        if (!digits.matches("\\d+")) return null;
        if (digits.startsWith("0") && digits.length() == 10) {
            digits = "254" + digits.substring(1);
        } else if ((digits.startsWith("7") || digits.startsWith("1")) && digits.length() == 9) {
            digits = "254" + digits;
        }
        return KENYAN_MOBILE.matcher(digits).matches() ? digits : null;
    }

    /** 254712345678 -> 2547****5678 for logs and screens. */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 8) return "****";
        return phone.substring(0, 4) + "****" + phone.substring(phone.length() - 4);
    }
}
