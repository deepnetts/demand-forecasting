package com.example.demandforecasting.ui;

import com.example.demandforecasting.data.SalesGenerator;
import com.example.demandforecasting.domain.Forecast;
import com.example.demandforecasting.domain.Product;
import com.example.demandforecasting.domain.SalesHistory;
import com.example.demandforecasting.model.DemandModel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSlider;

/**
 * A window to play with the model: pick a product and a day, switch promotions on and off for the next
 * seven days, and compare the forecast with what was really sold and with the same week last week.
 */
public class DemandForecastWindow extends JFrame {

    /** How many days are forecast. */
    static final int HORIZON = 7;

    /** How many past days the chart shows before the forecast. */
    static final int DAYS_SHOWN = 28;

    private final DemandModel model;
    private final int[][] sales;

    private final JComboBox<Product> productBox = new JComboBox<>(SalesGenerator.PRODUCTS.toArray(new Product[0]));
    private final JSlider daySlider;
    private final JLabel dayLabel = new JLabel();
    private final JCheckBox[] promotionBoxes = new JCheckBox[HORIZON];
    private final Chart chart = new Chart();
    private final JLabel summary = new JLabel();

    /** True while the controls are filled in by code, so that their listeners do not forecast halfway through. */
    private boolean updating;

    /**
     * @param model    the trained model
     * @param sales    the sales history, sales[product][day]
     * @param firstDay the first day a forecast may start on
     * @param lastDay  the last day a forecast may start on; the seven days from it must be in the history
     */
    public DemandForecastWindow(DemandModel model, int[][] sales, int firstDay, int lastDay) {
        super("Demand Forecasting with Deep Netts");
        this.model = model;
        this.sales = sales;
        this.daySlider = new JSlider(firstDay, lastDay, firstDay);

        // the product list shows names instead of the record's toString
        productBox.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                   boolean selected, boolean focused) {
                Product product = (Product) value;
                return super.getListCellRendererComponent(list, product.name() + " (" + product.sku() + ")",
                        index, selected, focused);
            }
        });

        JPanel promotionPanel = new JPanel(new GridLayout(1, HORIZON, 4, 0));
        promotionPanel.setBorder(BorderFactory.createTitledBorder("Promotion planned on"));
        for (int i = 0; i < HORIZON; i++) {
            promotionBoxes[i] = new JCheckBox();
            promotionBoxes[i].addActionListener(e -> updateForecast());
            promotionPanel.add(promotionBoxes[i]);
        }

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 6));
        controls.add(new JLabel("Product:"));
        controls.add(productBox);
        controls.add(new JLabel("Forecast from:"));
        controls.add(daySlider);
        controls.add(dayLabel);

        JPanel top = new JPanel(new BorderLayout());
        top.add(controls, BorderLayout.NORTH);
        top.add(promotionPanel, BorderLayout.SOUTH);

        summary.setBorder(BorderFactory.createEmptyBorder(8, 12, 10, 12));
        summary.setFont(summary.getFont().deriveFont(Font.PLAIN, 14f));

        add(top, BorderLayout.NORTH);
        add(chart, BorderLayout.CENTER);
        add(summary, BorderLayout.SOUTH);

        // a new product or day brings the planned promotions back, then forecasts
        productBox.addActionListener(e -> resetPromotions());
        daySlider.addChangeListener(e -> resetPromotions());

        resetPromotions();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        pack();
        setLocationRelativeTo(null);
    }

    /** Ticks the boxes of the days with a planned promotion, as in the sales history, then forecasts. */
    private void resetPromotions() {
        updating = true;
        int product = productBox.getSelectedIndex();
        int day = daySlider.getValue();
        dayLabel.setText(dateText(day));
        for (int i = 0; i < HORIZON; i++) {
            promotionBoxes[i].setText(dateText(day + i));
            promotionBoxes[i].setSelected(SalesGenerator.isPromotion(product, day + i));
        }
        updating = false;
        updateForecast();
    }

    /** Asks the model for the next seven days and shows the result. */
    private void updateForecast() {
        if (updating) {
            return;
        }
        int product = productBox.getSelectedIndex();
        int day = daySlider.getValue();

        boolean[] promotions = new boolean[HORIZON];
        for (int i = 0; i < HORIZON; i++) {
            promotions[i] = promotionBoxes[i].isSelected();
        }

        // the 14 days before the first forecast day, as in the training examples
        int[] recentSales = Arrays.copyOfRange(sales[product], day - SalesHistory.HISTORY_DAYS, day);
        List<Forecast> forecasts = model.forecast(SalesGenerator.PRODUCTS.get(product), recentSales,
                SalesGenerator.START_DATE.plusDays(day), promotions);

        int[] past = Arrays.copyOfRange(sales[product], day - DAYS_SHOWN, day);
        int[] actual = Arrays.copyOfRange(sales[product], day, day + HORIZON);
        int[] lastWeek = Arrays.copyOfRange(sales[product], day - 7, day - 7 + HORIZON);
        double[] predicted = forecasts.stream().mapToDouble(Forecast::units).toArray();

        chart.show(day, past, actual, predicted, promotions);
        summary.setText(summaryText(predicted, actual, lastWeek));
    }

    /** The totals of the week and the average daily error of the forecast and of last week's sales. */
    private String summaryText(double[] predicted, int[] actual, int[] lastWeek) {
        double forecastTotal = 0;
        double forecastError = 0;
        double lastWeekError = 0;
        int actualTotal = 0;
        for (int i = 0; i < HORIZON; i++) {
            forecastTotal += predicted[i];
            actualTotal += actual[i];
            forecastError += Math.abs(predicted[i] - actual[i]);
            lastWeekError += Math.abs(lastWeek[i] - actual[i]);
        }
        return String.format(Locale.ROOT, "<html>Next 7 days: <b>%.0f units forecast</b>, %d really sold.&nbsp;&nbsp;"
                + "Average error per day: <b>Deep Netts %.1f</b>, same week last week %.1f</html>",
                forecastTotal, actualTotal, forecastError / HORIZON, lastWeekError / HORIZON);
    }

    /** A short date such as "Thu 9 Oct" for a day of the sales history. */
    static String dateText(int day) {
        LocalDate date = SalesGenerator.START_DATE.plusDays(day);
        return date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + date.getDayOfMonth() + " "
                + date.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }

    /** Draws the past sales, the forecast and what was really sold. */
    static class Chart extends JPanel {

        private static final Color PAST = new Color(120, 120, 120);
        private static final Color ACTUAL = new Color(40, 160, 90);
        private static final Color FORECAST = new Color(30, 100, 220);
        private static final Color PROMOTION = new Color(255, 200, 60, 70);

        private int firstForecastDay;
        private int[] past = new int[0];
        private int[] actual = new int[0];
        private double[] predicted = new double[0];
        private boolean[] promotions = new boolean[0];

        Chart() {
            setPreferredSize(new Dimension(900, 380));
            setBackground(Color.WHITE);
        }

        void show(int firstForecastDay, int[] past, int[] actual, double[] predicted, boolean[] promotions) {
            this.firstForecastDay = firstForecastDay;
            this.past = past;
            this.actual = actual;
            this.predicted = predicted;
            this.promotions = promotions;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int days = past.length + predicted.length;
            if (days == 0) {
                return;
            }
            int left = 50;
            int right = getWidth() - 20;
            int top = 30;
            int bottom = getHeight() - 40;

            double max = 1;
            for (int units : past) {
                max = Math.max(max, units);
            }
            for (int units : actual) {
                max = Math.max(max, units);
            }
            for (double units : predicted) {
                max = Math.max(max, units);
            }
            max *= 1.15;

            double step = (right - left) / (double) (days - 1);
            final double yMax = max;
            java.util.function.IntUnaryOperator x = i -> (int) Math.round(left + i * step);
            java.util.function.DoubleToIntFunction y = units -> (int) Math.round(bottom - units / yMax * (bottom - top));

            // promotion days in the forecast week
            g.setColor(PROMOTION);
            for (int i = 0; i < promotions.length; i++) {
                if (promotions[i]) {
                    // from halfway to the previous day to halfway to the next, so neighbouring days do not overlap
                    int from = (int) Math.round(left + (past.length + i - 0.5) * step);
                    int to = (int) Math.round(left + (past.length + i + 0.5) * step);
                    g.fillRect(from, top, Math.min(to, right + 10) - from, bottom - top);
                }
            }

            // axes and a few gridlines
            g.setFont(getFont().deriveFont(11f));
            for (int level = 0; level <= 4; level++) {
                double units = yMax * level / 4;
                int yLine = y.applyAsInt(units);
                g.setColor(new Color(235, 235, 235));
                g.drawLine(left, yLine, right, yLine);
                g.setColor(Color.GRAY);
                g.drawString(String.valueOf((int) units), 8, yLine + 4);
            }
            for (int i = 0; i < days; i += 7) {
                g.drawString(DemandForecastWindow.dateText(firstForecastDay - past.length + i), x.applyAsInt(i) - 20,
                        bottom + 18);
            }

            // the line between the past and the forecast
            int today = (x.applyAsInt(past.length - 1) + x.applyAsInt(past.length)) / 2;
            g.setColor(Color.LIGHT_GRAY);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[] {4f, 4f}, 0f));
            g.drawLine(today, top, today, bottom);

            // past sales, then the actual sales of the forecast week
            g.setStroke(new BasicStroke(2f));
            g.setColor(PAST);
            for (int i = 1; i < past.length; i++) {
                g.drawLine(x.applyAsInt(i - 1), y.applyAsInt(past[i - 1]), x.applyAsInt(i), y.applyAsInt(past[i]));
            }
            g.setColor(ACTUAL);
            int previousX = x.applyAsInt(past.length - 1);
            int previousY = y.applyAsInt(past[past.length - 1]);
            for (int i = 0; i < actual.length; i++) {
                int px = x.applyAsInt(past.length + i);
                int py = y.applyAsInt(actual[i]);
                g.drawLine(previousX, previousY, px, py);
                g.fillOval(px - 3, py - 3, 6, 6);
                previousX = px;
                previousY = py;
            }

            // the forecast
            g.setColor(FORECAST);
            g.setStroke(new BasicStroke(3f));
            previousX = x.applyAsInt(past.length - 1);
            previousY = y.applyAsInt(past[past.length - 1]);
            for (int i = 0; i < predicted.length; i++) {
                int px = x.applyAsInt(past.length + i);
                int py = y.applyAsInt(predicted[i]);
                g.drawLine(previousX, previousY, px, py);
                g.fillOval(px - 4, py - 4, 8, 8);
                previousX = px;
                previousY = py;
            }

            // legend
            int legendX = left + 10;
            legend(g, legendX, 18, PAST, "past sales");
            legend(g, legendX + 110, 18, ACTUAL, "really sold");
            legend(g, legendX + 225, 18, FORECAST, "Deep Netts forecast");
            g.setColor(new Color(255, 200, 60, 160));
            g.fillRect(legendX + 380, 10, 14, 10);
            g.setColor(Color.DARK_GRAY);
            g.drawString("promotion", legendX + 400, 19);
        }

        private static void legend(Graphics2D g, int x, int y, Color color, String text) {
            g.setColor(color);
            g.setStroke(new BasicStroke(3f));
            g.drawLine(x, y - 4, x + 18, y - 4);
            g.setColor(Color.DARK_GRAY);
            g.drawString(text, x + 24, y);
        }
    }
}