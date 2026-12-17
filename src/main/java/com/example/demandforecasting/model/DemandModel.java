package com.example.demandforecasting.model;

import com.example.demandforecasting.domain.Forecast;
import com.example.demandforecasting.domain.Product;
import com.example.demandforecasting.domain.SalesHistory;
import com.example.demandforecasting.features.SalesHistoryEncoder;
import com.example.demandforecasting.features.TensorEncoder;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.tensor.Tensor1D;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A trained demand network, loaded from a file, that predicts how many units a product will sell on a day.
 * The training happens in DemandModelTrainer. A network keeps intermediate results in its layers,
 * so call predict from one thread at a time.
 */
public class DemandModel {

    /** The file the trained network is saved to and loaded from, in the project folder. */
    public static final String MODEL_FILE = "demand-model.dnet";

    private final FeedForwardNetwork network;
    private final TensorEncoder<SalesHistory, Tensor1D> encoder = new SalesHistoryEncoder();

    /** Loads a trained network, including the scaler it was trained with. */
    public DemandModel(String modelFile) throws IOException, ClassNotFoundException {
        this.network = FeedForwardNetwork.load(modelFile, FeedForwardNetwork.class);
    }

    /** Units expected to be sold on the history's date, never below 0. */
    public double predict(SalesHistory history) {
        Tensor1D input = encoder.encodeToTensor(history);
        // the network answers relative to the history's average, for example 1.3 for 30% above it
        float relative = network.predict(input).getValues()[0];
        return Math.max(0, relative * history.averageSales());
    }

    /**
     * Forecasts several days ahead, one day at a time. The real sales of those days are not known yet,
     * so each forecast takes the place of the newest day in the history used for the next one.
     *
     * @param product     the product to forecast
     * @param recentSales units sold on the 14 days before firstDay, oldest first
     * @param firstDay    the first day to forecast
     * @param promotions  one entry per day to forecast: whether a promotion is planned on that day
     */
    public List<Forecast> forecast(Product product, int[] recentSales, LocalDate firstDay, boolean[] promotions) {
        // a copy, so the caller's array stays unchanged while the window slides
        int[] history = recentSales.clone();
        List<Forecast> forecasts = new ArrayList<>();
        for (int i = 0; i < promotions.length; i++) {
            LocalDate date = firstDay.plusDays(i);
            double units = predict(new SalesHistory(product, date, history, promotions[i]));
            forecasts.add(new Forecast(product, date, units));

            // slide the window by one day: drop the oldest day and add this forecast as the newest
            System.arraycopy(history, 1, history, 0, history.length - 1);
            history[history.length - 1] = (int) Math.round(units);
        }
        return forecasts;
    }
}