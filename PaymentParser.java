package ghostpulse;

import net.fabricmc.loader.api.FabricLoader;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.regex.*;

/** Edit config/ghostpulse_payment_regex.txt if DonutSMP changes its message. Group 1=name, 2=number, 3=suffix. */
public final class PaymentParser {
    private static final String DEFAULT = "^(\\.?[A-Za-z0-9_]{1,16}) paid you \\$?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([KMBT]?)\\s*\\$?[.!]?$";
    private static Pattern pattern;
    public record Payment(String name, BigDecimal amount) {}

    static void load() {
        String regex = DEFAULT;
        Path file = FabricLoader.getInstance().getConfigDir().resolve("ghostpulse_payment_regex.txt");
        try {
            if (Files.exists(file)) regex = Files.readString(file).strip();
            else Files.writeString(file, DEFAULT);
            pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            pattern = Pattern.compile(DEFAULT, Pattern.CASE_INSENSITIVE);
        }
    }

    static Payment parse(String message) {
        // Anchored at both ends, so "<Bob> Steve paid you 1B" typed in chat does not count.
        Matcher m = pattern.matcher(message.strip());
        if (!m.matches()) return null;
        try {
            int zeros = switch (m.group(3).toUpperCase()) { case "K" -> 3; case "M" -> 6; case "B" -> 9; case "T" -> 12; default -> 0; };
            BigDecimal amount = new BigDecimal(m.group(2).replace(",", "")).scaleByPowerOfTen(zeros);
            return amount.signum() > 0 ? new Payment(m.group(1), amount) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static String format(BigDecimal v) {
        String[] units = {"T", "B", "M", "K"};
        for (int i = 0; i < 4; i++) {
            BigDecimal unit = BigDecimal.ONE.scaleByPowerOfTen(12 - i * 3);
            // Exact value, never rounded, so close bids do not look tied.
            if (v.compareTo(unit) >= 0) return v.divide(unit).stripTrailingZeros().toPlainString() + units[i] + "$";
        }
        return v.stripTrailingZeros().toPlainString() + "$";
    }
}
