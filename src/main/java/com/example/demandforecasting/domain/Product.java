package com.example.demandforecasting.domain;

/**
 * A product the store sells. The products and numbers are made up; in a real system they would come from the
 * ERP's product catalog.
 *
 * <p><b>Not a network input:</b> baseDemand is used only to generate the synthetic sales. The network learns how
 * much each product sells from past sales alone.
 *
 * @param sku        SKU (Stock Keeping Unit) - unique product code, for example SKU-002
 * @param name       readable product name, for example Mouse
 * @param baseDemand average units sold per day, before any effects
 */
public record Product(String sku, String name, int baseDemand) {
}