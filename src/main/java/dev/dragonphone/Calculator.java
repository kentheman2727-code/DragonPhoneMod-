package dev.dragonphone;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** A simple four-function calculator, worked from left to right like the one on a phone. */
public final class Calculator {
    private static final MathContext DIGITS = new MathContext(12, RoundingMode.HALF_UP);
    private static final int LIMIT = 12;

    private static String shown = "0";
    private static BigDecimal held;
    private static char waiting;
    /** True when the next digit starts a new number. */
    private static boolean fresh = true;

    private Calculator() {
    }

    public static String shown() {
        return shown;
    }

    public static void press(char key) {
        if (key == 'C') {
            shown = "0";
            held = null;
            waiting = 0;
            fresh = true;
            return;
        }
        if (shown.equals("Error")) press('C');
        if (key >= '0' && key <= '9') {
            if (fresh || shown.equals("0")) shown = String.valueOf(key);
            else if (shown.length() < LIMIT) shown += key;
            fresh = false;
        } else if (key == '.') {
            if (fresh) shown = "0.";
            else if (!shown.contains(".")) shown += ".";
            fresh = false;
        } else if (key == '~') {
            if (shown.startsWith("-")) shown = shown.substring(1);
            else if (new BigDecimal(shown).signum() != 0) shown = "-" + shown;
        } else if (key == '%') {
            shown = format(new BigDecimal(shown).divide(BigDecimal.valueOf(100), DIGITS));
            fresh = true;
        } else if (key == '=') {
            solve();
            held = null;
            waiting = 0;
            fresh = true;
        } else {
            // pressing two operators in a row just swaps which one is waiting
            if (!fresh || held == null) solve();
            if (shown.equals("Error")) return;
            held = new BigDecimal(shown);
            waiting = key;
            fresh = true;
        }
    }

    private static void solve() {
        if (held == null || waiting == 0) return;
        BigDecimal now = new BigDecimal(shown);
        if (waiting == '/' && now.signum() == 0) {
            shown = "Error";
            held = null;
            waiting = 0;
            fresh = true;
            return;
        }
        BigDecimal result = switch (waiting) {
            case '+' -> held.add(now, DIGITS);
            case '-' -> held.subtract(now, DIGITS);
            case 'x' -> held.multiply(now, DIGITS);
            default -> held.divide(now, DIGITS);
        };
        shown = format(result);
    }

    private static String format(BigDecimal value) {
        if (value.signum() == 0) return "0";
        String plain = value.stripTrailingZeros().toPlainString();
        return plain.length() <= 16 ? plain : value.round(new MathContext(8)).stripTrailingZeros().toString();
    }
}
