package com.paykaro;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Server-side input validation. Each method returns an error message, or null when the input is valid. */
final class Validators {
    private Validators() {}

    private static final Pattern LOCAL = Pattern.compile("[A-Za-z0-9._%+-]+");
    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9-]+");
    private static final Pattern TLD = Pattern.compile("[A-Za-z]{2,}");
    private static final Pattern EXPIRY = Pattern.compile("^(\\d{2})/(\\d{2})$");
    private static final Pattern MASTERCARD = Pattern.compile("^(5[1-5]|2(2[2-9]|[3-6]\\d|7[01]|720)).*");
    private static final Pattern RUPAY = Pattern.compile("^(60|65|81|82|508).*");
    private static final Map<String, String> EMAIL_TYPOS = Map.ofEntries(
            Map.entry("gmial.com", "gmail.com"), Map.entry("gmai.com", "gmail.com"),
            Map.entry("gmail.con", "gmail.com"), Map.entry("gmail.co", "gmail.com"),
            Map.entry("gamil.com", "gmail.com"), Map.entry("gnail.com", "gmail.com"),
            Map.entry("yaho.com", "yahoo.com"), Map.entry("yahooo.com", "yahoo.com"),
            Map.entry("yahoo.con", "yahoo.com"), Map.entry("hotmial.com", "hotmail.com"),
            Map.entry("hotmail.con", "hotmail.com"), Map.entry("outlok.com", "outlook.com"),
            Map.entry("outlook.con", "outlook.com"), Map.entry("iclod.com", "icloud.com"));

    static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    /** Accepts +91 / 91 / 0 prefixes and keeps the bare number. */
    static String normalizePhone(String raw) {
        String d = digits(raw);
        if (d.length() > 10 && d.startsWith("91")) d = d.substring(2);
        else if (d.length() == 11 && d.charAt(0) == '0') d = d.substring(1);
        return d;
    }

    static String phoneError(String d) {
        if (d.isEmpty()) return "Enter your mobile number.";
        if ("6789".indexOf(d.charAt(0)) < 0) return "Indian mobile numbers start with 6, 7, 8 or 9.";
        if (d.length() < 10) return "Enter all 10 digits. You’ve entered " + d.length() + ".";
        if (d.length() > 10) return "Enter exactly 10 digits.";
        if (d.matches("(\\d)\\1{9}") || d.equals("9876543210")) return "This number looks made up. Enter a different one.";
        return null;
    }

    static String emailError(String raw) {
        String e = raw == null ? "" : raw.trim();
        if (e.isEmpty()) return "Enter your email address.";
        if (e.chars().anyMatch(Character::isWhitespace)) return "Remove the spaces from the email address.";
        int at = e.indexOf('@');
        if (at < 0) return "Add an @, like name@example.com.";
        if (e.indexOf('@', at + 1) >= 0) return "Use only one @ in the email address.";
        String local = e.substring(0, at);
        String domain = e.substring(at + 1);
        if (local.isEmpty()) return "Add the part before the @, like name@example.com.";
        if (domain.isEmpty()) return "Add the domain after the @, like name@example.com.";
        if (e.length() > 254 || local.length() > 64) return "This email address is too long.";
        if (local.startsWith(".") || local.endsWith(".") || local.contains("..") || !LOCAL.matcher(local).matches())
            return "The part before the @ has characters that aren’t allowed.";
        if (!domain.contains(".")) return "The domain needs a dot, like example.com.";
        String[] labels = domain.split("\\.", -1);
        for (String l : labels) {
            if (l.isEmpty() || l.length() > 63 || !LABEL.matcher(l).matches() || l.startsWith("-") || l.endsWith("-"))
                return "The domain after the @ isn’t valid.";
        }
        if (!TLD.matcher(labels[labels.length - 1]).matches()) return "The ending of the domain, like .com, isn’t valid.";
        String fix = EMAIL_TYPOS.get(domain.toLowerCase(Locale.ROOT));
        if (fix != null) return "Did you mean " + local + "@" + fix + "?";
        return null;
    }

    static String network(String d) {
        if (d.startsWith("4")) return "Visa";
        if (MASTERCARD.matcher(d).matches()) return "Mastercard";
        if (d.startsWith("34") || d.startsWith("37")) return "Amex";
        if (RUPAY.matcher(d).matches()) return "RuPay";
        return null;
    }

    static boolean luhn(String n) {
        int sum = 0;
        boolean dbl = false;
        for (int i = n.length() - 1; i >= 0; i--) {
            int x = n.charAt(i) - '0';
            if (dbl) {
                x *= 2;
                if (x > 9) x -= 9;
            }
            sum += x;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    /** Only the published test cards are accepted; anything else is rejected without being stored. */
    static String cardNumberError(String d) {
        if (d.isEmpty()) return "Enter the card number.";
        String net = network(d);
        if (net == null) return "This card network isn’t supported. Use Visa, Mastercard, RuPay or Amex.";
        if (d.length() != ("Amex".equals(net) ? 15 : 16)) return "The card number is incomplete.";
        if (!luhn(d)) return "This card number isn’t valid. Check the digits.";
        if (!TestData.CARDS.containsKey(d)) return "Only test cards work here. Find one under the Test data tab.";
        return null;
    }

    static String expiryError(String raw) {
        Matcher m = EXPIRY.matcher(raw);
        if (!m.matches()) return "Enter expiry as MM/YY.";
        int month = Integer.parseInt(m.group(1));
        int year = 2000 + Integer.parseInt(m.group(2));
        if (month < 1 || month > 12) return "Month must be 01–12.";
        if (YearMonth.of(year, month).isBefore(YearMonth.now(ZoneOffset.UTC))) return "This expiry date has passed.";
        return null;
    }

    static String cvvError(String cvv, String network) {
        int len = "Amex".equals(network) ? 4 : 3;
        return digits(cvv).length() == len && cvv.length() == len ? null : "Enter the " + len + "-digit CVV.";
    }

    static String nameError(String name) {
        if (name.length() < 2) return "Enter the name on the card.";
        if (name.length() > 60) return "Use at most 60 characters.";
        return null;
    }
}
