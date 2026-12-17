package com.selassies.table.model;

/**
 * Where a reservation is in its lifecycle. Only {@code CONFIRMED} reservations hold their table and slot.
 * Reservations are never deleted; cancelling one moves it to {@code CANCELLED} so its history is kept.
 */
public enum ReservationStatus {
    CONFIRMED,
    CANCELLED
}
