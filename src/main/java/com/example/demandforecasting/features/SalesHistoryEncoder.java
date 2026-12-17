package com.example.demandforecasting.features;

import com.example.demandforecasting.domain.SalesHistory;
import deepnetts.tensor.Tensor1D;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Encodes a sales history as the network's 24 inputs. Past sales are given relative to their average,
 * so the same network works for every product. The network scales the inputs further with the
 * Standardizer it was trained with.
 */
public class SalesHistoryEncoder implements TensorEncoder<SalesHistory, Tensor1D> {

    /** Input names in tensor order. */
    public static final List<String> FEATURE_NAMES = featureNames();

    @Override
    public Tensor1D encodeToTensor(SalesHistory history) {
        float[] inputs = new float[FEATURE_NAMES.size()];
        int i = 0;

        // 1. units sold on each of the last 14 days, oldest first, relative to their average:
        //    1.0 is an average day, 1.3 is 30% above it
        double average = history.averageSales();
        for (int units : history.recentSales()) {
            inputs[i++] = (float) (units / average);
        }

        // 2. day of week: seven inputs, 1 for the forecast day's weekday and 0 for the others
        int weekday = history.date().getDayOfWeek().getValue() - 1;  // Monday = 0 ... Sunday = 6
        inputs[i + weekday] = 1;
        i += 7;

        // 3. time of year as a point on a circle, so that 31 December and 1 January are neighbours
        double angle = 2 * Math.PI * history.date().getDayOfYear() / 365.0;
        inputs[i++] = (float) Math.sin(angle);
        inputs[i++] = (float) Math.cos(angle);

        // 4. promotion planned on the forecast day
        inputs[i++] = history.promotion() ? 1 : 0;

        return new Tensor1D(inputs);
    }

    /** The names of the 24 inputs, in the order encodeToTensor writes them. */
    private static List<String> featureNames() {
        List<String> names = new ArrayList<>();
        for (int daysAgo = SalesHistory.HISTORY_DAYS; daysAgo >= 1; daysAgo--) {
            names.add("relativeSales" + daysAgo + "DaysAgo");
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            names.add(day.name().toLowerCase(Locale.ROOT));
        }
        names.add("seasonSin");
        names.add("seasonCos");
        names.add("promotion");
        return List.copyOf(names);
    }
}