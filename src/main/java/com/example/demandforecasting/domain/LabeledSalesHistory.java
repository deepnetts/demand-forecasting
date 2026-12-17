package com.example.demandforecasting.domain;

/**
 * A sales history together with what was really sold on its date. Used to train and evaluate the model.
 */
public record LabeledSalesHistory(SalesHistory history, int unitsSold) {
}