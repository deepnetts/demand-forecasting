package com.example.demandforecasting.model;

import com.example.demandforecasting.data.SalesGenerator;
import com.example.demandforecasting.domain.LabeledSalesHistory;
import com.example.demandforecasting.domain.SalesHistory;
import com.example.demandforecasting.features.SalesHistoryEncoder;
import com.example.demandforecasting.features.TensorEncoder;
import deepnetts.core.DeepNetts;
import deepnetts.data.DataSetItem;
import deepnetts.data.MLDataItem;
import deepnetts.data.TabularDataSet;
import deepnetts.data.norm.Standardizer;
import deepnetts.net.FeedForwardNetwork;
import deepnetts.net.layers.activation.ActivationType;
import deepnetts.net.loss.LossType;
import deepnetts.net.train.opt.OptimizerType;
import deepnetts.tensor.Tensor1D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Generates two years of sales, trains the demand network on the older part, saves it and evaluates
 * the saved model on the last 120 days, which it has never seen.
 */
public class DemandModelTrainer {

    /** The same seed always generates the same sales and the same starting weights, so every run gives the same results. */
    public static final long SEED = 42;

    /** The last 120 days (about four months) are kept for testing and never used for training. */
    public static final int TEST_DAYS = 120;

    /** Number of inputs: one per feature. */
    static final int INPUTS = SalesHistoryEncoder.FEATURE_NAMES.size();

    /** Turns a sales history into the network's inputs. */
    private final TensorEncoder<SalesHistory, Tensor1D> encoder = new SalesHistoryEncoder();

    /** Creates a trainer and runs it. */
    public static void main(String[] args) throws Exception {
        // the network is small, so one thread trains faster than several threads coordinating
        DeepNetts.getInstance().setMaxThreads(1);

        DemandModelTrainer trainer = new DemandModelTrainer();
        trainer.run();
    }

    /** Generates sales, trains the network, saves it, loads it back and tests it. */
    void run() throws Exception {
        int[][] sales = new SalesGenerator(SEED).generate();

        // split by time: the network learns from the past and is tested on the most recent days
        int testStart = SalesGenerator.DAYS - TEST_DAYS;
        List<LabeledSalesHistory> trainingExamples = examples(sales, SalesHistory.HISTORY_DAYS, testStart);
        List<LabeledSalesHistory> testExamples = examples(sales, testStart, SalesGenerator.DAYS);
        System.out.println("train: " + trainingExamples.size() + " examples, days "
                + SalesHistory.HISTORY_DAYS + " to " + (testStart - 1));
        System.out.println("test:  " + testExamples.size() + " examples, days "
                + testStart + " to " + (SalesGenerator.DAYS - 1));

        long start = System.nanoTime();
        FeedForwardNetwork network = train(trainingExamples);
        System.out.printf(Locale.ROOT, "training finished in %.1f s%n", (System.nanoTime() - start) / 1e9);

        // save is not static: it saves this network, including its scaler
        network.save(DemandModel.MODEL_FILE);
        long bytes = Files.size(Path.of(DemandModel.MODEL_FILE));
        System.out.printf(Locale.ROOT, "saved to %s (%.1f KB)%n", DemandModel.MODEL_FILE, bytes / 1024.0);

        // test the model exactly as the application will use it: loaded from the file
        DemandModel model = new DemandModel(DemandModel.MODEL_FILE);
        evaluate(model, testExamples);
        measureSpeed(model, testExamples);
    }

    /**
     * Cuts the sales table into questions with answers. For every product and every day from fromDay
     * to toDay - 1: the 14 days before it, and what was really sold that day.
     */
    List<LabeledSalesHistory> examples(int[][] sales, int fromDay, int toDay) {
        List<LabeledSalesHistory> examples = new ArrayList<>();
        for (int p = 0; p < SalesGenerator.PRODUCTS.size(); p++) {
            for (int day = fromDay; day < toDay; day++) {
                int[] recentSales = Arrays.copyOfRange(sales[p], day - SalesHistory.HISTORY_DAYS, day);
                SalesHistory history = new SalesHistory(SalesGenerator.PRODUCTS.get(p),
                        SalesGenerator.START_DATE.plusDays(day), recentSales, SalesGenerator.isPromotion(p, day));
                examples.add(new LabeledSalesHistory(history, sales[p][day]));
            }
        }
        return examples;
    }

    /** Encodes each example and turns its units sold into the one output the network learns. */
    TabularDataSet<MLDataItem> toDataSet(List<LabeledSalesHistory> examples) {
        TabularDataSet<MLDataItem> data = new TabularDataSet<>(INPUTS, 1);

        // Deep Netts needs a name for every column: the 24 inputs, then the output
        List<String> columns = new ArrayList<>(SalesHistoryEncoder.FEATURE_NAMES);
        columns.add("relativeUnitsSold");
        data.setColumnNames(columns.toArray(new String[0]));

        for (LabeledSalesHistory example : examples) {
            Tensor1D input = encoder.encodeToTensor(example.history());
            // the network learns how the day compares to the history's average: 1.4 is 40% above it
            float relative = (float) (example.unitsSold() / example.history().averageSales());
            Tensor1D target = new Tensor1D(new float[] {relative});
            data.add(new DataSetItem(input, target));
        }
        return data;
    }

