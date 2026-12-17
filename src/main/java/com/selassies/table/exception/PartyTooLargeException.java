package com.selassies.table.exception;

/** Thrown when a party has more people than the chosen table seats. Mapped to 422. */
public class PartyTooLargeException extends RuntimeException {

    private final int seats;

    public PartyTooLargeException(Long tableId, int seats, int partySize) {
        super("A party of " + partySize + " does not fit table " + tableId + ", which seats " + seats);
        this.seats = seats;
    }

    public int getSeats() { return seats; }
}
