package com.subharjun.paymentservice.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

/**
 * Conversion between the API representation of money (BigDecimal, e.g. {@code 250.75}) and the
 * storage representation (long, minor units, e.g. {@code 25075} paise).
 *
 * <p>Rule followed throughout this service: <b>BigDecimal at the edges, long in the core.</b>
 * {@code double} and {@code float} are never used for money anywhere in this codebase.
 */
public final class Money {

    private Money() {}

    /**
     * Converts a major-unit amount to minor units.
     *
     * @throws IllegalArgumentException if the amount has more decimal places than the currency
     *     allows. We reject rather than round: silently turning a request for 10.999 into 11.00
     *     invents money that the caller never authorised.
     */
    public static long toMinor(BigDecimal major, String currencyCode) {
        Currency currency = Currency.getInstance(currencyCode);
        int fractionDigits = currency.getDefaultFractionDigits();

        BigDecimal scaled;
        try {
            scaled = major.setScale(fractionDigits, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Amount %s has more precision than %s permits (%d decimal places)"
                    .formatted(major.toPlainString(), currencyCode, fractionDigits));
        }
        return scaled.movePointRight(fractionDigits).longValueExact();
    }

    /** Converts minor units back to a major-unit amount for API responses. */
    public static BigDecimal toMajor(long minor, String currencyCode) {
        int fractionDigits = Currency.getInstance(currencyCode).getDefaultFractionDigits();
        return BigDecimal.valueOf(minor)
                .movePointLeft(fractionDigits)
                .setScale(fractionDigits, RoundingMode.UNNECESSARY);
    }
}
