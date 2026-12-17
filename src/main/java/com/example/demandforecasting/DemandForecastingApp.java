package com.example.demandforecasting;

import com.example.demandforecasting.data.SalesGenerator;
import com.example.demandforecasting.model.DemandModel;
import com.example.demandforecasting.model.DemandModelTrainer;
import com.example.demandforecasting.ui.DemandForecastWindow;
import deepnetts.core.DeepNetts;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.SwingUtilities;

/**
 * Loads the trained model and opens a window to forecast demand. Run DemandModelTrainer first.
 */
public class DemandForecastingApp {

    public static void main(String[] args) throws Exception {
        // the network is small, so one thread is faster than several threads coordinating
        DeepNetts.getInstance().setMaxThreads(1);

        if (!Files.exists(Path.of(DemandModel.MODEL_FILE))) {
            System.out.println("No trained model found in " + DemandModel.MODEL_FILE + ". Run DemandModelTrainer first.");
            return;
        }
        DemandModel model = new DemandModel(DemandModel.MODEL_FILE);

        // the same seed as the trainer, so these are exactly the sales the model was trained and tested on
        int[][] sales = new SalesGenerator(DemandModelTrainer.SEED).generate();

        // forecasts start on test days only: days the network has never seen, with real sales to compare with
        int firstDay = SalesGenerator.DAYS - DemandModelTrainer.TEST_DAYS;
        int lastDay = SalesGenerator.DAYS - 7;

        // Swing windows are created on Swing's own thread
        SwingUtilities.invokeLater(() -> new DemandForecastWindow(model, sales, firstDay, lastDay).setVisible(true));
    }
}