package com.subharjun.paymentservice.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AccountTest {

    private static Account activeAccount(long balanceMinor) {
        return Account.open("ACC000000001", "Test Owner", "INR", balanceMinor);
    }

    @Test
    @DisplayName("a newly opened account is ACTIVE with the opening balance")
    void opensActive() {
        Account account = activeAccount(10_000L);

        assertThat(account.getId()).isNotNull();
        assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(account.getBalanceMinor()).isEqualTo(10_000L);
        assertThat(account.getCreatedAt()).isNotNull();
    }

    @Nested
    class Debit {
        @Test
        void reducesBalance() {
            Account account = activeAccount(10_000L);
            account.debit(2_500L);
            assertThat(account.getBalanceMinor()).isEqualTo(7_500L);
        }

        @Test
        @DisplayName("refuses to overdraw even if the caller asks")
        void refusesOverdraft() {
            Account account = activeAccount(1_000L);
            assertThatThrownBy(() -> account.debit(1_001L))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Insufficient funds");
            assertThat(account.getBalanceMinor()).isEqualTo(1_000L);
        }

        @Test
        void allowsExactBalance() {
            Account account = activeAccount(1_000L);
            account.debit(1_000L);
            assertThat(account.getBalanceMinor()).isZero();
        }

        @Test
        void rejectsNonPositiveAmounts() {
            Account account = activeAccount(1_000L);
            assertThatThrownBy(() -> account.debit(0L)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> account.debit(-5L)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class Credit {
        @Test
        void increasesBalance() {
            Account account = activeAccount(10_000L);
            account.credit(2_500L);
            assertThat(account.getBalanceMinor()).isEqualTo(12_500L);
        }

        @Test
        void rejectsNonPositiveAmounts() {
            Account account = activeAccount(1_000L);
            assertThatThrownBy(() -> account.credit(0L)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> account.credit(-5L)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class Status {
        @Test
        @DisplayName("a frozen account can receive but cannot send")
        void frozenCanReceiveOnly() {
            assertThat(AccountStatus.FROZEN.canSend()).isFalse();
            assertThat(AccountStatus.FROZEN.canReceive()).isTrue();
        }

        @Test
        void activeCanDoBoth() {
            assertThat(AccountStatus.ACTIVE.canSend()).isTrue();
            assertThat(AccountStatus.ACTIVE.canReceive()).isTrue();
        }

        @Test
        void closedCanDoNeither() {
            assertThat(AccountStatus.CLOSED.canSend()).isFalse();
            assertThat(AccountStatus.CLOSED.canReceive()).isFalse();
        }
    }

    @Nested
    class Identity {
        @Test
        @DisplayName("equality is by id only, so mutation cannot break a HashSet")
        void equalsByIdOnly() {
            Account account = activeAccount(1_000L);
            assertThat(account).isEqualTo(account);

            int hashBefore = account.hashCode();
            account.credit(500L);
            assertThat(account.hashCode()).isEqualTo(hashBefore);
        }

        @Test
        void differentAccountsAreNotEqual() {
            assertThat(activeAccount(1_000L)).isNotEqualTo(activeAccount(1_000L));
        }

        @Test
        void notEqualToOtherTypes() {
            assertThat(activeAccount(1_000L)).isNotEqualTo("not an account");
        }

        @Test
        void touchUpdatesTimestamp() {
            Account account = activeAccount(1_000L);
            account.touch();
            assertThat(account.getUpdatedAt()).isNotNull();
        }
    }
}
