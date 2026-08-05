package com.subharjun.paymentservice.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoneyTest {

    @ParameterizedTest
    @CsvSource({
        "0.00, INR, 0",
        "1.00, INR, 100",
        "250.75, INR, 25075",
        "0.01, INR, 1",
        "99999999.99, INR, 9999999999",
        "1.00, USD, 100",
    })
    @DisplayName("major units convert to minor units exactly")
    void convertsToMinorUnits(BigDecimal major, String currency, long expectedMinor) {
        assertThat(Money.toMinor(major, currency)).isEqualTo(expectedMinor);
    }

    @Test
    @DisplayName("zero-decimal currencies like JPY have no minor subdivision")
    void handlesZeroDecimalCurrencies() {
        assertThat(Money.toMinor(new BigDecimal("500"), "JPY")).isEqualTo(500L);
        assertThat(Money.toMajor(500L, "JPY")).isEqualByComparingTo("500");
    }

    @Test
    @DisplayName("rejects amounts with more precision than the currency allows")
    void rejectsExcessPrecision() {
        // A client sending 10.999 INR is confused. Rounding it to 11.00 would charge the customer
        // money they never agreed to, so we refuse the request instead.
        assertThatThrownBy(() -> Money.toMinor(new BigDecimal("10.999"), "INR"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more precision");
    }

    @Test
    @DisplayName("round-trips without losing value")
    void roundTrips() {
        BigDecimal original = new BigDecimal("1234.56");
        assertThat(Money.toMajor(Money.toMinor(original, "INR"), "INR")).isEqualByComparingTo(original);
    }

    @Test
    @DisplayName("the reason we never use double for money")
    void demonstratesWhyDoubleIsUnsafe() {
        // This is not a hypothetical. 0.1 + 0.2 == 0.30000000000000004 in IEEE-754.
        assertThat(0.1 + 0.2).isNotEqualTo(0.3);

        // Minor units are plain integers, so the same sum is exact.
        long tenPaise = Money.toMinor(new BigDecimal("0.10"), "INR");
        long twentyPaise = Money.toMinor(new BigDecimal("0.20"), "INR");
        assertThat(Money.toMajor(tenPaise + twentyPaise, "INR")).isEqualByComparingTo("0.30");
    }

    @Test
    @DisplayName("minor units render back with the correct scale")
    void toMajorKeepsScale() {
        assertThat(Money.toMajor(5L, "INR").toPlainString()).isEqualTo("0.05");
        assertThat(Money.toMajor(100000L, "INR").toPlainString()).isEqualTo("1000.00");
    }
}
