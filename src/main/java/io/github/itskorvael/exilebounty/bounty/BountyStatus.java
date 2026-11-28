package io.github.itskorvael.exilebounty.bounty;

public enum BountyStatus {
    ACTIVE,
    CLAIMED,
    /** Expired, cancelled by its last funder, or voided by staff; contributors were refunded. */
    CLOSED
}
