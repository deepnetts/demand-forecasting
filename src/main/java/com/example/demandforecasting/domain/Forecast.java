package com.example.demandforecasting.domain;

import java.time.LocalDate;

/**
 * The model's answer for one product and one day.
 *
 * @param product the forecast product
 * @param date    the forecast day
 * @param units   units expected to be sold on that day
 */
public record Forecast(Product product, LocalDate date, double units) {
}