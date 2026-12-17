package com.example.demandforecasting.data;

import com.example.demandforecasting.domain.Product;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;

/**
 * Generates two years of daily sales for a small electronics store. A hidden rule gives every day its expected
 * sales (weekday, season, promotion, growth), and random noise decides how many units were really sold.
 */
public class SalesGenerator {

    /** The first day of the sales history. It was a Monday. */
    public static final LocalDate START_DATE = LocalDate.of(2024, 1, 1);

    /** Length of the sales history: two years. */
    public static final int DAYS = 730;

    /** The products the store sells. A product's position in the list is its index in the sales table. */
    public static final List<Product> PRODUCTS = List.of(
            new Product("SKU-001", "Laptop", 15),
            new Product("SKU-002", "Mouse", 80),
            new Product("SKU-003", "Keyboard", 45),
            new Product("SKU-004", "Monitor", 20),
            new Product("SKU-005", "Headphones", 35));

    private final Random random;

    /** The same seed always produces the same sales. */
    public SalesGenerator(long seed) {
        this.random = new Random(seed);
    }

    /** Units of every product sold on every day: sales[product][day]. */
    public int[][] generate() {
        int[][] sales = new int[PRODUCTS.size()][DAYS];
        for (int p = 0; p < PRODUCTS.size(); p++) {
            for (int day = 0; day < DAYS; day++) {
                sales[p][day] = unitsSold(p, day);
            }
        }
        return sales;
    }

    /**
     * The hidden rule: how many units a product sells on a day <b>on average</b>, before random noise.
     * The network never sees this method; it has to discover the rule from the sales alone.
     */
    public static double expectedUnits(int productIndex, int day) {
        Product product = PRODUCTS.get(productIndex);
        LocalDate date = START_DATE.plusDays(day);

        double weekly = weekdayEffect(date.getDayOfWeek());
        double yearly = seasonEffect(date);
        double promotion = isPromotion(productIndex, day) ? 1.40 : 1.0;
        double growth = 1 + 0.0002 * day;  // about +15% over two years

        return product.baseDemand() * weekly * yearly * promotion * growth;
    }

    /** Units really sold: the expected units with about ±10% random noise, rounded, never below 0. */
    private int unitsSold(int productIndex, int day) {
        double noise = 1 + 0.10 * random.nextGaussian();
        long units = Math.round(expectedUnits(productIndex, day) * noise);
        return (int) Math.max(0, units);
    }

    /** Weekends sell 30% more than weekdays. */
    static double weekdayEffect(DayOfWeek dayOfWeek) {
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            return 1.3;
        }
        return 1.0;
    }

    /** +20% in mid-December, −20% in mid-June, changing smoothly in between. */
    static double seasonEffect(LocalDate date) {
        return 1 + 0.20 * Math.cos(2 * Math.PI * (date.getDayOfYear() - 350) / 365.0);
    }

    /**
     * Promotions are planned in advance: every 60 days each product is on promotion for 5 days,
     * each product at a different time.
     */
    public static boolean isPromotion(int productIndex, int day) {
        return (day + productIndex * 17) % 60 < 5;
    }
}