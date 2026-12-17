package com.example.demandforecasting.domain;

import java.time.LocalDate;

/**
 * The question the network answers: "this product sold these amounts on the last 14 days,
 * how many will it sell on this date?" It holds only what is known before that date.
 *
 * @param product     the product to forecast
 * @param date        the day to forecast
 * @param recentSales units sold on the 14 days before date, oldest first: the last one is the day before date
 * @param promotion   whether a promotion is planned on date
 */
public record SalesHistory(Product product, LocalDate date, int[] recentSales, boolean promotion) {

    /** How many past days the network sees. */
    public static final int HISTORY_DAYS = 14;

    public SalesHistory {
        if (recentSales.length != HISTORY_DAYS) {
            throw new IllegalArgumentException(
                    "recentSales must have " + HISTORY_DAYS + " days, not " + recentSales.length);
        }
        // a copy, so changing the caller's array later cannot change this history
        recentSales = recentSales.clone();
    }

    /**
     * Average units sold per day over the 14 days. The network sees sales relative to this average,
     * so it works the same for products that sell 10 or 10,000 units a day. Never below 1, so it can
     * always be divided by.
     */
    public double averageSales() {
        double sum = 0;
        for (int units : recentSales) {
            sum += units;
        }
        return Math.max(1, sum / recentSales.length);
    }
}