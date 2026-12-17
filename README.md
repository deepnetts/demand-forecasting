# Demand Forecasting with Deep Netts

**Forecast how many units of each product will sell over the next seven days, entirely in Java.**

Every store and warehouse asks the same question each week: how much stock will we need? Order too little and the
shelves run empty; order too much and money sits in the warehouse. A common answer is a simple rule such as "we will
sell as much as on the same day last week".

This example lets a Deep Netts neural network learn what really drives sales (the day of the week, the season, planned
promotions and recent demand) from two years of daily sales history, and forecast the next seven days for each product.
An interactive window shows the forecast next to what was really sold, and lets you switch promotions on and off to see
how the forecast changes.

- **Java-native forecasting:** the trained model is a small file loaded into the same application, with no separate
  AI service and no network call per forecast.
- **One model for the whole catalog:** the network predicts sales relative to each product's recent average, so the
  same model works for products that sell 10 or 10,000 units a day.
- **Small, fast and measured:** an 18 KB model that forecasts a day in about 2.5 microseconds and cuts the average
  error of the "same day last week" rule by 46 % (see [Results](#results)).
- **Readable end to end:** plain Java and Deep Netts, from synthetic data and training to the interactive window.

## A forecast relative to the usual

<p align="center">
  <img src="docs/images/overview.svg" width="700" alt="Recent sales, the calendar and planned promotions go into the Deep Netts network, which forecasts units per day for the next 7 days for each product">
</p>

The network does not predict "how many units", but "how many units compared with the last 14 days". A weekend is then
about 30 % above the usual and a promotion about 40 % above it, for every product, so the network learns each effect
once instead of once per product. The forecast is turned back into units by multiplying it with the product's average
over the last 14 days.

A forecast for one day uses only what is known before that day: the sales of the last 14 days, the date and whether a
promotion is planned. Promotions are planned in advance, so they are a known future input. To forecast seven days, the
model forecasts one day at a time, and each forecast takes the place of the newest day in the history for the next one.

## How it works

<p align="center">
  <img src="docs/images/architecture.svg" width="480" alt="SalesGenerator, DemandModelTrainer, the saved model demand-model.dnet and the DemandForecastWindow, with the Deep Netts model loaded once">
</p>

1. `SalesGenerator` creates two years of daily sales for five products, with weekly and yearly patterns, promotions,
   slow growth and random noise.
2. `DemandModelTrainer` cuts the history into examples (14 days of sales and the day to forecast, with what was really
   sold), trains the network on the first 20 months, saves it and evaluates it on the last 4 months, which it has never
   seen.
3. `DemandForecastingApp` loads the saved model and opens the forecast window.

The same `SalesHistoryEncoder` turns a sales history into the network's inputs during training, evaluation and in the
window, so the network always receives its inputs in the same order.

## Prerequisites

- JDK 25
- Maven
- A Java IDE such as NetBeans (optional)

The example uses Deep Netts 4.0.5. Maven manages the dependencies.

## Quick start

Open a terminal in the project directory (the directory with `pom.xml` and `demand-model.dnet`) and compile:

```bash
mvn clean compile
```

### 1. The model

The repository includes a trained model, `demand-model.dnet`, so you can skip training.

To train and evaluate a new model, run `DemandModelTrainer` from the project directory. It generates the sales history,
trains the network on 2,980 examples, saves the model and evaluates it on 600 examples from the last 120 days.
Training takes a few seconds.

```bash
mvn compile exec:java -Dexec.mainClass=com.example.demandforecasting.model.DemandModelTrainer
```

### 2. Open the forecast window

```bash
mvn compile exec:java
```

In NetBeans, **Run** (`F6`) starts `DemandForecastingApp`. The working directory must be the project directory, so the
application finds `demand-model.dnet`.

## Try it

<p align="center">
  <img src="docs/images/forecast-window.png" width="640" alt="Forecast window: laptop sales over four weeks, then a seven-day forecast that follows a weekend promotion closely">
</p>

| Control | What it does |
| --- | --- |
| **Product** | Chooses one of the five products |
| **Forecast from** | The first of the seven forecast days. The slider covers the last four months: days the network has never seen, with real sales to compare with |
| **Promotion planned on** | One box per forecast day, ticked where the sales history had a promotion. Change them to ask "what if?" |

The chart shows the last 28 days of sales (grey), what was really sold in the forecast week (green) and the Deep Netts
forecast (blue). Promotion days have a yellow background. Below the chart, the window compares the average daily error
of the forecast with the error of the "same week last week" rule.

A few weeks worth looking at:

- **Laptop, from Fri 24 Oct:** the last three days of a promotion fall on a weekend, and sales almost double. The
  forecast follows; "same week last week" misses on both sides, because last week had no promotion at the weekend but
  one on Wednesday and Thursday.
- **Laptop, from Mon 27 Oct:** the week after a promotion. Last week's numbers are too high; the network knows the
  promotion is over.
- **Mouse, from Fri 3 Oct:** a five-day promotion on the best-selling product. Untick one of its days and the forecast
  for that day drops by about 40 %, while the real sales stay where they were.

## The model

<p align="center">
  <img src="docs/images/neural-network.svg" width="600" alt="Feedforward network with 24 inputs, sixteen ReLU hidden neurons and one linear output: units sold relative to the 14-day average">
</p>

| Parameter | Value |
| --- | --- |
| Inputs (24) | sales on each of the last 14 days relative to their average, day of week (7 inputs, one-hot), time of year (sine and cosine), promotion on the forecast day |
| Output | units sold relative to the average of the last 14 days |
| Layers | 24 → 16 (ReLU) → 1 (Linear) |
| Data | 2 years of daily sales for 5 products: 2,980 training examples (days 14–609), 600 test examples (days 610–729) |
| Scaling | `Standardizer` fitted on the training data, saved with the model |
| Loss / optimizer | Mean squared error / Adam, learning rate 0.001 |
| Epochs | 100 |

This is a regression model: it predicts a number, not a class, so it has one linear output and is trained with the
mean squared error.

The sales come from a hidden rule in `SalesGenerator`: each product's average daily sales, multiplied by a weekday
effect (+30 % at weekends), a yearly season (+20 % in mid-December, −20 % in mid-June), a promotion effect (+40 %) and
slow growth (about +15 % over two years), plus about ±10 % random noise. The network never sees the rule, only the
sales.

The trainer sets a stop error of `1e-4`. Deep Netts stops training at whichever comes first, the number of epochs or
the stop error. With small regression targets, the default stop error is reached after a few epochs, long before the
network has learned the patterns.

### Results

`DemandModelTrainer` evaluates the saved model on the 600 test days it has never seen and compares three strategies.
MAE is the average error in units per product and day; RMSE is similar, but large errors count more.

| Strategy | MAE | RMSE |
| --- | ---: | ---: |
| Same day last week | 9.34 | 14.78 |
| **Deep Netts model** | **5.06** | **7.52** |
| Best possible (the hidden rule itself) | 4.47 | 6.78 |

"Same day last week" is the kind of forecast a store can make without machine learning. The hidden rule knows the exact
recipe behind the sales but not the random noise, so no model can do better than its error on average. The network cuts
the error of the simple rule by 46 % (MAE) and 49 % (RMSE) and closes 88 % of the gap between that rule and the best
possible forecast, having learned the patterns from the sales alone. The difference is largest in weeks with
promotions, where the simple rule makes its largest mistakes.

During training, Deep Netts also logs a `TrainAccuracy`. The MAE and RMSE above are the measures that matter for this
model. These are results on synthetic data. They demonstrate the workflow, not real-world performance.

## Why run the model inside the application

| Measure | Value |
| --- | ---: |
| Model file `demand-model.dnet` | 18.1 KB |
| Training on 2,980 examples | about 7 seconds, one CPU thread |
| One forecast for one day, after JVM warm-up | about 2.5 microseconds |
| 600 forecasts in a row | 1.5 ms |

Because the network runs in the same JVM as the application, a forecast is a method call: no request to a separate
model server and no second service to deploy and keep running. A seven-day forecast for a whole catalog of thousands of
products takes milliseconds, which is why the window can recompute it every time a box is ticked.

Timings depend on the machine; these were measured on a laptop.

## Project structure

```text
.
├── README.md
├── docs/images/                 Diagrams and a screenshot of the window
├── pom.xml
├── demand-model.dnet            Trained model
└── src/main/java/com/example/demandforecasting/
    ├── DemandForecastingApp     Loads the model and opens the window
    ├── domain/                  Product, SalesHistory, LabeledSalesHistory, Forecast
    ├── data/                    SalesGenerator: synthetic daily sales
    ├── features/                TensorEncoder, SalesHistoryEncoder: sales history → tensor
    ├── model/                   DemandModelTrainer (train, save, evaluate), DemandModel (load, predict, forecast)
    └── ui/                      DemandForecastWindow: interactive forecast and chart
```

## Customization

- **Forecast horizon:** change `HORIZON` in `DemandForecastWindow`. Forecasts further ahead are less accurate, because
  each day builds on the forecasts before it.
- **History length:** change `HISTORY_DAYS` in `SalesHistory`, then retrain.
- **Sales behaviour:** edit `SalesGenerator.expectedUnits`, then retrain.
- **Inputs:** add the field to `SalesHistory`, encode it in `SalesHistoryEncoder` and add its name to `FEATURE_NAMES`,
  then retrain.
- **Real data:** replace `SalesGenerator.generate` with daily units sold per product from your own system, for example
  aggregated from order lines in an ERP, and `SalesGenerator.isPromotion` with your promotion calendar. Only data known
  before the forecast day may be used as an input.

After a change to the inputs, the data or the network, run `DemandModelTrainer` again so that `demand-model.dnet`
matches the code.

## Scope and limitations

This is a minimal proof of concept for Java-native demand forecasting.

- **Synthetic data.** The sales come from an invented rule, so the model says nothing about a real store. Real sales
  have holidays, stock-outs, new products and changes in customer behaviour; a production model is retrained on recent
  data as behaviour changes.
- **A forecast, not an order.** The example predicts demand. Turning a forecast into a purchase order, with stock
  levels, supplier lead times and safety stock, is a separate step outside its scope.
- **One store, five products.** The same approach applies to a larger catalog, but this example is kept small so that
  every part stays readable.