    /** Scales the inputs and trains a network with 24 inputs, 16 hidden neurons and 1 output. */
    FeedForwardNetwork train(List<LabeledSalesHistory> examples) {
        TabularDataSet<MLDataItem> trainingSet = toDataSet(examples);

        // each input column gets average 0 and standard deviation 1, measured on the training data only
        Standardizer scaler = new Standardizer(trainingSet);
        scaler.apply(trainingSet);

        FeedForwardNetwork network = FeedForwardNetwork.builder()
                .addInputLayer(INPUTS)
                .addFullyConnectedLayer(16, ActivationType.RELU)
                .addOutputLayer(1, ActivationType.LINEAR)        // one number: units sold relative to the average
                .lossFunction(LossType.MEAN_SQUARED_ERROR)
                .randomSeed(SEED)
                .build();

        // sales always contain random noise, so the error never gets close to 0:
        // a stop error this small is never reached, so the training always runs for 100 passes over the data
        network.getTrainer()
                .setOptimizer(OptimizerType.ADAM)
                .setLearningRate(0.001f)
                .setStopError(1e-4f)
                .setStopEpochs(100);

        network.train(trainingSet);

        // from now on the network scales every new input itself, in the same way
        network.setNormalizer(scaler);
        return network;
    }

    /**
     * Tests the saved model on days it has never seen, next to two other strategies: a rule anyone could
     * write without machine learning, and the generator's hidden rule, which no real model can know.
     */
    void evaluate(DemandModel model, List<LabeledSalesHistory> examples) {
        int n = examples.size();
        double[] actual = new double[n];
        double[] lastWeekForecasts = new double[n];
        double[] modelForecasts = new double[n];
        double[] bestForecasts = new double[n];

        for (int k = 0; k < n; k++) {
            LabeledSalesHistory example = examples.get(k);
            actual[k] = example.unitsSold();
            lastWeekForecasts[k] = sameDayLastWeek(example.history());
            modelForecasts[k] = model.predict(example.history());
            bestForecasts[k] = hiddenRule(example.history());
        }

        System.out.println();
        System.out.println("strategy                           MAE     RMSE");
        printRow("same day last week", lastWeekForecasts, actual);
        printRow("Deep Netts model", modelForecasts, actual);
        printRow("best possible (hidden rule)", bestForecasts, actual);
        System.out.println("MAE: average error in units per product and day; RMSE: the same, but large errors count more");
    }

    /** A forecast anyone could make without machine learning: the same as on the same weekday last week. */
    double sameDayLastWeek(SalesHistory history) {
        // recentSales is oldest first and ends with yesterday, so 7 days ago is 7 places before its end
        return history.recentSales()[SalesHistory.HISTORY_DAYS - 7];
    }

    /** What the generator's hidden rule expects on this day, before random noise. No real model can know this. */
    double hiddenRule(SalesHistory history) {
        int productIndex = SalesGenerator.PRODUCTS.indexOf(history.product());
        int day = (int) ChronoUnit.DAYS.between(SalesGenerator.START_DATE, history.date());
        return SalesGenerator.expectedUnits(productIndex, day);
    }

    /** Mean absolute error: on average, how many units a forecast is off. */
    double mae(double[] forecast, double[] actual) {
        double sum = 0;
        for (int k = 0; k < actual.length; k++) {
            sum += Math.abs(forecast[k] - actual[k]);
        }
        return sum / actual.length;
    }

    /** Root mean squared error: like MAE, but one large error counts more than several small ones. */
    double rmse(double[] forecast, double[] actual) {
        double sum = 0;
        for (int k = 0; k < actual.length; k++) {
            double error = forecast[k] - actual[k];
            sum += error * error;
        }
        return Math.sqrt(sum / actual.length);
    }

    private void printRow(String strategy, double[] forecast, double[] actual) {
        System.out.printf(Locale.ROOT, "%-30s %7.2f %8.2f%n", strategy, mae(forecast, actual), rmse(forecast, actual));
    }

    /** Times one prediction per test example, the same call the application makes for every forecast day. */
    void measureSpeed(DemandModel model, List<LabeledSalesHistory> examples) {
        // a first pass lets the JVM compile the code to machine code; only the second pass is timed
        for (LabeledSalesHistory example : examples) {
            model.predict(example.history());
        }
        long start = System.nanoTime();
        for (LabeledSalesHistory example : examples) {
            model.predict(example.history());
        }
        long nanos = System.nanoTime() - start;
        System.out.println();
        System.out.printf(Locale.ROOT, "predicted %,d days in %.1f ms: %.1f microseconds per prediction, inside this JVM%n",
                examples.size(), nanos / 1e6, nanos / 1e3 / examples.size());
    }
}