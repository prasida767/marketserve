
package dev.marketserve.backend.trade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;

public record TradeCursor(
        Instant timestamp,
        String tradeId
) {

    private static final Instant MIN_TIMESTAMP = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant MAX_TIMESTAMP = Instant.parse("9999-12-31T23:59:59.999999Z");

    public static String encode(
            Trade trade,
            String symbol,
            LocalDate from,
            LocalDate to
    ) {

        String payload = String.join(
                "\n",
                "v1",
                symbol,
                from.toString(),
                to.toString(),
                trade.timestamp().toString(),
                trade.tradeId()
        );

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        payload.getBytes(StandardCharsets.UTF_8)
                );
    }

    public static TradeCursor decode(
            String encoded,
            String symbol,
            LocalDate from,
            LocalDate to
    ) {

        // Null means the client is requesting the first page.
        if (encoded == null) {
            return null;
        }

        if (encoded.isBlank() || encoded.length() > 1024) {
            throw new IllegalArgumentException(
                    "Invalid pagination cursor"
            );
        }

        String[] parts;

        try {
            byte[] decoded = Base64.getUrlDecoder()
                    .decode(encoded);

            String payload = new String(
                    decoded,
                    StandardCharsets.UTF_8
            );

            parts = payload.split("\n", -1);

        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Invalid pagination cursor encoding", e
            );
        }

        // IMPORTANT: Check the array length before
        // accessing any array element.
        if (parts.length != 6) {
            throw new IllegalArgumentException(
                    "Invalid pagination cursor structure"
            );
        }

        if (!"v1".equals(parts[0])) {
            throw new IllegalArgumentException(
                    "Unsupported pagination cursor version"
            );
        }

        // Verify that the cursor belongs to this query.
        if (!parts[1].equals(symbol)
                || !parts[2].equals(from.toString())
                || !parts[3].equals(to.toString())) {

            throw new IllegalArgumentException(
                    "Cursor does not match requested filters"
            );
        }

        try {
            Instant timestamp = Instant.parse(parts[4]);
            if (timestamp.isBefore(MIN_TIMESTAMP) || timestamp.isAfter(MAX_TIMESTAMP)
                    || timestamp.getNano() % 1_000 != 0) {
                throw new IllegalArgumentException("Invalid cursor timestamp");
            }
            String tradeId = parts[5];

            if (tradeId.isBlank()) {
                throw new IllegalArgumentException(
                        "Cursor trade ID is missing"
                );
            }

            return new TradeCursor(
                    timestamp,
                    tradeId
            );

        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "Invalid cursor timestamp", e
            );
        }
    }
}
