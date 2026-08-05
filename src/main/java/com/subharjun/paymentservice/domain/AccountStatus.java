package com.subharjun.paymentservice.domain;

public enum AccountStatus {
    /** Normal operating state: can send and receive. */
    ACTIVE,
    /** Compliance or fraud hold: can receive, cannot send. */
    FROZEN,
    /** Terminal state: cannot send or receive. */
    CLOSED;

    public boolean canSend() {
        return this == ACTIVE;
    }

    public boolean canReceive() {
        return this == ACTIVE || this == FROZEN;
    }
}
